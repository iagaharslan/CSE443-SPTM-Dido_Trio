package edu.gtu.sptm.application.notification;

import edu.gtu.sptm.application.notification.NotificationDtos.NotificationResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.model.Notification;
import edu.gtu.sptm.persistence.NotificationRepository;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** The in-app notification list (FR-49); a device that was offline finds missed Reminders here. */
@Service
@Transactional
public class NotificationService {

    private static final Limit LIST_LIMIT = Limit.of(100);

    private final NotificationRepository notifications;
    private final Clock clock;

    public NotificationService(NotificationRepository notifications, Clock clock) {
        this.notifications = notifications;
        this.clock = clock;
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<NotificationResponse> list(UUID userId, boolean unreadOnly) {
        List<Notification> found = unreadOnly
                ? notifications.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId)
                : notifications.findByUserIdOrderByCreatedAtDesc(userId, LIST_LIMIT);
        return found.stream().map(NotificationService::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public long countUnread(UUID userId) {
        return notifications.countByUserIdAndReadAtIsNull(userId);
    }

    public NotificationResponse markRead(UUID userId, UUID id) {
        Notification n = notifications.findByIdAndUserId(id, userId)
                .orElseThrow(() -> ApiException.notFound("Notification"));
        n.markRead(clock.instant());
        return toResponse(n);
    }

    public void markAllRead(UUID userId) {
        Instant now = clock.instant();
        notifications.findByUserIdAndReadAtIsNullOrderByCreatedAtDesc(userId).forEach(n -> n.markRead(now));
    }

    static NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(n.getId(), n.getKind(), n.getTask() == null ? null : n.getTask().getId(),
                n.getTitle(), n.getDueAt(), n.isInAppOnly(), n.getCreatedAt(), n.getReadAt());
    }
}
