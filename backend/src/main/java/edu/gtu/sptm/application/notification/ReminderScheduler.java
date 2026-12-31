package edu.gtu.sptm.application.notification;

import edu.gtu.sptm.application.notification.NotificationDtos.NotificationCreated;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.Notification;
import edu.gtu.sptm.domain.model.Preferences;
import edu.gtu.sptm.domain.model.Reminder;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.persistence.NotificationRepository;
import edu.gtu.sptm.persistence.PreferencesRepository;
import edu.gtu.sptm.persistence.ReminderRepository;
import edu.gtu.sptm.persistence.UserChangeLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Control object of UC-17 Send Reminder (RAD Table 6: ReminderControl; FR-33, FR-48, FR-49), run by the
 * System Clock. Each User is handled in an own transaction: a failure for one does not stop the others.
 * Reminders that became due while the server was down are delivered at the next run.
 */
@Service
public class ReminderScheduler {

    private static final Logger log = LoggerFactory.getLogger(ReminderScheduler.class);

    private final ReminderRepository reminders;
    private final NotificationRepository notifications;
    private final PreferencesRepository preferences;
    private final WeeklyReviewPrompts prompts;
    private final UserChangeLock lock;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public ReminderScheduler(ReminderRepository reminders, NotificationRepository notifications,
                             PreferencesRepository preferences, WeeklyReviewPrompts prompts, UserChangeLock lock,
                             TransactionTemplate tx, ApplicationEventPublisher events, Clock clock) {
        this.reminders = reminders;
        this.notifications = notifications;
        this.preferences = preferences;
        this.prompts = prompts;
        this.lock = lock;
        this.tx = tx;
        this.events = events;
        this.clock = clock;
    }

    public void pollDueReminders() {
        Instant now = clock.instant();
        reminders.findUsersWithDueReminders(now).forEach(userId -> perUser(userId, id -> deliverDue(id, now)));
    }

    /** Gives every User without a pending prompt the next one (FR-33). */
    public void scheduleWeeklyReviewPrompts() {
        reminders.findUsersWithoutWeeklyPrompt().forEach(userId -> perUser(userId, prompts::ensureScheduled));
    }

    private void perUser(UUID userId, Consumer<UUID> work) {
        try {
            tx.executeWithoutResult(status -> {
                lock.acquire(userId);
                work.accept(userId);
            });
        } catch (RuntimeException e) {
            // Only ids and the error type: no personal content in logs (NFR-15).
            log.error("Reminder job failed for user {}: {}", userId, e.getClass().getSimpleName());
        }
    }

    private void deliverDue(UUID userId, Instant now) {
        boolean enabled = preferences.findById(userId).map(Preferences::isNotificationsEnabled).orElse(true);
        boolean weekly = false;
        for (Reminder reminder : reminders.lockDue(userId, now)) {
            reminder.markDelivered(now);
            weekly |= reminder.getTask() == null;
            if (isStillRelevant(reminder)) {
                Notification n = notifications.save(Notification.of(reminder, !enabled, now));
                events.publishEvent(new NotificationCreated(userId, NotificationService.toResponse(n)));
            }
        }
        reminders.flush();
        if (weekly) {
            prompts.ensureScheduled(userId);
        }
    }

    /** Nobody wants to be reminded of a Task that is already done or put away. */
    private static boolean isStillRelevant(Reminder reminder) {
        Task task = reminder.getTask();
        return task == null
                || (!task.isDeleted() && !task.isArchived() && task.getStatus() != TaskStatus.COMPLETED);
    }
}
