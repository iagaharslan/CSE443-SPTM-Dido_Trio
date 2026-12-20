package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.SubMission;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SubMissionRepository extends JpaRepository<SubMission, UUID> {

    Optional<SubMission> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<SubMission> findByIdAndUserId(UUID id, UUID userId);

    List<SubMission> findByUserIdAndDeletedAtIsNullOrderByPositionAsc(UUID userId);

    /** FR-11: children must be moved or removed before their parent is removed. */
    boolean existsByParentIdAndDeletedAtIsNull(UUID parentId);
}
