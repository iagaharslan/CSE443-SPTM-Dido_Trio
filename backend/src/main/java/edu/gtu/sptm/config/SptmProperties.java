package edu.gtu.sptm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

/** Application settings under the {@code sptm.*} prefix (see application.yml). */
@ConfigurationProperties(prefix = "sptm")
public record SptmProperties(Cors cors, Jwt jwt, Crypto crypto) {

    public record Cors(List<String> allowedOrigins) {
    }

    /** HMAC secret (at least 32 bytes) and token lifetimes. */
    public record Jwt(String secret, Duration accessTokenTtl, Duration refreshTokenTtl) {
    }

    /** Base64 of a 32-byte AES-256 key. */
    public record Crypto(String key) {
    }
}
