package edu.gtu.sptm.application.auth;

import edu.gtu.sptm.common.error.ApiException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoginThrottleTest {

    private Instant now = Instant.parse("2026-12-30T10:00:00Z");
    private final LoginThrottle throttle = new LoginThrottle(new Clock() {
        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    });

    private void fail(int times) {
        for (int i = 0; i < times; i++) {
            throttle.check("Ayse@example.com", "1.1.1.1");
            throttle.failed("ayse@example.com ", "1.1.1.1");
        }
    }

    @Test
    void blocksAfterFiveFailuresForFifteenMinutes() {
        fail(5);
        assertThatThrownBy(() -> throttle.check("ayse@example.com", "1.1.1.1")).isInstanceOf(ApiException.class);
        assertThatCode(() -> throttle.check("ayse@example.com", "2.2.2.2")).doesNotThrowAnyException();
        assertThatCode(() -> throttle.check("other@example.com", "1.1.1.1")).doesNotThrowAnyException();
        now = now.plus(Duration.ofMinutes(15));
        assertThatCode(() -> throttle.check("ayse@example.com", "1.1.1.1")).doesNotThrowAnyException();
    }

    @Test
    void successForgetsEarlierFailures() {
        fail(4);
        throttle.succeeded("ayse@example.com", "1.1.1.1");
        assertThatCode(() -> fail(5)).doesNotThrowAnyException();
    }
}
