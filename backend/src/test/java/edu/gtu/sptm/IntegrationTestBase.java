package edu.gtu.sptm;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;

import java.security.SecureRandom;
import java.util.Base64;

/**
 * One PostgreSQL container shared by all integration tests (Docker required).
 * Flyway runs the real migrations against it.
 */
@SpringBootTest
public abstract class IntegrationTestBase {

    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    /** Random per test run: no key is stored in the repository and no .env is needed. */
    private static final String JWT_SECRET = randomKey();
    private static final String CRYPTO_KEY = randomKey();

    static {
        POSTGRES.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("sptm.jwt.secret", () -> JWT_SECRET);
        registry.add("sptm.crypto.key", () -> CRYPTO_KEY);
        // Tests start the jobs themselves, at a defined moment.
        registry.add("sptm.jobs.enabled", () -> "false");
        CalendarStub.register(registry);
    }

    private static String randomKey() {
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        return Base64.getEncoder().encodeToString(key);
    }
}
