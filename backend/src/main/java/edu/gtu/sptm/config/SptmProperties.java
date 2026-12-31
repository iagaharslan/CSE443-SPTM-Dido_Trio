package edu.gtu.sptm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/** Application settings under the {@code sptm.*} prefix (see application.yml). */
@ConfigurationProperties(prefix = "sptm")
public record SptmProperties(Cors cors, Jwt jwt, Crypto crypto, Calendar calendar) {

    public record Cors(List<String> allowedOrigins) {
    }

    /** HMAC secret (at least 32 bytes) and token lifetimes. */
    public record Jwt(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
    }

    /** Base64 of a 32-byte AES-256 key. */
    public record Crypto(String key) {
    }

    /** OAuth clients that the team registered at the calendar providers (FR-36). */
    public record Calendar(OAuthClient google, OAuthClient outlook) {
    }

    /** Without a client id the provider is reported as not configured; the rest of the application still works. */
    public record OAuthClient(String clientId, String clientSecret, String authUrl, String tokenUrl, String apiUrl) {

        public boolean isConfigured() {
            return clientId != null && !clientId.isBlank() && clientSecret != null && !clientSecret.isBlank();
        }
    }
}
