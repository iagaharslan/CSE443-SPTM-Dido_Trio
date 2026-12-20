package edu.gtu.sptm.domain;

import edu.gtu.sptm.domain.enums.Quadrant;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class QuadrantTest {

    @Test
    void everyCombinationMapsToExactlyOneQuadrant() {   // FR-24
        assertThat(Quadrant.of(true, true)).isEqualTo(Quadrant.Q1_URGENT_IMPORTANT);
        assertThat(Quadrant.of(true, false)).isEqualTo(Quadrant.Q2_NOT_URGENT_IMPORTANT);
        assertThat(Quadrant.of(false, true)).isEqualTo(Quadrant.Q3_URGENT_NOT_IMPORTANT);
        assertThat(Quadrant.of(false, false)).isEqualTo(Quadrant.Q4_NOT_URGENT_NOT_IMPORTANT);
    }
}
