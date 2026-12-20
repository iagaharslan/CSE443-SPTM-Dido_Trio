package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    Optional<Appointment> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** NFR-7: look up by provider id before inserting, so a re-run sync never duplicates. */
    Optional<Appointment> findByCalendarAccountIdAndExternalId(UUID calendarAccountId, String externalId);

    /** FR-41: today's Appointments; also used by the calendar view. */
    List<Appointment> findByUserIdAndDeletedAtIsNullAndStartAtLessThanAndEndAtGreaterThanEqualOrderByStartAtAsc(
            UUID userId, Instant rangeEnd, Instant rangeStart);
}
