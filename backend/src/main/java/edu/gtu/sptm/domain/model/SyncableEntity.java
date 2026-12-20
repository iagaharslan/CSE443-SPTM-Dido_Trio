package edu.gtu.sptm.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * An owned entity that is synchronized between devices (FR-50, FR-51).
 * <ul>
 *   <li>{@code deletedAt}: deletions are kept as tombstones so other devices learn about them.</li>
 *   <li>{@code syncSeq}: monotonic change cursor written by a database trigger; clients ask for
 *       "all changes after cursor N".</li>
 * </ul>
 */
@Getter
@Setter
@MappedSuperclass
public abstract class SyncableEntity extends OwnedEntity {

    @Column(name = "deleted_at")
    private Instant deletedAt;

    @Column(name = "sync_seq", insertable = false, updatable = false)
    private Long syncSeq;

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public void markDeleted() {
        if (deletedAt == null) {
            deletedAt = Instant.now();
        }
    }
}
