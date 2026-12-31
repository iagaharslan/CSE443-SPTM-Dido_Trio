package edu.gtu.sptm.application.calendar;

import edu.gtu.sptm.application.calendar.CalendarDtos.SyncResult;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.event.UserDataChangedEvent;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.CalendarAccount;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.ChangeSet;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.ExternalEvent;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.OAuthTokens;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.PushedEvent;
import edu.gtu.sptm.integration.calendar.CalendarProviderException;
import edu.gtu.sptm.integration.calendar.CalendarProviderException.Kind;
import edu.gtu.sptm.integration.calendar.ProviderRegistry;
import edu.gtu.sptm.persistence.AppointmentRepository;
import edu.gtu.sptm.persistence.CalendarAccountRepository;
import edu.gtu.sptm.persistence.CalendarSyncQueries;
import edu.gtu.sptm.persistence.CalendarSyncQueries.DeadlineRow;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserChangeLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Control object of UC-13 Synchronize Calendar (RAD Table 6: CalendarSyncControl; FR-37 .. FR-39).
 * <p>
 * One run: fetch the provider's changes, apply them, send local changes, send Task deadlines.
 * Calls to the provider are never made inside a database transaction. The cursor is saved together with the
 * applied changes, so an interrupted run is simply repeated and creates no duplicates (NFR-7).
 */
@Component
class CalendarSyncControl {

    private static final Logger log = LoggerFactory.getLogger(CalendarSyncControl.class);
    private static final Duration LEASE = Duration.ofMinutes(10);
    private static final Duration TOKEN_RESERVE = Duration.ofMinutes(2);
    private static final int MAX_DEADLINES_PER_RUN = 200;

    private final CalendarAccountRepository accounts;
    private final AppointmentRepository appointments;
    private final TaskRepository tasks;
    private final CalendarSyncQueries queries;
    private final ProviderRegistry providers;
    private final EventMapper mapper;
    private final ConflictDetector conflicts;
    private final UserChangeLock lock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    CalendarSyncControl(CalendarAccountRepository accounts, AppointmentRepository appointments, TaskRepository tasks,
                        CalendarSyncQueries queries, ProviderRegistry providers, EventMapper mapper,
                        ConflictDetector conflicts, UserChangeLock lock, TransactionTemplate tx,
                        ApplicationEventPublisher events, Clock clock) {
        this.accounts = accounts;
        this.appointments = appointments;
        this.tasks = tasks;
        this.queries = queries;
        this.providers = providers;
        this.mapper = mapper;
        this.conflicts = conflicts;
        this.lock = lock;
        this.tx = tx;
        this.events = events;
        this.clock = clock;
    }

    /** Values of the account that a run needs outside of transactions. */
    private record Session(UUID accountId, UUID userId, ZoneId zone, CalendarProviderAdapter adapter,
                           String accessToken, String cursor, boolean exportDeadlines) {

        Session withToken(String token) {
            return new Session(accountId, userId, zone, adapter, token, cursor, exportDeadlines);
        }
    }

    /** Number of Appointments touched while applying the provider's changes. */
    private static final class Counts {
        int created;
        int updated;
        int removed;
        int conflicts;
    }

    /** @throws CalendarProviderException if the provider failed; already saved progress is kept */
    SyncResult run(UUID accountId) {
        Instant now = clock.instant();
        if (!queries.acquireLease(accountId, now, now.plus(LEASE))) {
            throw ApiException.conflict("This calendar is already being synchronized");
        }
        try {
            SyncResult result;
            try {
                result = synchronize(open(accountId, false));
            } catch (CalendarProviderException e) {
                if (e.kind() != Kind.AUTH_REVOKED) {
                    throw e;
                }
                // The access token may have been invalidated early: try once with a new one.
                result = synchronize(open(accountId, true));
            }
            finish(accountId, null);
            return result;
        } catch (CalendarProviderException e) {
            boolean revoked = e.kind() == Kind.AUTH_REVOKED || e.kind() == Kind.INVALID_GRANT;
            String code = revoked ? Kind.AUTH_REVOKED.name() : e.kind().name();
            log.warn("Calendar sync failed: account={} code={} detail={}", accountId, code, e.getMessage());
            finish(accountId, code);
            throw revoked ? new CalendarProviderException(Kind.AUTH_REVOKED, e.getMessage(), e) : e;
        } finally {
            queries.releaseLease(accountId);
        }
    }

