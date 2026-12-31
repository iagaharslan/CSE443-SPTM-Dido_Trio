package edu.gtu.sptm.integration.notification;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeviceEventHubTest {

    private final DeviceEventHub hub = new DeviceEventHub();
    private final UUID user = UUID.randomUUID();

    @Test
    void oneUserCannotOpenEndlessStreams() {
        for (int i = 0; i < 15; i++) {
            hub.open(user);
        }
        assertThat(hub.openStreams(user)).isEqualTo(10);
        hub.publish(UUID.randomUUID(), "change", Map.of());   // nobody listens: no error
        hub.heartbeat();
    }

    @Test
    void shutdownEndsAllStreams() {
        SseEmitter before = hub.open(user);
        hub.closeAll();
        SseEmitter after = hub.open(user);
        for (SseEmitter emitter : new SseEmitter[]{before, after}) {
            assertThatThrownBy(() -> emitter.send("x")).isInstanceOf(IllegalStateException.class);
        }
    }
}
