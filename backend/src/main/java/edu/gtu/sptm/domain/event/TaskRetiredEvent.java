package edu.gtu.sptm.domain.event;

import edu.gtu.sptm.domain.model.Task;

/** A Task was archived or removed, so nothing may keep running on it (FR-18, FR-19). */
public record TaskRetiredEvent(Task task) {
}
