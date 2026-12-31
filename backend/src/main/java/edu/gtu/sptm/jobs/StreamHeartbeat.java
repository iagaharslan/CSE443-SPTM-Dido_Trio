package edu.gtu.sptm.jobs;

import edu.gtu.sptm.integration.notification.DeviceEventHub;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Not part of {@link ScheduledJobs}: every server keeps its own streams alive, also when its jobs are off. */
@Component
class StreamHeartbeat {

    private final DeviceEventHub devices;

    StreamHeartbeat(DeviceEventHub devices) {
        this.devices = devices;
    }

    @Scheduled(fixedDelayString = "25s")
    void heartbeat() {
        devices.heartbeat();
    }
}
