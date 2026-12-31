package edu.gtu.sptm.application.calendar;

import edu.gtu.sptm.application.calendar.CalendarDtos.AccountPatch;
import edu.gtu.sptm.application.calendar.CalendarDtos.AccountResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.ConnectRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.ProviderResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.SyncResult;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.enums.CalendarProvider;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.CalendarAccount;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.AuthorizationInfo;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.OAuthTokens;
import edu.gtu.sptm.integration.calendar.CalendarProviderException;
import edu.gtu.sptm.integration.calendar.CalendarProviderException.Kind;
import edu.gtu.sptm.integration.calendar.ProviderRegistry;
import edu.gtu.sptm.persistence.AppointmentRepository;
import edu.gtu.sptm.persistence.CalendarAccountRepository;
import edu.gtu.sptm.persistence.UserChangeLock;
import edu.gtu.sptm.persistence.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Connected calendar accounts and their synchronization (FR-36 .. FR-38, UC-13). */
@Service
public class CalendarSyncService {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncService.class);

    private final CalendarAccountRepository accounts;
    private final AppointmentRepository appointments;
    private final UserRepository users;
    private final ProviderRegistry providers;
    private final CalendarSyncControl control;
    private final UserChangeLock lock;
    private final TransactionTemplate tx;

    public CalendarSyncService(CalendarAccountRepository accounts, AppointmentRepository appointments,
                               UserRepository users, ProviderRegistry providers, CalendarSyncControl control,
                               UserChangeLock lock, TransactionTemplate tx) {
        this.accounts = accounts;
        this.appointments = appointments;
        this.users = users;
        this.providers = providers;
        this.control = control;
        this.lock = lock;
        this.tx = tx;
    }

    public List<ProviderResponse> providers() {
        return Arrays.stream(CalendarProvider.values()).map(p -> {
            CalendarProviderAdapter adapter = providers.find(p).filter(CalendarProviderAdapter::isConfigured).orElse(null);
            if (adapter == null) {
                return new ProviderResponse(p, false, null, null, null);
            }
            AuthorizationInfo info = adapter.authorizationInfo();
            return new ProviderResponse(p, true, info.authorizationEndpoint(), info.clientId(), info.scopes());
        }).toList();
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> list(UUID userId) {
        return accounts.findByUserId(userId).stream().map(CalendarSyncService::toResponse).toList();
    }

    /** FR-36. Connecting the same calendar again renews its tokens. The calls to the provider run first. */
    public AccountResponse connect(UUID userId, ConnectRequest r) {
        CalendarProviderAdapter adapter = providers.find(r.provider()).filter(CalendarProviderAdapter::isConfigured)
                .orElseThrow(() -> ApiException.businessRule(
                        r.provider() + " cannot be connected on this server; import an .ics file instead"));
        OAuthTokens tokens;
        String email;
        try {
            tokens = adapter.exchangeCode(r.authCode(), r.codeVerifier(), r.redirectUri());
            email = adapter.accountEmail(tokens.accessToken());
        } catch (CalendarProviderException e) {
            if (e.kind() == Kind.INVALID_GRANT) {
                throw ApiException.validation(Map.of("authCode", "was not accepted by the provider"));
            }
            throw unavailable(e);
        }
        return tx.execute(status -> {
            CalendarAccount account = accounts.findByUserIdAndProviderAndAccountEmail(userId, r.provider(), email)
                    .orElseGet(() -> {
                        CalendarAccount created = new CalendarAccount();
                        created.setUser(users.findById(userId).orElseThrow(
                                () -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists")));
                        created.setProvider(r.provider());
                        created.setAccountEmail(email);
                        return created;
                    });
            store(account, tokens);
            account.setSyncEnabled(true);
            account.setLastError(null);
            return toResponse(accounts.saveAndFlush(account));
        });
    }

    @Transactional
    public AccountResponse update(UUID userId, UUID id, AccountPatch patch) {
        CalendarAccount account = require(userId, id);
        if (patch.syncEnabled() != null) {
            if (patch.syncEnabled() && Kind.AUTH_REVOKED.name().equals(account.getLastError())) {
                throw ApiException.businessRule("The access was revoked; connect the calendar again");
            }
            account.setSyncEnabled(patch.syncEnabled());
        }
        if (patch.deadlineExportEnabled() != null) {
            account.setDeadlineExportEnabled(patch.deadlineExportEnabled());
        }
        return toResponse(account);
    }

    /**
     * Forgets the tokens and removes the Appointments that came from this calendar; they still exist there.
     * Appointments that were never sent stay as local ones.
     */
    @Transactional
    public void disconnect(UUID userId, UUID id) {
        lock.acquire(userId);
        CalendarAccount account = require(userId, id);
        for (Appointment a : appointments.findByCalendarAccountId(id)) {
            if (a.getExternalId() != null) {
                a.markDeleted();
            }
            a.setExternalId(null);
            a.setExternalEtag(null);
            a.setPushKey(null);
            a.setLocallyModified(false);
            a.setConflictRemote(null);
            a.setCalendarAccount(null);
        }
        appointments.flush();
        accounts.delete(account);
    }

    /** "Sync now" (UC-13 step 1). */
    public SyncResult synchronize(UUID userId, UUID id) {
        if (!require(userId, id).isSyncEnabled()) {
            throw ApiException.businessRule("Synchronization is switched off for this calendar");
        }
        try {
            return control.run(id);
        } catch (CalendarProviderException e) {
            throw unavailable(e);
        }
    }

    /** Periodic synchronization, started by the System Clock. Failures are retried at the next run. */
    public void synchronizeAll() {
        for (CalendarAccount account : accounts.findBySyncEnabledTrue()) {
            try {
                control.run(account.getId());
            } catch (CalendarProviderException | ApiException e) {
                log.debug("Calendar sync skipped: account={}", account.getId());   // details are logged by the control
            } catch (RuntimeException e) {
                log.error("Calendar sync failed: account={} error={}", account.getId(), e.getClass().getSimpleName());
            }
        }
    }

    static void store(CalendarAccount account, OAuthTokens tokens) {
        account.setAccessTokenEnc(tokens.accessToken());
        if (tokens.refreshToken() != null) {
            account.setRefreshTokenEnc(tokens.refreshToken());
        }
        account.setTokenExpiresAt(tokens.expiresAt());
    }

    private static ApiException unavailable(CalendarProviderException e) {
        return e.kind() == Kind.AUTH_REVOKED
                ? ApiException.businessRule("The access was revoked; connect the calendar again")
                : new ApiException(ErrorCode.SERVICE_UNAVAILABLE, "The calendar cannot be reached; try again later");
    }

    private CalendarAccount require(UUID userId, UUID id) {
        return accounts.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Calendar account"));
    }

    private static AccountResponse toResponse(CalendarAccount a) {
        return new AccountResponse(a.getId(), a.getProvider(), a.getAccountEmail(), a.isSyncEnabled(),
                a.isDeadlineExportEnabled(), a.getLastSyncAt(), a.getLastError());
    }
}
