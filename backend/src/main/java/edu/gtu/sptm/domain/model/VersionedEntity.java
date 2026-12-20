package edu.gtu.sptm.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.Version;
import lombok.Getter;

/** Adds optimistic locking so concurrent edits from two devices are detected. */
@Getter
@MappedSuperclass
public abstract class VersionedEntity extends AuditedEntity {

    @Version
    @Column(name = "version", nullable = false)
    private long version;
}
