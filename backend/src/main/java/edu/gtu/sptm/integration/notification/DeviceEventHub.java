package edu.gtu.sptm.integration.notification;

import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Open event streams (SSE) of signed-in devices. Carries two kinds of events:
 * {@code notification} (FR-48) and {@code change}, a hint to call {@code GET /sync} (NFR-10).
 * <p>
 * Streams live in this server's memory. A device that misses an event loses nothing: notifications stay in
 * {@code GET /notifications} and changes in {@code GET /sync}.
 */
@Component
public class DeviceEventHub {

    /** Clients reconnect afterwards with a fresh access token. */
    private static final Duration STREAM_LIFETIME = Duration.ofMinutes(15);
    private static final int MAX_STREAMS_PER_USER = 10;

    private final Map<UUID, List<SseEmitter>> streams = new ConcurrentHashMap<>();
    /** Sending may block on a slow device, so it never runs on a request or job thread. */
    private final ExecutorService sender = Executors.newVirtualThreadPerTaskExecutor();

    private volatile boolean closing;

    public SseEmitter open(UUID userId) {
        SseEmitter emitter = new SseEmitter(STREAM_LIFETIME.toMillis());
        streams.compute(userId, (id, open) -> {
            List<SseEmitter> list = open == null ? new CopyOnWriteArrayList<>() : open;
            if (list.size() >= MAX_STREAMS_PER_USER) {
                list.removeFirst().complete();
            }
            list.add(emitter);
            return list;
        });
        emitter.onCompletion(() -> remove(userId, emitter));
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> remove(userId, emitter));
        send(userId, emitter, SseEmitter.event().name("connected").data("{}", MediaType.APPLICATION_JSON));
        if (closing) {
            emitter.complete();
        }
        return emitter;
    }

    public void publish(UUID userId, String event, Object data) {
        for (SseEmitter emitter : streams.getOrDefault(userId, List.of())) {
            sender.execute(() -> send(userId, emitter,
                    SseEmitter.event().name(event).data(data, MediaType.APPLICATION_JSON)));
        }
    }

    /** Keeps proxies from closing idle streams and finds devices that are gone. */
    public void heartbeat() {
        streams.forEach((userId, list) -> list.forEach(emitter ->
                sender.execute(() -> send(userId, emitter, SseEmitter.event().comment("keep-alive")))));
    }

    /** Open streams count as running requests and would hold up the graceful shutdown until its timeout. */
    @EventListener(ContextClosedEvent.class)
    void closeAll() {
        closing = true;
        streams.values().forEach(list -> list.forEach(SseEmitter::complete));
    }

    int openStreams(UUID userId) {
        return streams.getOrDefault(userId, List.of()).size();
    }

    private void send(UUID userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            emitter.send(event);
        } catch (IOException | IllegalStateException e) {
            remove(userId, emitter);   // the device disconnected
        }
    }

    private void remove(UUID userId, SseEmitter emitter) {
        streams.computeIfPresent(userId, (id, list) -> {
            list.remove(emitter);
            return list.isEmpty() ? null : list;
        });
    }
}
