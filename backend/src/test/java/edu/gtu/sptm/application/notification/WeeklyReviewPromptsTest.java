package edu.gtu.sptm.application.notification;

import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;

/** FR-33: when is the next weekly review? */
class WeeklyReviewPromptsTest {

    private static Instant next(String now, String zone) {
        return WeeklyReviewPrompts.next(Instant.parse(now), ZoneId.of(zone), DayOfWeek.SUNDAY, LocalTime.of(20, 0));
    }

    @Test
    void usesTheUsersTimeZone() {
        assertThat(next("2026-12-30T10:00:00Z", "Europe/Istanbul")).isEqualTo("2027-01-03T17:00:00Z");
    }

    @Test
    void theExactMomentBelongsToThisWeek() {
        assertThat(next("2027-01-03T16:59:59Z", "Europe/Istanbul")).isEqualTo("2027-01-03T17:00:00Z");
        assertThat(next("2027-01-03T17:00:00Z", "Europe/Istanbul")).isEqualTo("2027-01-10T17:00:00Z");
    }

    @Test
    void keepsTheLocalTimeWhenTheClocksChange() {
        assertThat(next("2026-03-22T20:00:00Z", "Europe/Berlin")).isEqualTo("2026-03-29T18:00:00Z");
    }
}
