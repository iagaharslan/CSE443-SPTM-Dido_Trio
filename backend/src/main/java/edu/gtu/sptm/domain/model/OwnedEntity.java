package edu.gtu.sptm.domain.model;

import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/**
 * An entity that belongs to exactly one User. Every repository query on such an
 * entity is filtered by the owner, so a User can reach only his or her own data (NFR-27).
 */
@Getter
@Setter
@MappedSuperclass
public abstract class OwnedEntity extends VersionedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;
}
