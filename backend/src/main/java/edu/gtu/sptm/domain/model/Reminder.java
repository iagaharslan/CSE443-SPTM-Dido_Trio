package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.ReminderKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Duration;
import java.time.Instant;

/** A notification time for a Task or the Weekly Review (FR-47, FR-33). */
@Entity
@Table(name = "reminders")
@Getter
@Setter
@NoArgsConstructor
public class Reminder extends SyncableEntity {

    /** Null only for WEEKLY_REVIEW reminders. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ReminderKind kind;

    /** For RELATIVE reminders: how many minutes before the due date. */
    @Column(name = "offset_minutes")
    private Integer offsetMinutes;

    @Column(name = "remind_at", nullable = false)
    private Instant remindAt;

    @Column(nullable = false)
    private boolean delivered;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    public static Reminder absolute(Task task, Instant at) {
        Reminder r = new Reminder();
        r.setUser(task.getUser());
        r.task = task;
        r.kind = ReminderKind.ABSOLUTE;
        r.remindAt = at;
        return r;
    }

    public static Reminder relative(Task task, int minutesBeforeDue) {
        if (task.getDueAt() == null) {
            throw new IllegalArgumentException("A relative Reminder needs a Task with a due date");
        }
        Reminder r = new Reminder();
        r.setUser(task.getUser());
        r.task = task;
        r.kind = ReminderKind.RELATIVE;
        r.offsetMinutes = minutesBeforeDue;
        r.remindAt = task.getDueAt().minus(Duration.ofMinutes(minutesBeforeDue));
        return r;
    }

    /** Called when the Task's due date changes so relative reminders follow it. */
    public void recompute() {
        if (kind == ReminderKind.RELATIVE && task != null && task.getDueAt() != null) {
            remindAt = task.getDueAt().minus(Duration.ofMinutes(offsetMinutes));
            delivered = false;
            deliveredAt = null;
        }
    }

    /** The next prompt to start a Weekly Review (FR-33). */
    public static Reminder weeklyReview(User user, Instant at) {
        Reminder r = new Reminder();
        r.setUser(user);
        r.kind = ReminderKind.WEEKLY_REVIEW;
        r.remindAt = at;
        return r;
    }

    public void markDelivered(Instant now) {
        delivered = true;
        deliveredAt = now;
    }
}
