package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Reminder;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ReminderRepository extends JpaRepository<Reminder, UUID> {

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<Reminder> findByIdAndUserId(UUID id, UUID userId);

    /** UC-17: Users with reminders whose time has come. */
    @Query("""
            select distinct r.user.id from Reminder r
            where r.delivered = false and r.deletedAt is null and r.remindAt <= :now
            """)
    List<UUID> findUsersWithDueReminders(Instant now);

    /** Locks the rows, so that two servers never deliver the same reminder; rows locked by another are skipped. */
    @Query(value = """
            select * from reminders
            where user_id = :userId and delivered = false and deleted_at is null and remind_at <= :now
            order by remind_at for update skip locked
            """, nativeQuery = true)
    List<Reminder> lockDue(UUID userId, Instant now);

    /** FR-33: the one pending weekly review prompt. */
    @Query("""
            select r from Reminder r
            where r.user.id = :userId and r.kind = edu.gtu.sptm.domain.enums.ReminderKind.WEEKLY_REVIEW
              and r.delivered = false and r.deletedAt is null
            """)
    Optional<Reminder> findPendingWeeklyReview(UUID userId);

    @Query("""
            select u.id from User u where not exists (
                select 1 from Reminder r
                where r.user = u and r.kind = edu.gtu.sptm.domain.enums.ReminderKind.WEEKLY_REVIEW
                  and r.delivered = false and r.deletedAt is null)
            """)
    List<UUID> findUsersWithoutWeeklyPrompt();
}
