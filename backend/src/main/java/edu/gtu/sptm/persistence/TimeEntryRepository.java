package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.TimeEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TimeEntryRepository extends JpaRepository<TimeEntry, UUID> {

    Optional<TimeEntry> findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(UUID userId);

    List<TimeEntry> findByUserIdAndDeletedAtIsNullAndStartedAtBetween(UUID userId, Instant from, Instant to);
}
