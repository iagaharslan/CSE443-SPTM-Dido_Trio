package edu.gtu.sptm.domain;

import edu.gtu.sptm.domain.enums.InboxOutcome;
import edu.gtu.sptm.domain.enums.InboxSource;
import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.InboxItem;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.MissionVersion;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.User;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit tests of the rules that live inside the domain classes. */
class DomainModelTest {

    private final User ayse = new User("Ayse", "Ayse@Example.com", "hash");
    private final MissionStatement mission = new MissionStatement(ayse, "To live with integrity");

    @Test
    void emailIsNormalized() {
        assertThat(ayse.getEmail()).isEqualTo("ayse@example.com");
    }

    @Test
    void revisingMissionKeepsPreviousTextAsVersion() {   // FR-7
        MissionVersion v1 = mission.revise("To live with integrity and keep learning");
        MissionVersion v2 = mission.revise("To live with integrity, keep learning and support my family");

        assertThat(v1.getVersionNo()).isEqualTo(1);
        assertThat(v1.getText()).isEqualTo("To live with integrity");
        assertThat(v2.getVersionNo()).isEqualTo(2);
        assertThat(mission.getText()).endsWith("support my family");
        assertThat(mission.getHistory()).containsExactly(v1, v2);
    }

    @Test
    void unchangedMissionTextCreatesNoVersion() {
        assertThat(mission.revise("  To live with integrity ")).isNull();
        assertThat(mission.getHistory()).isEmpty();
    }

    @Test
    void emptyMissionIsRejected() {   // UC-2 alt. flow 3a
        assertThatThrownBy(() -> mission.revise("   ")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void userOverrideWinsOverLaterSuggestions() {   // FR-25, FR-26
        Task task = new Task(ayse, mission, "Prepare CSE443 RAD");
        task.applySuggestedQuadrant(Quadrant.Q1_URGENT_IMPORTANT);
        assertThat(task.getQuadrant()).isEqualTo(Quadrant.Q1_URGENT_IMPORTANT);

        task.overrideQuadrant(Quadrant.Q2_NOT_URGENT_IMPORTANT);
        task.applySuggestedQuadrant(Quadrant.Q3_URGENT_NOT_IMPORTANT);
        assertThat(task.getQuadrant()).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
    }

    @Test
    void completingTaskSetsCompletionTimeOnlyOnce() {   // FR-42, FR-45
        Task task = new Task(ayse, mission, "RAD");
        assertThat(task.changeStatus(TaskStatus.COMPLETED)).isTrue();
        assertThat(task.getCompletedAt()).isNotNull();
        assertThat(task.changeStatus(TaskStatus.COMPLETED)).isFalse();

        task.changeStatus(TaskStatus.IN_PROGRESS);
        assertThat(task.getCompletedAt()).isNull();
    }

    @Test
    void hierarchyDetectsCycles() {   // FR-15
        Task root = new Task(ayse, mission, "root");
        Task child = new Task(ayse, mission, "child");
        Task grandChild = new Task(ayse, mission, "grandchild");
        child.setParent(root);
        grandChild.setParent(child);

        assertThat(grandChild.depth()).isEqualTo(3);
        assertThat(grandChild.isSelfOrAncestor(root)).isTrue();   // root under grandChild would be a cycle
        assertThat(root.isSelfOrAncestor(grandChild)).isFalse();
    }

    @Test
    void inboxItemCanBeProcessedOnlyOnce() {   // FR-31
        InboxItem item = new InboxItem(ayse, "renew passport", InboxSource.VOICE);
        item.process(InboxOutcome.TRASH, null);
        assertThat(item.isProcessed()).isTrue();
        assertThatThrownBy(() -> item.process(InboxOutcome.TRASH, null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void makeTaskOutcomeNeedsTheTask() {
        InboxItem item = new InboxItem(ayse, "renew passport", InboxSource.TEXT);
        assertThatThrownBy(() -> item.process(InboxOutcome.TASK, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
