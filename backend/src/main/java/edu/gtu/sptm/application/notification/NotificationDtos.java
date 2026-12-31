package edu.gtu.sptm.application.notification;

import edu.gtu.sptm.domain.enums.NotificationKind;

import java.time.Instant;
import java.util.UUID;

/** Outputs of UC-17 Send Reminder (FR-33, FR-48, FR-49). */
public final class NotificationDtos {

    private NotificationDtos() {
    }

    /**
     * @param taskId    the Task to open; absent for the Weekly Review prompt
     * @param inAppOnly true: do not raise a system notification (FR-49)
     */
    public record NotificationResponse(UUID id, NotificationKind kind, UUID taskId, String title, Instant dueAt,
                                       boolean inAppOnly, Instant createdAt, Instant readAt) {
    }

    /** @param remindAt when the Weekly Review prompt comes again */
    public record PostponeResponse(Instant remindAt) {
    }

    /** Published in the transaction that delivers a Reminder; sent to the devices after its commit. */
    public record NotificationCreated(UUID userId, NotificationResponse notification) {
    }
}
