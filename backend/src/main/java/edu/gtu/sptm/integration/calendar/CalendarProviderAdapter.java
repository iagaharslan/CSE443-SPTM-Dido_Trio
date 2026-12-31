package edu.gtu.sptm.integration.calendar;

import edu.gtu.sptm.domain.enums.CalendarProvider;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

/**
 * Access to one external calendar service (NFR-12, NFR-19). A new provider is added by implementing
 * this interface as a Spring bean; nothing else changes.
 * <p>
 * Adapters only translate: they know neither Appointments nor the database. All failures are reported as
 * {@link CalendarProviderException}.
 */
public interface CalendarProviderAdapter {

    CalendarProvider provider();

    /** False while the team's OAuth client id and secret for this provider are not set. */
    boolean isConfigured();

    /** What a client needs to open the provider's consent page (authorization code flow with PKCE). */
    AuthorizationInfo authorizationInfo();

    OAuthTokens exchangeCode(String code, String codeVerifier, String redirectUri);

    OAuthTokens refresh(String refreshToken);

    /** Address of the connected calendar, to tell several accounts apart. */
    String accountEmail(String accessToken);

    /**
     * Events changed since {@code cursor}; with a null or expired cursor all events of the sync window.
     *
     * @param zone the User's time zone; all-day events start at midnight there
     */
    ChangeSet fetchChanges(String accessToken, String cursor, ZoneId zone);

    /** @param key idempotency key: repeating the call with the same key never creates a second event (NFR-7) */
    PushedEvent createEvent(String accessToken, String key, ExternalEvent event, ZoneId zone);

    /**
     * @param etag the version this change is based on; null overwrites any version
     * @throws CalendarProviderException with {@code CONFLICT} if the event has another version now,
     *                                   with {@code NOT_FOUND} if it no longer exists
     */
    PushedEvent updateEvent(String accessToken, String externalId, String etag, ExternalEvent event, ZoneId zone);

    /** Deleting an event that is already gone is not an error. */
    void deleteEvent(String accessToken, String externalId);

    /** Scopes are the minimum for reading and writing events (NFR-28). */
    record AuthorizationInfo(String authorizationEndpoint, String clientId, List<String> scopes) {
    }

    /** @param refreshToken null when the provider keeps the old one valid */
    record OAuthTokens(String accessToken, String refreshToken, Instant expiresAt) {
    }

    record PushedEvent(String externalId, String etag) {
    }

    /**
     * @param nextCursor  to pass to the next call
     * @param windowStart set for a full listing only: Appointments that start in the window and are not
     *                    listed no longer exist at the provider
     * @param windowEnd   end of the window; null means open
     */
    record ChangeSet(List<ExternalEvent> events, String nextCursor, Instant windowStart, Instant windowEnd) {

        public boolean full() {
            return windowStart != null;
        }
    }

    /**
     * An event in provider-independent form.
     *
     * @param removed      the event was deleted; all other fields except the id may be null
     * @param createKey    key given to {@link #createEvent}, without dashes, if the provider reports it; finds an
     *                     event whose creation succeeded although the answer was lost (NFR-7)
     * @param sptmDeadline the event was exported by SPTM for a Task due date (FR-38)
     */
    record ExternalEvent(String externalId, String etag, String title, String description, String location,
                         Instant startAt, Instant endAt, boolean allDay, boolean removed, String createKey,
                         boolean sptmDeadline) {

        public static ExternalEvent removed(String externalId, String etag) {
            return new ExternalEvent(externalId, etag, null, null, null, null, null, false, true, null, false);
        }
    }
}
