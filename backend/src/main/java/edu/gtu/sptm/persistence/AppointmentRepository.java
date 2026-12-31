package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AppointmentRepository extends JpaRepository<Appointment, UUID> {

    Optional<Appointment> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** NFR-7: look up by provider id before inserting, so a re-run sync never duplicates. */
    Optional<Appointment> findByCalendarAccountIdAndExternalId(UUID calendarAccountId, String externalId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<Appointment> findByIdAndUserId(UUID id, UUID userId);

    /** Created at the provider earlier, but the answer with the event id was lost. */
    Optional<Appointment> findByCalendarAccountIdAndPushKeyAndExternalIdIsNull(UUID calendarAccountId, UUID pushKey);

    /** FR-41: Appointments that touch the range; one that ends exactly at its start does not count. */
    @Query("""
            select a from Appointment a
            where a.user.id = :userId and a.deletedAt is null and a.startAt < :to
              and (a.endAt > :from or a.startAt = :from)
            order by a.startAt, a.id
            """)
    List<Appointment> findInRange(UUID userId, Instant from, Instant to);

    /** FR-39: Appointments that wait for the User's choice. */
    List<Appointment> findByUserIdAndConflictRemoteIsNotNullAndDeletedAtIsNullOrderByStartAtAsc(UUID userId);

    /** Changes to send to the provider, removals included; conflicts wait for the User (FR-37, FR-39). */
    @Query("""
            select a.id from Appointment a
            where a.calendarAccount.id = :accountId and a.locallyModified = true and a.conflictRemote is null
            order by a.updatedAt
            """)
    List<UUID> findIdsToPush(UUID accountId);

    List<Appointment> findByCalendarAccountId(UUID calendarAccountId);

    List<Appointment> findByCalendarAccountIdAndDeletedAtIsNull(UUID calendarAccountId);

    List<Appointment> findByUserIdAndDeletedAtIsNullOrderByStartAtAsc(UUID userId);

    /** Imported from an .ics file earlier (NFR-21). */
    Optional<Appointment> findByUserIdAndExternalIdAndCalendarAccountIsNull(UUID userId, String externalId);
}
