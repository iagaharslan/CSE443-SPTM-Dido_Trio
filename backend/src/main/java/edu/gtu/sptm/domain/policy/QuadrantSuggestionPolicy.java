package edu.gtu.sptm.domain.policy;

import edu.gtu.sptm.domain.enums.Quadrant;

import java.time.Duration;
import java.time.Instant;

/**
 * Suggests the urgency of a Task from its due date and estimated effort (FR-25).
 * Importance cannot be derived from dates, so it is kept as given.
 * <p>
 * A Task is urgent when the time left before its due date, minus the effort it still
 * needs, is at most {@link #URGENCY_WINDOW}. Overdue Tasks are urgent; Tasks without a
 * due date are never urgent. Once the User picks a Quadrant, suggestions stop (FR-26).
 */
public final class QuadrantSuggestionPolicy {

    /** Slack at or below which a Task counts as urgent. */
    public static final Duration URGENCY_WINDOW = Duration.ofHours(48);

    /** Why the suggestion was made; the client shows a localized hint for it (NFR-4). */
    public enum Reason { NO_DUE_DATE, OVERDUE, DUE_SOON, NOT_DUE_SOON }

    public record Suggestion(Quadrant quadrant, Reason reason) {
    }

    private QuadrantSuggestionPolicy() {
    }

    public static Suggestion suggest(boolean important, Instant dueAt, Integer effortMinutes, Instant now) {
        if (dueAt == null) {
            return new Suggestion(Quadrant.of(important, false), Reason.NO_DUE_DATE);
        }
        if (!dueAt.isAfter(now)) {
            return new Suggestion(Quadrant.of(important, true), Reason.OVERDUE);
        }
        Duration effort = Duration.ofMinutes(effortMinutes == null ? 0 : Math.max(0, effortMinutes));
        Duration slack = Duration.between(now, dueAt).minus(effort);
        boolean urgent = slack.compareTo(URGENCY_WINDOW) <= 0;
        return new Suggestion(Quadrant.of(important, urgent), urgent ? Reason.DUE_SOON : Reason.NOT_DUE_SOON);
    }
}
