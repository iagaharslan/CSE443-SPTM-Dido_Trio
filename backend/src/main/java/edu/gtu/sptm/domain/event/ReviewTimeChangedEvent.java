package edu.gtu.sptm.domain.event;

import java.util.UUID;

/** The User's Preferences or time zone changed, so the next Weekly Review prompt may move (FR-33). */
public record ReviewTimeChangedEvent(UUID userId) {
}
