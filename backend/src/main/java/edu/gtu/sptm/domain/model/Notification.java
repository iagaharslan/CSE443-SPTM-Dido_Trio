package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.common.crypto.EncryptedString;
import edu.gtu.sptm.domain.enums.NotificationKind;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * A delivered Reminder, kept until the User has read it (UC-17). At most one exists per Reminder,
 * so a Reminder can never be delivered twice.
 */
@Entity
@Table(name = "notifications")
@Getter
@NoArgsConstructor
public class Notification extends AbstractEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private NotificationKind kind;

    /** Null for the Weekly Review prompt. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reminder_id")
    private Reminder reminder;

    @Column(nullable = false)
    @Convert(converter = EncryptedString.class)
    private String title;

    @Column(name = "due_at")
    private Instant dueAt;

    /** True when the User switched notifications off: show it only inside the application (FR-49). */
    @Column(name = "in_app_only", nullable = false)
    private boolean inAppOnly;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "read_at")
    private Instant readAt;

    public static Notification of(Reminder reminder, boolean inAppOnly, Instant now) {
        Notification n = new Notification();
        n.user = reminder.getUser();
        n.reminder = reminder;
        n.task = reminder.getTask();
        n.kind = n.task == null ? NotificationKind.WEEKLY_REVIEW : NotificationKind.TASK_REMINDER;
        n.title = n.task == null ? "Time for your Weekly Review" : n.task.getTitle();
        n.dueAt = n.task == null ? null : n.task.getDueAt();
        n.inAppOnly = inAppOnly;
        n.createdAt = now;
        return n;
    }

    public void markRead(Instant now) {
        if (readAt == null) {
            readAt = now;
        }
    }
}
