package edu.gtu.sptm.application.user;

import edu.gtu.sptm.application.user.UserDtos.ChangePasswordRequest;
import edu.gtu.sptm.application.user.UserDtos.MeResponse;
import edu.gtu.sptm.application.user.UserDtos.PreferencesDto;
import edu.gtu.sptm.application.user.UserDtos.UpdateProfileRequest;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.event.ReviewTimeChangedEvent;
import edu.gtu.sptm.domain.model.Preferences;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.PreferencesRepository;
import edu.gtu.sptm.persistence.RefreshTokenRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/** UC-1 Manage Account (profile part) and UC-18 Manage Settings (Preferences). */
@Service
@Transactional
public class UserService {

    private final UserRepository users;
    private final PreferencesRepository preferences;
    private final MissionStatementRepository missions;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationEventPublisher events;

    public UserService(UserRepository users, PreferencesRepository preferences,
                       MissionStatementRepository missions, RefreshTokenRepository refreshTokens,
                       PasswordEncoder passwordEncoder, ApplicationEventPublisher events) {
        this.users = users;
        this.preferences = preferences;
        this.missions = missions;
        this.refreshTokens = refreshTokens;
        this.passwordEncoder = passwordEncoder;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public MeResponse me(UUID userId) {
        return toMe(require(userId));
    }

    public MeResponse updateProfile(UUID userId, UpdateProfileRequest request) {
        User user = require(userId);
        user.setName(request.name().trim());
        user.setTimeZone(validZone(request.timeZone()));
        events.publishEvent(new ReviewTimeChangedEvent(userId));
        return toMe(user);
    }

    public void changePassword(UUID userId, ChangePasswordRequest request) {
        User user = require(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw ApiException.validation(Map.of("currentPassword", "is incorrect"));
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        refreshTokens.revokeAllOfUser(userId);   // sign out every other device
    }

    /** NFR-25: deletes the account and all personal data after re-entering the password. */
    public void deleteAccount(UUID userId, String password) {
        User user = require(userId);
        if (!passwordEncoder.matches(password, user.getPasswordHash())) {
            throw ApiException.validation(Map.of("password", "is incorrect"));
        }
        users.hardDelete(userId);
    }

    @Transactional
    public PreferencesDto getPreferences(UUID userId) {
        return toDto(preferencesOf(userId));
    }

    public PreferencesDto updatePreferences(UUID userId, PreferencesDto dto) {
        Preferences p = preferencesOf(userId);
        p.setLanguage(dto.language());
        p.setTheme(dto.theme());
        p.setDefaultView(dto.defaultView());
        p.setWeeklyReviewDay(dto.weeklyReviewDay());
        p.setWeeklyReviewTime(dto.weeklyReviewTime());
        p.setNotificationsEnabled(dto.notificationsEnabled());
        events.publishEvent(new ReviewTimeChangedEvent(userId));
        return toDto(p);
    }

    // ---- helpers shared with AuthService -------------------------------------

    public MeResponse toMe(User user) {
        return new MeResponse(user.getId(), user.getName(), user.getEmail(), user.getTimeZone(),
                user.getCreatedAt(), missions.existsByUserIdAndDeletedAtIsNull(user.getId()));
    }

    public static String validZone(String zone) {
        try {
            return ZoneId.of(zone.trim()).getId();
        } catch (DateTimeException e) {
            throw ApiException.validation(Map.of("timeZone", "is not a valid IANA time zone, e.g. Europe/Istanbul"));
        }
    }

    /** Days, weeks and "today" are always those of the User, not of the server. */
    @Transactional(readOnly = true)
    public ZoneId zoneOf(UUID userId) {
        return ZoneId.of(require(userId).getTimeZone());
    }

    private User require(UUID userId) {
        // A valid token whose account was deleted is treated as signed out.
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
    }

    private Preferences preferencesOf(UUID userId) {
        return preferences.findById(userId).orElseGet(() -> preferences.save(new Preferences(require(userId))));
    }

    private static PreferencesDto toDto(Preferences p) {
        return new PreferencesDto(p.getLanguage(), p.getTheme(), p.getDefaultView(),
                p.getWeeklyReviewDay(), p.getWeeklyReviewTime(), p.isNotificationsEnabled());
    }
}
