package edu.gtu.sptm.jobs;

import edu.gtu.sptm.application.calendar.CalendarSyncService;
import edu.gtu.sptm.application.notification.ReminderScheduler;
import edu.gtu.sptm.application.task.UrgencyRefresher;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The System Clock actor of the RAD: starts all time-driven work (SDD 3.6). The jobs themselves are safe to run
 * on several servers at once; {@code sptm.jobs.enabled=false} turns them off on servers that only serve the API.
 */
@Component
@ConditionalOnProperty(name = "sptm.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class ScheduledJobs {

    private final ReminderScheduler reminders;
    private final CalendarSyncService calendars;
    private final UrgencyRefresher urgency;

    public ScheduledJobs(ReminderScheduler reminders, CalendarSyncService calendars, UrgencyRefresher urgency) {
        this.reminders = reminders;
        this.calendars = calendars;
        this.urgency = urgency;
    }

    /** UC-17: within one minute of the Reminder time. */
    @Scheduled(fixedDelayString = "${sptm.jobs.reminders-interval}")
    void reminders() {
        reminders.scheduleWeeklyReviewPrompts();
        reminders.pollDueReminders();
    }

    /** UC-13, periodic part. */
    @Scheduled(fixedDelayString = "${sptm.jobs.calendar-interval}")
    void calendars() {
        calendars.synchronizeAll();
    }

    @Scheduled(fixedDelayString = "10m")
    void urgency() {
        urgency.refreshAll();
    }
}
