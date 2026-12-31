package edu.gtu.sptm.domain.event;

import edu.gtu.sptm.domain.model.Task;

/** A Task has just become Completed (FR-42, FR-45). Handled inside the same transaction. */
public record TaskCompletedEvent(Task task) {
}
