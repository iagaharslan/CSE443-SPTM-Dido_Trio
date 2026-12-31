package edu.gtu.sptm.domain.event;

import edu.gtu.sptm.domain.model.SubMission;

/** A Sub-mission has just become Completed (FR-42, FR-45). Handled inside the same transaction. */
public record SubMissionCompletedEvent(SubMission subMission) {
}
