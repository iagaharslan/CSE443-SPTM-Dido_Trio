package edu.gtu.sptm.integration.calendar;

/** Failure of a calendar provider. The message contains no event content (NFR-15). */
public class CalendarProviderException extends RuntimeException {

    public enum Kind {
        /** Network failure, rate limit or provider error: try again later. */
        UNAVAILABLE,
        /** The User must connect the account again. */
        AUTH_REVOKED,
        /** The authorization code or redirect URI was refused. */
        INVALID_GRANT,
        CONFLICT,
        NOT_FOUND,
        /** The provider refused this request; repeating it does not help. */
        REJECTED
    }

    private final Kind kind;

    public CalendarProviderException(Kind kind, String message) {
        super(message);
        this.kind = kind;
    }

    public CalendarProviderException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }
}
