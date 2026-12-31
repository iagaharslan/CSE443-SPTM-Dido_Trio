package edu.gtu.sptm;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.springframework.test.context.DynamicPropertyRegistry;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;

/**
 * A small HTTP server that behaves like the Google Calendar API and Microsoft Graph as far as the adapters use
 * them: OAuth tokens, incremental listing, etags with If-Match, and idempotent creation. Every OAuth code opens
 * a calendar of its own, so tests do not disturb each other.
 */
public final class CalendarStub {

    /** One calendar; {@code changes} counts all writes and serves as etag and cursor. */
    public static final class Calendar {
        public final Map<String, ObjectNode> events = new LinkedHashMap<>();
        private final Map<String, Integer> changedAt = new LinkedHashMap<>();
        private int changes;
        /** HTTP status that every API call answers; 0 = work normally. */
        public volatile int failWith;
        /** The next create is carried out, but its answer is lost. */
        public volatile boolean loseNextCreateAnswer;
        public volatile boolean expireCursors;
        public volatile boolean refuseRefresh;
        public volatile int refreshes;

        /** A change by somebody else, e.g. the advisor in Google Calendar. */
        public synchronized void put(String id, String json) {
            try {
                ObjectNode event = events.computeIfAbsent(id, k -> JSON.createObjectNode().put("id", k));
                event.setAll((ObjectNode) JSON.readTree(json));
                touch(id);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }

        public synchronized void touch(String id) {
            changedAt.put(id, ++changes);
            events.get(id).put("etag", "\"" + changes + "\"").put("@odata.etag", "W/\"" + changes + "\"");
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Map<String, Calendar> CALENDARS = new ConcurrentHashMap<>();
    private static final HttpServer SERVER = start();

    private CalendarStub() {
    }

    static void register(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + SERVER.getAddress().getPort();
        for (String provider : new String[]{"google", "outlook"}) {
            String prefix = "sptm.calendar." + provider + ".";
            registry.add(prefix + "client-id", () -> "client");
            registry.add(prefix + "client-secret", () -> "client-secret");
            registry.add(prefix + "token-url", () -> url + "/token");
            registry.add(prefix + "api-url", () -> url + "/" + provider);
        }
    }

    public static Calendar open(String code) {
        return CALENDARS.computeIfAbsent(code, k -> new Calendar());
    }

    private static HttpServer start() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/token", x -> answer(x, CalendarStub::token));
            server.createContext("/google", x -> answer(x, CalendarStub::google));
            server.createContext("/outlook", x -> answer(x, CalendarStub::outlook));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private record Answer(int status, JsonNode body) {
    }

    private interface Handler {
        Answer handle(HttpExchange x) throws IOException;
    }

    private static void answer(HttpExchange x, Handler handler) throws IOException {
        Answer answer;
        try {
            answer = handler.handle(x);
        } catch (RuntimeException e) {
            e.printStackTrace();
            answer = new Answer(500, null);
        }
        byte[] body = answer.body() == null ? new byte[0] : JSON.writeValueAsBytes(answer.body());
        x.getResponseHeaders().add("Content-Type", "application/json");
        x.sendResponseHeaders(answer.status(), body.length == 0 ? -1 : body.length);
        x.getResponseBody().write(body);
        x.close();
    }

    private static Map<String, String> params(String encoded) {
        return encoded == null ? Map.of() : Arrays.stream(encoded.split("&")).map(p -> p.split("=", 2))
                .collect(Collectors.toMap(p -> p[0], p -> URLDecoder.decode(p[1], StandardCharsets.UTF_8)));
    }

    /** Access token = "code:n", refresh token = code. */
    private static Answer token(HttpExchange x) throws IOException {
        Map<String, String> form = params(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
        boolean refresh = "refresh_token".equals(form.get("grant_type"));
        String code = form.get(refresh ? "refresh_token" : "code");
        Calendar calendar = CALENDARS.get(code);
        if (calendar == null || (refresh && calendar.refuseRefresh) || !"client-secret".equals(form.get("client_secret"))) {
            return new Answer(400, JSON.createObjectNode().put("error", "invalid_grant"));
        }
        calendar.refreshes += refresh ? 1 : 0;
        return new Answer(200, JSON.createObjectNode().put("access_token", code + ":" + calendar.refreshes)
                .put("refresh_token", code).put("expires_in", 3600));
    }

    private static Calendar calendarOf(HttpExchange x) {
        String token = x.getRequestHeaders().getFirst("Authorization").substring("Bearer ".length());
        return CALENDARS.get(token.substring(0, token.lastIndexOf(':')));
    }

    private static String codeOf(HttpExchange x) {
        String token = x.getRequestHeaders().getFirst("Authorization").substring("Bearer ".length());
        return token.substring(0, token.lastIndexOf(':'));
    }

    // ---- Google -----------------------------------------------------------------

    private static Answer google(HttpExchange x) throws IOException {
        Calendar c = calendarOf(x);
        String id = x.getRequestURI().getPath().substring("/google/calendars/primary/events".length()).replace("/", "");
        synchronized (c) {
            if (c.failWith != 0) {
                return new Answer(c.failWith, null);
            }
            switch (x.getRequestMethod()) {
                case "GET" -> {
                    Map<String, String> q = params(x.getRequestURI().getRawQuery());
                    boolean incremental = q.containsKey("syncToken");
                    if (incremental && c.expireCursors) {
                        c.expireCursors = false;
                        return new Answer(410, null);
                    }
                    if (incremental == q.containsKey("timeMin") && !q.get("maxResults").equals("1")) {
                        return new Answer(400, null);   // Google refuses both together
                    }
                    int since = incremental ? Integer.parseInt(q.get("syncToken")) : 0;
                    // Pages of two events, to exercise paging
                    int offset = Integer.parseInt(q.getOrDefault("pageToken", "0"));
                    ObjectNode page = JSON.createObjectNode().put("summary", codeOf(x) + "@gmail.com");
                    ArrayNode items = page.putArray("items");
                    var changed = c.events.values().stream()
                            .filter(e -> c.changedAt.get(e.get("id").asText()) > since)
                            .filter(e -> incremental || !"cancelled".equals(e.path("status").asText())).toList();
                    changed.stream().skip(offset).limit(2).forEach(items::add);
                    if (offset + 2 < changed.size()) {
                        page.put("nextPageToken", String.valueOf(offset + 2));
                    } else {
                        page.put("nextSyncToken", String.valueOf(c.changes));
                    }
                    return new Answer(200, page);
                }
                case "POST" -> {
                    ObjectNode event = (ObjectNode) JSON.readTree(x.getRequestBody());
                    String newId = event.get("id").asText();
                    if (c.events.containsKey(newId)) {
                        return new Answer(409, null);
                    }
                    c.events.put(newId, event);
                    c.touch(newId);
                    if (c.loseNextCreateAnswer) {
                        c.loseNextCreateAnswer = false;
                        return new Answer(503, null);
                    }
                    return new Answer(200, event);
                }
                case "PATCH" -> {
                    ObjectNode event = c.events.get(id);
                    if (event == null) {
                        return new Answer(404, null);
                    }
                    String expected = x.getRequestHeaders().getFirst("If-Match");
                    if (expected != null && !expected.equals(event.get("etag").asText())) {
                        return new Answer(412, null);
                    }
                    merge(event, JSON.readTree(x.getRequestBody()));
                    c.touch(id);
                    return new Answer(200, event);
                }
                default -> {
                    ObjectNode event = c.events.get(id);
                    if (event == null || "cancelled".equals(event.path("status").asText())) {
                        return new Answer(410, null);
                    }
                    event.put("status", "cancelled");
                    c.touch(id);
                    return new Answer(204, null);
                }
            }
        }
    }

    private static void merge(ObjectNode event, JsonNode patch) {
        patch.properties().forEach(e -> {
            if (e.getValue().isNull()) {
                event.remove(e.getKey());
            } else if (e.getValue().isObject() && event.path(e.getKey()).isObject()) {
                merge((ObjectNode) event.get(e.getKey()), e.getValue());
            } else {
                event.set(e.getKey(), e.getValue());
            }
        });
    }

    // ---- Microsoft Graph ----------------------------------------------------------

    private static Answer outlook(HttpExchange x) throws IOException {
        Calendar c = calendarOf(x);
        String path = x.getRequestURI().getPath().substring("/outlook/me/".length());
        String base = "http://localhost:" + SERVER.getAddress().getPort() + "/outlook/me/calendarView/delta";
        synchronized (c) {
            if (c.failWith != 0) {
                return new Answer(c.failWith, null);
            }
            if (path.equals("calendar")) {
                ObjectNode calendar = JSON.createObjectNode();
                calendar.putObject("owner").put("address", codeOf(x) + "@outlook.com");
                return new Answer(200, calendar);
            }
            if (path.startsWith("calendarView/delta")) {
                Map<String, String> q = params(x.getRequestURI().getRawQuery());
                int since = Integer.parseInt(q.getOrDefault("token", "0"));
                ObjectNode page = JSON.createObjectNode();
                ArrayNode items = page.putArray("value");
                c.events.values().stream().filter(e -> c.changedAt.get(e.get("id").asText()) > since)
                        .filter(e -> since > 0 || !e.has("@removed")).forEach(items::add);
                page.put("@odata.deltaLink", base + "?token=" + c.changes);
                return new Answer(200, page);
            }
            String id = path.substring("events".length()).replace("/", "");
            ObjectNode event = c.events.get(id);
            switch (x.getRequestMethod()) {
                case "POST" -> {
                    ObjectNode created = (ObjectNode) JSON.readTree(x.getRequestBody());
                    for (ObjectNode e : c.events.values()) {
                        if (e.path("transactionId").equals(created.get("transactionId"))) {
                            return new Answer(201, e);
                        }
                    }
                    String newId = "outlook-" + (c.events.size() + 1);
                    created.put("id", newId);
                    c.events.put(newId, created);
                    c.touch(newId);
                    return new Answer(201, created);
                }
                case "GET" -> {
                    return event == null ? new Answer(404, null) : new Answer(200, event);
                }
                case "PATCH" -> {
                    String expected = x.getRequestHeaders().getFirst("If-Match");
                    if (expected != null && !expected.equals(event.get("@odata.etag").asText())) {
                        return new Answer(412, null);
                    }
                    merge(event, JSON.readTree(x.getRequestBody()));
                    c.touch(id);
                    return new Answer(200, event);
                }
                default -> {
                    event.putObject("@removed").put("reason", "deleted");
                    c.touch(id);
                    return new Answer(204, null);
                }
            }
        }
    }
}
