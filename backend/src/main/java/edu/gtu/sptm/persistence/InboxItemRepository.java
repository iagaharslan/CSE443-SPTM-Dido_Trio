package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.InboxItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InboxItemRepository extends JpaRepository<InboxItem, UUID> {

    Optional<InboxItem> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<InboxItem> findByIdAndUserId(UUID id, UUID userId);

    List<InboxItem> findByUserIdAndDeletedAtIsNullOrderByCapturedAtAsc(UUID userId);

    /** UC-11 step 2: unprocessed items, oldest first. */
    List<InboxItem> findByUserIdAndProcessedFalseAndDeletedAtIsNullOrderByCapturedAtAsc(UUID userId);

    /** FR-30: Dashboard counter. */
    long countByUserIdAndProcessedFalseAndDeletedAtIsNull(UUID userId);
}
