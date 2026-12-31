package edu.gtu.sptm.application.auth;

import edu.gtu.sptm.application.user.PasswordRule;
import edu.gtu.sptm.application.user.UserDtos.MeResponse;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** Inputs and outputs of UC-1 Manage Account (register, log in, log out). */
public final class AuthDtos {

    private AuthDtos() {
    }

    /**
     * FR-1. {@code acceptPrivacyPolicy} records explicit consent (NFR-25, KVKK).
     * Password max 72: bcrypt ignores longer input.
     */
    public record RegisterRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = PasswordRule.REGEX, message = PasswordRule.MESSAGE) String password,
            @AssertTrue(message = "consent is required") boolean acceptPrivacyPolicy,
            @Size(max = 64) String timeZone,
            @Pattern(regexp = "en|tr", message = "must be 'en' or 'tr'") String language,
            @Size(max = 100) String deviceName) {
    }

    public record LoginRequest(
            @NotBlank String email,
            @NotBlank String password,
            @Size(max = 100) String deviceName) {
    }

    public record RefreshRequest(@NotBlank String refreshToken) {
    }

    public record AuthResponse(
            String tokenType,
            String accessToken,
            Instant accessTokenExpiresAt,
            String refreshToken,
            Instant refreshTokenExpiresAt,
            MeResponse user) {
    }
}
