package edu.gtu.sptm.application.user;

import com.fasterxml.jackson.annotation.JsonFormat;
import edu.gtu.sptm.domain.enums.TaskView;
import edu.gtu.sptm.domain.enums.Theme;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/** Inputs and outputs of the account use cases (UC-1, UC-18). */
public final class UserDtos {

    private UserDtos() {
    }

    /**
     * @param hasMissionStatement false right after registration: the client then opens
     *                            the guided Mission Editor instead of the Dashboard (FR-5)
     */
    public record MeResponse(UUID id, String name, String email, String timeZone,
                             Instant createdAt, boolean hasMissionStatement) {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 64) String timeZone) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = PasswordRule.REGEX, message = PasswordRule.MESSAGE) String newPassword) {
    }

    public record DeleteAccountRequest(@NotBlank String password) {
    }

    /** FR-4. All fields are required: the client sends the whole settings screen. */
    public record PreferencesDto(
            @NotNull @Pattern(regexp = "en|tr", message = "must be 'en' or 'tr'") String language,
            @NotNull Theme theme,
            @NotNull TaskView defaultView,
            @NotNull DayOfWeek weeklyReviewDay,
            @NotNull @JsonFormat(pattern = "HH:mm") LocalTime weeklyReviewTime,
            @NotNull Boolean notificationsEnabled) {
    }
}
