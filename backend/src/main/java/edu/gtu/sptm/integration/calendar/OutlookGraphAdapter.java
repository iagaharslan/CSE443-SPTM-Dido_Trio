package edu.gtu.sptm.integration.calendar;

import com.fasterxml.jackson.databind.JsonNode;
import edu.gtu.sptm.config.SptmProperties;
import edu.gtu.sptm.domain.enums.CalendarProvider;
import edu.gtu.sptm.integration.calendar.CalendarProviderException.Kind;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Outlook through Microsoft Graph v1.0 (NFR-19): delta query over the calendar view. A delta link covers a
 * fixed window, so the cursor also stores when the window was opened, and a new one is opened every
 * {@link #WINDOW_REFRESH}.
 */
@Component
public class OutlookGraphAdapter implements CalendarProviderAdapter {

    private static final List<String> SCOPES = List.of("offline_access", "https://graph.microsoft.com/Calendars.ReadWrite");
    private static final Duration HISTORY = Duration.ofDays(30);
    private static final Duration FUTURE = Duration.ofDays(365);
    private static final Duration WINDOW_REFRESH = Duration.ofDays(30);
    private static final Map<String, String> PREFER = Map.of("Prefer",
            "outlook.timezone=\"UTC\", outlook.body-content-type=\"text\", odata.maxpagesize=100");
    private static final String DEADLINE_PREFIX = "sptm-deadline-";

    private final SptmProperties.OAuthClient config;
    private final CalendarHttp http;
    private final Clock clock;

    public OutlookGraphAdapter(SptmProperties properties, Clock clock) {
        this.config = properties.calendar().outlook();
        this.http = new CalendarHttp(clock);
        this.clock = clock;
    }

    @Override
    public CalendarProvider provider() {
        return CalendarProvider.OUTLOOK;
    }

    @Override
    public boolean isConfigured() {
        return config.isConfigured();
    }

    @Override
    public AuthorizationInfo authorizationInfo() {
        return new AuthorizationInfo(config.authUrl(), config.clientId(), SCOPES);
    }

    @Override
    public OAuthTokens exchangeCode(String code, String codeVerifier, String redirectUri) {
        return http.token(config.tokenUrl(), Map.of(
                "grant_type", "authorization_code", "code", code, "code_verifier", codeVerifier,
                "redirect_uri", redirectUri, "client_id", config.clientId(), "client_secret", config.clientSecret(),
                "scope", String.join(" ", SCOPES)));
    }

    @Override
    public OAuthTokens refresh(String refreshToken) {
        return http.token(config.tokenUrl(), Map.of("grant_type", "refresh_token", "refresh_token", refreshToken,
                "client_id", config.clientId(), "client_secret", config.clientSecret(),
                "scope", String.join(" ", SCOPES)));
    }

    @Override
    public String accountEmail(String accessToken) {
        return http.call(HttpMethod.GET, URI.create(config.apiUrl() + "/me/calendar"), accessToken, Map.of(), null)
                .at("/owner/address").asText("primary");
    }

    @Override
    public ChangeSet fetchChanges(String accessToken, String cursor, ZoneId zone) {
        Instant now = clock.instant();
        if (cursor != null) {
            int bar = cursor.indexOf('|');
            Instant opened = Instant.parse(cursor.substring(0, bar));
            String link = cursor.substring(bar + 1);
            if (opened.plus(WINDOW_REFRESH).isAfter(now) && link.startsWith(config.apiUrl())) {
                try {
                    return follow(accessToken, link, opened, null, null, zone);
                } catch (CalendarProviderException e) {
                    if (e.kind() != Kind.NOT_FOUND) {   // 410 Gone: the delta link expired
                        throw e;
                    }
                }
            }
        }
        Instant from = now.minus(HISTORY).truncatedTo(ChronoUnit.SECONDS);
        Instant to = now.plus(FUTURE).truncatedTo(ChronoUnit.SECONDS);
        return follow(accessToken, config.apiUrl() + "/me/calendarView/delta?startDateTime=" + from
                + "&endDateTime=" + to, now, from, to, zone);
    }

    private ChangeSet follow(String accessToken, String link, Instant opened, Instant from, Instant to, ZoneId zone) {
        List<JsonNode> items = new ArrayList<>();
        String next = link;
        String delta = null;
        while (next != null) {
            JsonNode page = http.call(HttpMethod.GET, URI.create(next), accessToken, PREFER, null);
            page.path("value").forEach(items::add);
            next = page.path("@odata.nextLink").asText(null);
            delta = page.path("@odata.deltaLink").asText(delta);
        }
        Map<String, JsonNode> masters = new HashMap<>();
        items.stream().filter(OutlookGraphAdapter::isMaster).forEach(m -> masters.put(m.path("id").asText(), m));
        List<ExternalEvent> events = new ArrayList<>();
        for (JsonNode item : items) {
            if (!isMaster(item)) {   // a recurring meeting is represented by its occurrences
                events.add(fromGraph(accessToken, item, masters, zone));
            }
        }
        return new ChangeSet(events, delta == null ? null : opened + "|" + delta, from, to);
    }

    /** {@code transactionId} makes Graph ignore a repeated create request. */
    @Override
    public PushedEvent createEvent(String accessToken, String key, ExternalEvent event, ZoneId zone) {
        Map<String, Object> body = toGraph(event, zone);
        body.put("body", text(event.description()));
        body.put("transactionId", event.sptmDeadline() ? DEADLINE_PREFIX + key : key);
        return pushed(http.call(HttpMethod.POST, URI.create(config.apiUrl() + "/me/events"), accessToken, Map.of(), body));
    }

    @Override
    public PushedEvent updateEvent(String accessToken, String externalId, String etag, ExternalEvent event,
                                   ZoneId zone) {
        Map<String, Object> body = toGraph(event, zone);
        // Writing the body replaces formatting and online meeting details, so it is sent only when it changed.
        JsonNode current = http.call(HttpMethod.GET, eventUri(externalId), accessToken, PREFER, null);
        if (!Objects.equals(description(current), event.description())) {
            body.put("body", text(event.description()));
        }
        return pushed(http.call(HttpMethod.PATCH, eventUri(externalId), accessToken,
                etag == null ? Map.of() : Map.of("If-Match", etag), body));
    }

    @Override
    public void deleteEvent(String accessToken, String externalId) {
        try {
            http.call(HttpMethod.DELETE, eventUri(externalId), accessToken, Map.of(), null);
        } catch (CalendarProviderException e) {
            if (e.kind() != Kind.NOT_FOUND) {
                throw e;
            }
        }
    }

    private URI eventUri(String id) {
        return UriComponentsBuilder.fromUriString(config.apiUrl()).path("/me/events").pathSegment("{id}")
                .encode().buildAndExpand(id).toUri();
    }

    private static PushedEvent pushed(JsonNode event) {
        return new PushedEvent(event.path("id").asText(), etag(event));
    }

    private static String etag(JsonNode event) {
        return event.path("@odata.etag").asText(null);
    }

    private static boolean isMaster(JsonNode item) {
        return "seriesMaster".equals(item.path("type").asText());
    }

    private ExternalEvent fromGraph(String accessToken, JsonNode item, Map<String, JsonNode> masters, ZoneId zone) {
        String id = item.path("id").asText();
        if (item.has("@removed") || item.path("isCancelled").asBoolean()) {
            return ExternalEvent.removed(id, etag(item));
        }
        JsonNode details = item;
        if (!item.has("subject")) {   // occurrences carry only their times; the rest is in the series master
            JsonNode master = masters.get(item.path("seriesMasterId").asText());
            details = master != null ? master
                    : http.call(HttpMethod.GET, eventUri(id), accessToken, PREFER, null);
        }
        String transactionId = details.path("transactionId").asText("");
        boolean allDay = details.path("isAllDay").asBoolean();
        return new ExternalEvent(id, etag(item), details.path("subject").asText(null), description(details),
                blankToNull(details.at("/location/displayName").asText(null)),
                time(item.path("start"), allDay, zone), time(item.path("end"), allDay, zone), allDay, false,
                transactionId.replace("-", "").toLowerCase(), transactionId.startsWith(DEADLINE_PREFIX));
    }

    private static String description(JsonNode event) {
        return blankToNull(event.at("/body/content").asText(null));
    }

    /** With the UTC preference Graph sends "2026-12-24T11:30:00.0000000" without an offset. */
    private static Instant time(JsonNode t, boolean allDay, ZoneId zone) {
        LocalDateTime utc = LocalDateTime.parse(t.path("dateTime").asText());
        return allDay ? utc.toLocalDate().atStartOfDay(zone).toInstant() : utc.toInstant(ZoneOffset.UTC);
    }

    private static Map<String, Object> toGraph(ExternalEvent e, ZoneId zone) {
        Map<String, Object> body = new HashMap<>();
        body.put("subject", e.title());
        body.put("location", Map.of("displayName", e.location() == null ? "" : e.location()));
        body.put("isAllDay", e.allDay());
        body.put("start", graphTime(e.startAt(), e.allDay(), zone));
        body.put("end", graphTime(e.endAt(), e.allDay(), zone));
        return body;
    }

    /** All-day events must start and end at midnight of the given time zone. */
    private static Map<String, String> graphTime(Instant t, boolean allDay, ZoneId zone) {
        LocalDateTime value = allDay ? t.atZone(zone).toLocalDate().atStartOfDay()
                : LocalDateTime.ofInstant(t, ZoneOffset.UTC);
        return Map.of("dateTime", value.toString(), "timeZone", "UTC");
    }

    private static Map<String, String> text(String content) {
        return Map.of("contentType", "text", "content", content == null ? "" : content);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
