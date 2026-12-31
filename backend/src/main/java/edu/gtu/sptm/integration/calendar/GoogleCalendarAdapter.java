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
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Google Calendar API v3 (NFR-19): the primary calendar, incremental listing with sync tokens, and
 * If-Match on updates. The only scope is {@code calendar.events} (NFR-28).
 */
@Component
public class GoogleCalendarAdapter implements CalendarProviderAdapter {

    private static final String SCOPE = "https://www.googleapis.com/auth/calendar.events";
    private static final Duration HISTORY = Duration.ofDays(30);
    private static final String DEADLINE_MARK = "sptmDeadline";

    private final SptmProperties.OAuthClient config;
    private final CalendarHttp http;
    private final Clock clock;

    public GoogleCalendarAdapter(SptmProperties properties, Clock clock) {
        this.config = properties.calendar().google();
        this.http = new CalendarHttp(clock);
        this.clock = clock;
    }

    @Override
    public CalendarProvider provider() {
        return CalendarProvider.GOOGLE;
    }

    @Override
    public boolean isConfigured() {
        return config.isConfigured();
    }

    @Override
    public AuthorizationInfo authorizationInfo() {
        return new AuthorizationInfo(config.authUrl(), config.clientId(), List.of(SCOPE));
    }

    @Override
    public OAuthTokens exchangeCode(String code, String codeVerifier, String redirectUri) {
        return http.token(config.tokenUrl(), Map.of(
                "grant_type", "authorization_code", "code", code, "code_verifier", codeVerifier,
                "redirect_uri", redirectUri, "client_id", config.clientId(), "client_secret", config.clientSecret()));
    }

    @Override
    public OAuthTokens refresh(String refreshToken) {
        return http.token(config.tokenUrl(), Map.of("grant_type", "refresh_token", "refresh_token", refreshToken,
                "client_id", config.clientId(), "client_secret", config.clientSecret()));
    }

    /** The title of a primary calendar is its owner's address; reading it needs no additional scope. */
    @Override
    public String accountEmail(String accessToken) {
        URI uri = events().queryParam("maxResults", 1).build().toUri();
        return http.call(HttpMethod.GET, uri, accessToken, Map.of(), null).path("summary").asText("primary");
    }

    @Override
    public ChangeSet fetchChanges(String accessToken, String cursor, ZoneId zone) {
        if (cursor != null) {
            try {
                return list(accessToken, cursor, null, zone);
            } catch (CalendarProviderException e) {
                if (e.kind() != Kind.NOT_FOUND) {   // 410 Gone: the sync token expired
                    throw e;
                }
            }
        }
        return list(accessToken, null, clock.instant().minus(HISTORY), zone);
    }

    private ChangeSet list(String accessToken, String syncToken, Instant windowStart, ZoneId zone) {
        List<ExternalEvent> found = new ArrayList<>();
        String pageToken = null;
        while (true) {
            // singleEvents: a recurring meeting arrives as its occurrences
            UriComponentsBuilder uri = events().queryParam("singleEvents", true).queryParam("maxResults", 250);
            Map<String, Object> vars = new HashMap<>();
            if (syncToken != null) {
                uri.queryParam("syncToken", "{syncToken}");
                vars.put("syncToken", syncToken);
            } else {
                uri.queryParam("timeMin", "{timeMin}");
                vars.put("timeMin", windowStart.toString());
            }
            if (pageToken != null) {
                uri.queryParam("pageToken", "{pageToken}");
                vars.put("pageToken", pageToken);
            }
            JsonNode page = http.call(HttpMethod.GET, uri.encode().buildAndExpand(vars).toUri(), accessToken,
                    Map.of(), null);
            page.path("items").forEach(item -> found.add(fromGoogle(item, zone)));
            pageToken = page.path("nextPageToken").asText(null);
            if (pageToken == null) {
                return new ChangeSet(found, page.path("nextSyncToken").asText(null), windowStart, null);
            }
        }
    }

    /** Google accepts a client-chosen event id, so a repeated call finds the first event instead of adding one. */
    @Override
    public PushedEvent createEvent(String accessToken, String key, ExternalEvent event, ZoneId zone) {
        String id = key.replace("-", "").toLowerCase();
        Map<String, Object> body = toGoogle(event, zone);
        body.put("id", id);
        try {
            return pushed(http.call(HttpMethod.POST, events().build().toUri(), accessToken, Map.of(), body));
        } catch (CalendarProviderException e) {
            if (e.kind() != Kind.CONFLICT) {
                throw e;
            }
            return updateEvent(accessToken, id, null, event, zone);
        }
    }

    @Override
    public PushedEvent updateEvent(String accessToken, String externalId, String etag, ExternalEvent event,
                                   ZoneId zone) {
        // PATCH leaves guests, conference links and everything else that SPTM does not know untouched.
        return pushed(http.call(HttpMethod.PATCH, eventUri(externalId), accessToken,
                etag == null ? Map.of() : Map.of("If-Match", etag), toGoogle(event, zone)));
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

    private UriComponentsBuilder events() {
        return UriComponentsBuilder.fromUriString(config.apiUrl()).path("/calendars/primary/events");
    }

    private URI eventUri(String id) {
        return events().pathSegment("{id}").encode().buildAndExpand(id).toUri();
    }

    private static PushedEvent pushed(JsonNode event) {
        return new PushedEvent(event.path("id").asText(), event.path("etag").asText(null));
    }

    private static ExternalEvent fromGoogle(JsonNode e, ZoneId zone) {
        String id = e.path("id").asText();
        String etag = e.path("etag").asText(null);
        if ("cancelled".equals(e.path("status").asText())) {
            return ExternalEvent.removed(id, etag);
        }
        boolean allDay = e.path("start").hasNonNull("date");
        return new ExternalEvent(id, etag, e.path("summary").asText(null), e.path("description").asText(null),
                e.path("location").asText(null), time(e.path("start"), zone), time(e.path("end"), zone), allDay,
                false, id, e.at("/extendedProperties/private").has(DEADLINE_MARK));
    }

    private static Instant time(JsonNode t, ZoneId zone) {
        return t.hasNonNull("date")
                ? LocalDate.parse(t.get("date").asText()).atStartOfDay(zone).toInstant()
                : OffsetDateTime.parse(t.path("dateTime").asText()).toInstant();
    }

    private static Map<String, Object> toGoogle(ExternalEvent e, ZoneId zone) {
        Map<String, Object> body = new HashMap<>();   // null values clear the field
        body.put("summary", e.title());
        body.put("description", e.description());
        body.put("location", e.location());
        body.put("start", googleTime(e.startAt(), e.allDay(), zone));
        body.put("end", googleTime(e.endAt(), e.allDay(), zone));
        body.put("status", "confirmed");
        if (e.sptmDeadline()) {
            body.put("extendedProperties", Map.of("private", Map.of(DEADLINE_MARK, "true")));
        }
        return body;
    }

    /** The other form is cleared, otherwise switching between timed and all-day would send both. */
    private static Map<String, Object> googleTime(Instant t, boolean allDay, ZoneId zone) {
        Map<String, Object> time = new HashMap<>();
        time.put("date", allDay ? t.atZone(zone).toLocalDate().toString() : null);
        time.put("dateTime", allDay ? null : t.toString());
        return time;
    }
}