    private SyncResult synchronize(Session s) {
        ChangeSet changes = s.adapter().fetchChanges(s.accessToken(), s.cursor(), s.zone());
        Counts counts = tx.execute(status -> applyRemote(s, changes));
        int pushed = 0;
        for (UUID id : appointments.findIdsToPush(s.accountId())) {
            pushed += push(s, id) ? 1 : 0;
        }
        int deadlines = syncDeadlines(s);
        SyncResult result = new SyncResult(counts.created, counts.updated, counts.removed, counts.conflicts,
                pushed, deadlines);
        if (result.changedLocalData()) {
            events.publishEvent(new UserDataChangedEvent(s.userId()));
        }
        return result;
    }

    // ---- Session and tokens -----------------------------------------------------

    private Session open(UUID accountId, boolean forceRefresh) {
        CalendarAccount account = accounts.findById(accountId).orElseThrow(() -> ApiException.notFound("Calendar account"));
        CalendarProviderAdapter adapter = providers.find(account.getProvider())
                .filter(CalendarProviderAdapter::isConfigured)
                .orElseThrow(() -> new CalendarProviderException(Kind.REJECTED, "Provider is not configured"));
        String accessToken = account.getAccessTokenEnc();
        boolean expired = account.getTokenExpiresAt() == null
                || account.getTokenExpiresAt().minus(TOKEN_RESERVE).isBefore(clock.instant());
        if (forceRefresh || expired) {
            if (account.getRefreshTokenEnc() == null) {
                throw new CalendarProviderException(Kind.AUTH_REVOKED, "No refresh token");
            }
            OAuthTokens tokens = adapter.refresh(account.getRefreshTokenEnc());
            update(accountId, a -> CalendarSyncService.store(a, tokens));
            accessToken = tokens.accessToken();
        }
        return tx.execute(status -> {
            CalendarAccount a = accounts.findById(accountId).orElseThrow();
            return new Session(accountId, a.getUser().getId(), ZoneId.of(a.getUser().getTimeZone()), adapter,
                    null, a.getSyncCursor(), a.isDeadlineExportEnabled());
        }).withToken(accessToken);
    }

    private void finish(UUID accountId, String error) {
        update(accountId, a -> {
            a.setLastError(error);
            if (error == null) {
                a.setLastSyncAt(clock.instant());
            } else if (error.equals(Kind.AUTH_REVOKED.name())) {
                a.setSyncEnabled(false);   // nothing can be done until the User connects again
            }
        });
    }

    /** The User may have disconnected the account during the run. */
    private void update(UUID accountId, Consumer<CalendarAccount> change) {
        tx.executeWithoutResult(status -> accounts.findById(accountId).ifPresent(change));
    }

    // ---- Provider -> SPTM -------------------------------------------------------

    private Counts applyRemote(Session s, ChangeSet changes) {
        lock.acquire(s.userId());
        CalendarAccount account = accounts.findById(s.accountId())
                .orElseThrow(() -> ApiException.notFound("Calendar account"));
        Counts counts = new Counts();
        Set<String> listed = new HashSet<>();
        for (ExternalEvent event : changes.events()) {
            listed.add(event.externalId());
            if (!event.sptmDeadline()) {
                applyOne(account, event, counts);
            }
        }
        if (changes.full()) {
            for (Appointment a : appointments.findByCalendarAccountIdAndDeletedAtIsNull(account.getId())) {
                boolean inWindow = !a.getStartAt().isBefore(changes.windowStart())
                        && (changes.windowEnd() == null || a.getStartAt().isBefore(changes.windowEnd()));
                if (a.getExternalId() != null && inWindow && !listed.contains(a.getExternalId())) {
                    applyOne(account, ExternalEvent.removed(a.getExternalId(), null), counts);
                }
            }
        }
        account.setSyncCursor(changes.nextCursor());
        return counts;
    }

    private void applyOne(CalendarAccount account, ExternalEvent event, Counts counts) {
        Appointment local = findLocal(account, event).orElse(null);
        if (local == null) {
            if (!event.removed()) {
                Appointment a = new Appointment(account.getUser());
                a.setCalendarAccount(account);
                a.setExternalId(event.externalId());
                mapper.apply(event, a);
                appointments.save(a);
                counts.created++;
            }
            return;
        }
        switch (conflicts.detect(local, event)) {
            case KNOWN -> {
            }
            case SAME -> {
                local.setExternalEtag(event.etag());
                local.setLocallyModified(false);
                local.setConflictRemote(null);
            }
            case CONFLICT -> {
                local.setConflictRemote(mapper.toJson(event));
                counts.conflicts++;
            }
            case TAKE_REMOTE -> {
                if (event.removed()) {
                    local.markDeleted();
                    counts.removed++;
                } else {
                    local.setDeletedAt(null);
                    mapper.apply(event, local);
                    counts.updated++;
                }
            }
        }
    }

