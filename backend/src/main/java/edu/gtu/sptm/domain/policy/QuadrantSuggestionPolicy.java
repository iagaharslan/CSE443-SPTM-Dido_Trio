package edu.gtu.sptm.domain.policy;

import edu.gtu.sptm.domain.enums.Quadrant;

import java.time.Duration;
import java.time.Instant;

/**
 * Suggests the Quadrant of a Task (FR-25). The client applies the same rule for instant feedback
 * (SDD 3.2.3), so both sides must change together.
 * <ul>
 *   <li>Urgent: due within {@link #URGENCY_WINDOW}, or overdue. Without a due date never urgent.</li>
 *   <li>Important: linked to a Sub-mission, or an effort of at least {@link #IMPORTANT_EFFORT_MINUTES}.</li>
 * </ul>
 * Once the User picks a Quadrant, suggestions stop (FR-26).
 */
public final class QuadrantSuggestionPolicy {

    public static final Duration URGENCY_WINDOW = Duration.ofDays(2);
    public static final int IMPORTANT_EFFORT_MINUTES = 45;

    /** Why the urgency was suggested; the client shows a localized hint for it (NFR-4). */
    public enum Reason { NO_DUE_DATE, OVERDUE, DUE_SOON, NOT_DUE_SOON }

    public record Suggestion(Quadrant quadrant, Reason reason) {
    }

    private QuadrantSuggestionPolicy() {
    }

    public static Suggestion suggest(Instant dueAt, Integer effortMinutes, boolean linkedToSubMission, Instant now) {
        return suggest(isImportant(effortMinutes, linkedToSubMission), dueAt, now);
    }

    /** For a User who already decided about the importance and only asks for the urgency. */
    public static Suggestion suggest(boolean important, Instant dueAt, Instant now) {
        Reason reason;
        if (dueAt == null) {
            reason = Reason.NO_DUE_DATE;
        } else if (!dueAt.isAfter(now)) {
            reason = Reason.OVERDUE;
        } else {
            reason = dueAt.isAfter(now.plus(URGENCY_WINDOW)) ? Reason.NOT_DUE_SOON : Reason.DUE_SOON;
        }
        boolean urgent = reason == Reason.OVERDUE || reason == Reason.DUE_SOON;
        return new Suggestion(Quadrant.of(important, urgent), reason);
    }

    static boolean isImportant(Integer effortMinutes, boolean linkedToSubMission) {
        return linkedToSubMission || (effortMinutes != null && effortMinutes >= IMPORTANT_EFFORT_MINUTES);
    }
}
