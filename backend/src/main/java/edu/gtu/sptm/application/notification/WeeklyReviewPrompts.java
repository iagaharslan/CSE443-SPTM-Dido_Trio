package edu.gtu.sptm.application.notification;

import edu.gtu.sptm.application.notification.NotificationDtos.PostponeResponse;
import edu.gtu.sptm.domain.event.ReviewTimeChangedEvent;
import edu.gtu.sptm.domain.model.Preferences;
import edu.gtu.sptm.domain.model.Reminder;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.PreferencesRepository;
import edu.gtu.sptm.persistence.ReminderRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.Optional;
import java.util.UUID;

/**
 * Keeps exactly one pending WEEKLY_REVIEW Reminder per User (FR-33). It is an ordinary Reminder, so
 * the scheduler delivers it like any other (UC-17).
 */
@Service
@Transactional
public class WeeklyReviewPrompts {

    static final Duration POSTPONE = Duration.ofHours(24);

    private final ReminderRepository reminders;
    private final PreferencesRepository preferences;
    private final UserRepository users;
    private final Clock clock;

    public WeeklyReviewPrompts(ReminderRepository reminders, PreferencesRepository preferences, UserRepository users,
                               Clock clock) {
        this.reminders = reminders;
        this.preferences = preferences;
        this.users = users;
        this.clock = clock;
    }

    /** Creates the next prompt when none is pending, e.g. for a new User or after a delivery. */
    public void ensureScheduled(UUID userId) {
        users.findById(userId).ifPresent(user -> {
            if (reminders.findPendingWeeklyReview(userId).isEmpty()) {
                reminders.saveAndFlush(Reminder.weeklyReview(user, nextTime(user)));
            }
        });
    }

    /** FR-4: a new day, time or time zone moves the pending prompt. */
    @EventListener
    public void onReviewTimeChanged(ReviewTimeChangedEvent event) {
        reminders.findPendingWeeklyReview(event.userId())
                .ifPresentOrElse(r -> r.setRemindAt(nextTime(r.getUser())), () -> ensureScheduled(event.userId()));
    }

    /** UC-12 alternative flow 2a "Later": the prompt is repeated in 24 hours, then weekly again. */
    public PostponeResponse postpone(UUID userId) {
        ensureScheduled(userId);
        Reminder pending = reminders.findPendingWeeklyReview(userId).orElseThrow();
        Instant later = clock.instant().plus(POSTPONE);
        if (pending.getRemindAt().isAfter(later)) {
            pending.setRemindAt(later);
        }
        return new PostponeResponse(pending.getRemindAt());
    }

    private Instant nextTime(User user) {
        Optional<Preferences> p = preferences.findById(user.getId());
        return next(clock.instant(), ZoneId.of(user.getTimeZone()),
                p.map(Preferences::getWeeklyReviewDay).orElse(DayOfWeek.SUNDAY),
                p.map(Preferences::getWeeklyReviewTime).orElse(LocalTime.of(20, 0)));
    }

    /** The first moment after {@code now} with the given local day and time. */
    static Instant next(Instant now, ZoneId zone, DayOfWeek day, LocalTime time) {
        ZonedDateTime candidate = now.atZone(zone).with(TemporalAdjusters.nextOrSame(day)).with(time);
        return (candidate.toInstant().isAfter(now) ? candidate : candidate.plusWeeks(1)).toInstant();
    }
}
