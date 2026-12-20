package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** A calendar event synchronized with an external calendar (FR-37). */
@Entity
@Table(name = "appointments")
@Getter
@Setter
@NoArgsConstructor
public class Appointment extends SyncableEntity {

    /** Null for Appointments created only in SPTM and not yet pushed. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "calendar_account_id")
    private CalendarAccount calendarAccount;

    @Column(name = "external_id")
    private String externalId;

    @Column(name = "external_etag")
    private String externalEtag;

    @Column(nullable = false)
    @Convert(converter = EncryptedString.class)
    private String title;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String description;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String location;

    @Column(name = "start_at", nullable = false)
    private Instant startAt;

    @Column(name = "end_at", nullable = false)
    private Instant endAt;

    @Column(name = "all_day", nullable = false)
    private boolean allDay;

    /** Changed in SPTM since the last synchronization, must be pushed to the provider. */
    @Column(name = "locally_modified", nullable = false)
    private boolean locallyModified;

    /** FR-39: the remote version, kept while the User decides which one to keep. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "conflict_remote", columnDefinition = "jsonb")
    private String conflictRemote;

    public boolean hasConflict() {
        return conflictRemote != null;
    }
}