    private Optional<Appointment> findLocal(CalendarAccount account, ExternalEvent event) {
        Optional<Appointment> known = appointments.findByCalendarAccountIdAndExternalId(account.getId(), event.externalId());
        if (known.isPresent() || event.createKey() == null || !event.createKey().matches("[0-9a-f]{32}")) {
            return known;
        }
        // Created by an earlier run that ended before it could save the event id.
        String k = event.createKey();
        UUID key = UUID.fromString(k.substring(0, 8) + "-" + k.substring(8, 12) + "-" + k.substring(12, 16) + "-"
                + k.substring(16, 20) + "-" + k.substring(20));
        Optional<Appointment> created =
                appointments.findByCalendarAccountIdAndPushKeyAndExternalIdIsNull(account.getId(), key);
        created.ifPresent(a -> a.setExternalId(event.externalId()));
        return created;
    }

    // ---- SPTM -> provider -------------------------------------------------------

    /** What is sent; {@code version} tells afterwards whether the User changed the Appointment meanwhile. */
    private record Outgoing(ExternalEvent event, boolean deleted, UUID pushKey, long version) {
    }

    private boolean push(Session s, UUID appointmentId) {
        Outgoing out = tx.execute(status -> appointments.findById(appointmentId)
                .map(a -> new Outgoing(mapper.toExternal(a), a.isDeleted(), a.getPushKey(), a.getVersion()))
                .orElse(null));
        if (out == null) {
            return false;
        }
        String externalId = out.event().externalId();
        PushedEvent pushed = null;
        try {
            if (out.deleted()) {
                if (externalId != null) {
                    s.adapter().deleteEvent(s.accessToken(), externalId);
                }
            } else if (externalId == null) {
                UUID key = out.pushKey() == null ? appointmentId : out.pushKey();
                pushed = s.adapter().createEvent(s.accessToken(), key.toString(), out.event(), s.zone());
            } else {
                pushed = s.adapter().updateEvent(s.accessToken(), externalId, out.event().etag(), out.event(), s.zone());
            }
        } catch (CalendarProviderException e) {
            switch (e.kind()) {
                case CONFLICT, NOT_FOUND, REJECTED -> {
                    // Changed at the provider a moment ago: the next run fetches that version and compares.
                    log.info("Appointment not sent: appointment={} code={}", appointmentId, e.kind());
                    return false;
                }
                default -> throw e;
            }
        }
        PushedEvent saved = pushed;
        tx.executeWithoutResult(status -> {
            lock.acquire(s.userId());
            appointments.findById(appointmentId).ifPresent(a -> {
                if (saved != null) {
                    a.setExternalId(saved.externalId());
                    a.setExternalEtag(saved.etag());
                }
                if (a.getVersion() == out.version()) {
                    a.setLocallyModified(false);
                }
            });
        });
        return true;
    }

    /** FR-38. When the export is switched off, the events that SPTM created are removed again. */
    private int syncDeadlines(Session s) {
        int changed = 0;
        for (DeadlineRow row : queries.deadlinesToRemove(s.userId(), s.accountId(), !s.exportDeadlines())) {
            s.adapter().deleteEvent(s.accessToken(), row.externalId());
            queries.removeDeadline(s.accountId(), row.taskId());
            changed++;
        }
        if (!s.exportDeadlines()) {
            return changed;
        }
        for (DeadlineRow row : queries.deadlinesToExport(s.userId(), s.accountId(), MAX_DEADLINES_PER_RUN)) {
            Task task = tasks.findByIdAndUserIdAndDeletedAtIsNull(row.taskId(), s.userId()).orElse(null);
            if (task == null || task.getDueAt() == null) {
                continue;
            }
            ExternalEvent event = mapper.deadlineEvent(task);
            PushedEvent pushed = null;
            if (row.externalId() != null) {
                try {
                    pushed = s.adapter().updateEvent(s.accessToken(), row.externalId(), null, event, s.zone());
                } catch (CalendarProviderException e) {
                    if (e.kind() != Kind.NOT_FOUND) {
                        throw e;
                    }
                }
            }
            if (pushed == null) {
                String key = UUID.nameUUIDFromBytes((s.accountId() + ":" + row.taskId())
                        .getBytes(StandardCharsets.UTF_8)).toString();
                pushed = s.adapter().createEvent(s.accessToken(), key, event, s.zone());
            }
            queries.saveDeadline(s.accountId(), row, pushed.externalId());
            changed++;
        }
        return changed;
    }
}
