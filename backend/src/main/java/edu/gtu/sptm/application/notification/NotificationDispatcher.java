package edu.gtu.sptm.application.notification;

import edu.gtu.sptm.application.notification.NotificationDtos.NotificationCreated;
import edu.gtu.sptm.domain.event.UserDataChangedEvent;
import edu.gtu.sptm.integration.notification.DeviceEventHub;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * Sends events to all signed-in devices with an open event stream (FR-48, NFR-10). Runs after the commit,
 * so a device that reacts at once already finds the data.
 */
@Component
public class NotificationDispatcher {

    private final DeviceEventHub devices;

    public NotificationDispatcher(DeviceEventHub devices) {
        this.devices = devices;
    }

    @TransactionalEventListener
    public void onNotification(NotificationCreated event) {
        devices.publish(event.userId(), "notification", event.notification());
    }

    @TransactionalEventListener(fallbackExecution = true)
    public void onDataChanged(UserDataChangedEvent event) {
        devices.publish(event.userId(), "change", Map.of());
    }
}
