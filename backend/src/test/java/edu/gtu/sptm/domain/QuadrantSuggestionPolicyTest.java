package edu.gtu.sptm.domain;

import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.domain.policy.QuadrantSuggestionPolicy;
import edu.gtu.sptm.domain.policy.QuadrantSuggestionPolicy.Reason;
import edu.gtu.sptm.domain.policy.QuadrantSuggestionPolicy.Suggestion;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** FR-25 suggestion rule and FR-15 Task hierarchy. */
class QuadrantSuggestionPolicyTest {

    private static final Instant NOW = Instant.parse("2026-12-18T09:00:00Z");

    private static Suggestion suggest(boolean important, Duration untilDue, Integer effortMinutes) {
        return QuadrantSuggestionPolicy.suggest(important, untilDue == null ? null : NOW.plus(untilDue),
                effortMinutes, NOW);
    }

    @Test
    void withoutDueDateTaskIsNotUrgent() {
        assertThat(suggest(true, null, 600)).isEqualTo(new Suggestion(Quadrant.Q2_NOT_URGENT_IMPORTANT, Reason.NO_DUE_DATE));
        assertThat(suggest(false, null, null).quadrant()).isEqualTo(Quadrant.Q4_NOT_URGENT_NOT_IMPORTANT);
    }

    @Test
    void overdueTaskIsUrgent() {
        assertThat(suggest(true, Duration.ofHours(-1), null))
                .isEqualTo(new Suggestion(Quadrant.Q1_URGENT_IMPORTANT, Reason.OVERDUE));
        assertThat(suggest(false, Duration.ZERO, null).quadrant()).isEqualTo(Quadrant.Q3_URGENT_NOT_IMPORTANT);
    }

    @Test
    void dueWithinTheWindowIsUrgentAndBoundaryIsInclusive() {
        assertThat(suggest(true, Duration.ofHours(48), null).reason()).isEqualTo(Reason.DUE_SOON);
        assertThat(suggest(true, Duration.ofHours(48).plusMinutes(1), null).reason()).isEqualTo(Reason.NOT_DUE_SOON);
    }

    @Test
    void largeEffortMakesAFarDueDateUrgent() {
        // Due in 3 days, but 30 hours of work leave only 42 hours of slack.
        assertThat(suggest(true, Duration.ofDays(3), 30 * 60).quadrant()).isEqualTo(Quadrant.Q1_URGENT_IMPORTANT);
        assertThat(suggest(true, Duration.ofDays(3), 60).quadrant()).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
    }

    @Test
    void negativeEffortIsIgnored() {
        assertThat(suggest(true, Duration.ofDays(3), -5000).quadrant()).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
    }

    @Test
    void taskCannotBeMovedUnderItsOwnSubtask() {   // FR-15
        User user = new User("Ayse", "ayse@example.com", "hash");
        MissionStatement mission = new MissionStatement(user, "Mission");
        Task root = new Task(user, mission, "root");
        Task child = new Task(user, mission, "child");
        Task grandChild = new Task(user, mission, "grandchild");
        child.moveUnder(root);
        grandChild.moveUnder(child);
        assertThat(grandChild.depth()).isEqualTo(3);

        assertThatThrownBy(() -> root.moveUnder(grandChild)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> root.moveUnder(root)).isInstanceOf(IllegalArgumentException.class);
        grandChild.moveUnder(null);
        assertThat(grandChild.getParent()).isNull();
    }
}
