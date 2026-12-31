package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.TimeEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, UUID> {

    Optional<TimeEntry> findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(UUID userId);

    Optional<TimeEntry> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<TimeEntry> findByIdAndUserId(UUID id, UUID userId);

    List<TimeEntry> findByTaskIdAndUserIdAndDeletedAtIsNullOrderByStartedAtDesc(UUID taskId, UUID userId);

    List<TimeEntry> findByUserIdAndDeletedAtIsNullOrderByStartedAtAsc(UUID userId);
}
