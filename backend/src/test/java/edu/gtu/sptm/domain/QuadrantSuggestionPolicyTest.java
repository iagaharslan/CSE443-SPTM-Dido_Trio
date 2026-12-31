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

    private static Suggestion suggest(Duration untilDue, Integer effortMinutes, boolean subMission) {
        return QuadrantSuggestionPolicy.suggest(untilDue == null ? null : NOW.plus(untilDue), effortMinutes,
                subMission, NOW);
    }

    @Test
    void withoutDueDateTaskIsNotUrgent() {
        assertThat(suggest(null, null, true)).isEqualTo(new Suggestion(Quadrant.Q2_NOT_URGENT_IMPORTANT, Reason.NO_DUE_DATE));
        assertThat(suggest(null, null, false).quadrant()).isEqualTo(Quadrant.Q4_NOT_URGENT_NOT_IMPORTANT);
    }

    @Test
    void overdueTaskIsUrgent() {
        assertThat(suggest(Duration.ofHours(-1), null, true))
                .isEqualTo(new Suggestion(Quadrant.Q1_URGENT_IMPORTANT, Reason.OVERDUE));
        assertThat(suggest(Duration.ZERO, null, false).quadrant()).isEqualTo(Quadrant.Q3_URGENT_NOT_IMPORTANT);
    }

    @Test
    void dueWithinTwoDaysIsUrgentAndBoundaryIsInclusive() {
        assertThat(suggest(Duration.ofDays(2), null, true).reason()).isEqualTo(Reason.DUE_SOON);
        assertThat(suggest(Duration.ofDays(2).plusMinutes(1), null, true).reason()).isEqualTo(Reason.NOT_DUE_SOON);
    }

    @Test
    void importantWhenLinkedToASubMissionOrWithEnoughEffort() {
        Duration far = Duration.ofDays(9);
        assertThat(suggest(far, 44, false).quadrant()).isEqualTo(Quadrant.Q4_NOT_URGENT_NOT_IMPORTANT);
        assertThat(suggest(far, 45, false).quadrant()).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
        assertThat(suggest(far, null, true).quadrant()).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
    }

    @Test
    void theUsersOwnImportanceIsKept() {
        assertThat(QuadrantSuggestionPolicy.suggest(false, NOW, NOW).quadrant()).isEqualTo(Quadrant.Q3_URGENT_NOT_IMPORTANT);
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
