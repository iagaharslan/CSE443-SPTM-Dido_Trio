package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.CalendarProvider;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** The User's connection to one external calendar provider (FR-36). */
@Entity
@Table(name = "calendar_accounts")
@Getter
@Setter
@NoArgsConstructor
public class CalendarAccount extends OwnedEntity {

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private CalendarProvider provider;

    @Column(name = "account_email", length = 254)
    private String accountEmail;

    /** OAuth tokens, stored AES-256 encrypted (NFR-26). Never sent to clients. */
    @Column(name = "access_token_enc", columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String accessTokenEnc;

    @Column(name = "refresh_token_enc", columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String refreshTokenEnc;

    @Column(name = "token_expires_at")
    private Instant tokenExpiresAt;

    /** Provider's incremental-sync token ("changed since last synchronization", UC-13 step 2). */
    @Column(name = "sync_cursor", columnDefinition = "text")
    private String syncCursor;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "sync_enabled", nullable = false)
    private boolean syncEnabled = true;

    /** Code of the last failed synchronization, shown in the settings; null after a success. */
    @Column(name = "last_error", length = 32)
    private String lastError;

    @Column(name = "deadline_export_enabled", nullable = false)
    private boolean deadlineExportEnabled;
}
