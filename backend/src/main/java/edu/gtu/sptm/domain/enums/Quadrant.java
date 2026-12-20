package edu.gtu.sptm.domain.enums;

/**
 * The four Quadrants of Covey's Time Management Matrix (FR-24).
 * A Task's Quadrant is derived from its importance and urgency; the database
 * computes the same value in a generated column so both can never disagree.
 */
public enum Quadrant {
    Q1_URGENT_IMPORTANT(true, true),
    Q2_NOT_URGENT_IMPORTANT(true, false),
    Q3_URGENT_NOT_IMPORTANT(false, true),
    Q4_NOT_URGENT_NOT_IMPORTANT(false, false);

    private final boolean important;
    private final boolean urgent;

    Quadrant(boolean important, boolean urgent) {
        this.important = important;
        this.urgent = urgent;
    }

    public boolean isImportant() {
        return important;
    }

    public boolean isUrgent() {
        return urgent;
    }

    public static Quadrant of(boolean important, boolean urgent) {
        for (Quadrant q : values()) {
            if (q.important == important && q.urgent == urgent) {
                return q;
            }
        }
        throw new IllegalStateException("unreachable");
    }
}
