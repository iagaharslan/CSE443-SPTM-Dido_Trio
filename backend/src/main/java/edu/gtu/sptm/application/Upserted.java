package edu.gtu.sptm.application;

/**
 * Result of a create-or-update call. Offline clients may send the same row (same UUID)
 * more than once; the second call updates instead of duplicating (NFR-7).
 * The boundary answers 201 when {@code created}, otherwise 200.
 */
public record Upserted<T>(T body, boolean created) {
}
