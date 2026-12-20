package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Reminder;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface ReminderRepository extends JpaRepository<Reminder, UUID> {

    /** UC-17: reminders whose time has come and that were not delivered yet. */
    List<Reminder> findByDeliveredFalseAndDeletedAtIsNullAndRemindAtLessThanEqualOrderByRemindAtAsc(
            Instant now, Limit limit);
}
