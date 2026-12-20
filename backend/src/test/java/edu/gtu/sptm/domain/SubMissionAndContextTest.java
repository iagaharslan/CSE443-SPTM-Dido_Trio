package edu.gtu.sptm.domain;

import edu.gtu.sptm.domain.model.Context;
import edu.gtu.sptm.domain.model.SubMission;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Domain rules of Sub-missions (FR-9) and Contexts (FR-28). */
class SubMissionAndContextTest {

    @Test
    void subMissionCanBeMovedAndBackToTopLevel() {   // FR-9
        SubMission career = new SubMission();
        SubMission degree = new SubMission();
        SubMission health = new SubMission();
        degree.moveUnder(career);
        assertThat(degree.getParent()).isSameAs(career);

        degree.moveUnder(health);
        assertThat(degree.getParent()).isSameAs(health);

        degree.moveUnder(null);
        assertThat(degree.getParent()).isNull();
    }

    @Test
    void subMissionCannotBePlacedUnderItselfOrADescendant() {   // FR-9
        SubMission career = new SubMission();
        SubMission degree = new SubMission();
        SubMission thesis = new SubMission();
        degree.moveUnder(career);
        thesis.moveUnder(degree);

        assertThatThrownBy(() -> career.moveUnder(thesis)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> career.moveUnder(career)).isInstanceOf(IllegalArgumentException.class);
        assertThat(career.getParent()).isNull();
    }

    @Test
    void contextNamesAreNormalizedWithAtSign() {   // FR-28
        assertThat(Context.normalize("work")).isEqualTo("@work");
        assertThat(Context.normalize("  @home ")).isEqualTo("@home");
        assertThat(Context.normalize("@my desk")).isEqualTo("@my desk");
    }

    @Test
    void emptyContextNamesAreRejected() {
        for (String bad : new String[]{null, "", "   ", "@", " @ ", "@ x"}) {
            assertThatThrownBy(() -> Context.normalize(bad))
                    .as("name '%s'", bad)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
