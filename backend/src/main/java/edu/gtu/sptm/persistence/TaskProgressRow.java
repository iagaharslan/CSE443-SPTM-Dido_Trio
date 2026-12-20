package edu.gtu.sptm.persistence;

import java.util.UUID;

/**
 * Task counts of one Sub-mission for the progress view (FR-43).
 * {@code subMissionId} is null for Tasks linked only to the Mission Statement.
 */
public record TaskProgressRow(UUID subMissionId, long total, long completed) {
}
