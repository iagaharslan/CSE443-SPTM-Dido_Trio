package edu.gtu.sptm.application.auth;

import edu.gtu.sptm.application.auth.AuthDtos.AuthResponse;
import edu.gtu.sptm.application.auth.AuthDtos.LoginRequest;
import edu.gtu.sptm.application.auth.AuthDtos.RegisterRequest;
import edu.gtu.sptm.application.user.UserService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.model.Preferences;
import edu.gtu.sptm.domain.model.RefreshToken;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.PreferencesRepository;
import edu.gtu.sptm.persistence.RefreshTokenRepository;
import edu.gtu.sptm.persistence.UserRepository;
import edu.gtu.sptm.security.TokenService;
import edu.gtu.sptm.security.TokenService.AccessToken;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/** UC-1 Manage Account: register (FR-1), log in (FR-2, FR-3), refresh, log out. */
@Service
@Transactional
public class AuthService {

    /** FR-3: one message for unknown e-mail and wrong password. */
    static final String BAD_CREDENTIALS = "E-mail or password is incorrect";

    private final UserRepository users;
    private final PreferencesRepository preferences;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokens;
    private final UserService userService;
    private final LoginThrottle throttle;
    /** Compared against when the e-mail is unknown, so both cases take the same time. */
    private final String dummyHash;

    public AuthService(UserRepository users, PreferencesRepository preferences,
                       RefreshTokenRepository refreshTokens, PasswordEncoder passwordEncoder,
                       TokenService tokens, UserService userService, LoginThrottle throttle) {
        this.users = users;
        this.preferences = preferences;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.userService = userService;
        this.throttle = throttle;
        this.dummyHash = passwordEncoder.encode("timing-equalizer");
    }

    public AuthResponse register(RegisterRequest req, String fallbackDevice) {
        String email = req.email().trim().toLowerCase();
        if (users.existsByEmail(email)) {
            throw ApiException.conflict("An account with this e-mail already exists");
        }
        User user = new User(req.name().trim(), email, passwordEncoder.encode(req.password()));
        user.setConsentAt(Instant.now());
        if (req.timeZone() != null && !req.timeZone().isBlank()) {
            user.setTimeZone(UserService.validZone(req.timeZone()));
        }
        users.save(user);

        Preferences prefs = new Preferences(user);
        if (req.language() != null) {
            prefs.setLanguage(req.language());
        }
        preferences.save(prefs);

        return issueTokens(user, UUID.randomUUID(), deviceName(req.deviceName(), fallbackDevice));
    }

    public AuthResponse login(LoginRequest req, String fallbackDevice, String ip) {
        throttle.check(req.email(), ip);
        User user = users.findByEmail(req.email().trim()).orElse(null);
        boolean passwordOk = passwordEncoder.matches(req.password(), user != null ? user.getPasswordHash() : dummyHash);
        if (user == null || !passwordOk) {
            throttle.failed(req.email(), ip);
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS, BAD_CREDENTIALS);
        }
        throttle.succeeded(req.email(), ip);
        return issueTokens(user, UUID.randomUUID(), deviceName(req.deviceName(), fallbackDevice));
    }

    /**
     * Exchanges a refresh token for a new pair (rotation). Presenting a token that was
     * already used revokes its whole family: someone else may hold a copy.
     * No rollback on ApiException, so that revocation is committed.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public AuthResponse refresh(String refreshTokenValue) {
        RefreshToken stored = refreshTokens.findByTokenHash(TokenService.sha256(refreshTokenValue))
                .orElseThrow(AuthService::invalidRefresh);
        if (stored.getRevokedAt() != null) {
            refreshTokens.revokeFamily(stored.getFamilyId());
            throw invalidRefresh();
        }
        if (!stored.isUsable(Instant.now())) {
            throw invalidRefresh();
        }
        stored.revoke();
        return issueTokens(stored.getUser(), stored.getFamilyId(), stored.getDeviceName());
    }

    /** Idempotent: an unknown or already revoked token is simply ignored. */
    public void logout(String refreshTokenValue) {
        refreshTokens.findByTokenHash(TokenService.sha256(refreshTokenValue)).ifPresent(RefreshToken::revoke);
    }

    public void logoutEverywhere(UUID userId) {
        refreshTokens.revokeAllOfUser(userId);
    }

    private AuthResponse issueTokens(User user, UUID familyId, String deviceName) {
        AccessToken access = tokens.createAccessToken(user);
        String refreshValue = tokens.newRefreshTokenValue();
        Instant refreshExpiry = tokens.refreshTokenExpiry();
        refreshTokens.save(new RefreshToken(user, familyId, TokenService.sha256(refreshValue), deviceName, refreshExpiry));
        return new AuthResponse("Bearer", access.value(), access.expiresAt(), refreshValue, refreshExpiry,
                userService.toMe(user));
    }

    private static String deviceName(String given, String fallback) {
        String name = given != null && !given.isBlank() ? given : fallback;
        if (name == null) {
            return null;
        }
        return name.length() > 100 ? name.substring(0, 100) : name;
    }

    private static ApiException invalidRefresh() {
        return new ApiException(ErrorCode.UNAUTHENTICATED, "Refresh token is invalid or expired; please log in again");
    }
}
