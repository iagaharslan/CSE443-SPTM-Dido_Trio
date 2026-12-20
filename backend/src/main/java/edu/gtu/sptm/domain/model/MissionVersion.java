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
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** An earlier text of the Mission Statement; never modified after creation (FR-7). */
@Entity
@Immutable
@Table(name = "mission_versions")
@Getter
@NoArgsConstructor
public class MissionVersion extends AbstractEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mission_id", nullable = false, updatable = false)
    private MissionStatement mission;

    @Column(name = "version_no", nullable = false, updatable = false)
    private int versionNo;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String text;

    @Column(name = "saved_at", nullable = false, updatable = false)
    private Instant savedAt;

    MissionVersion(MissionStatement mission, int versionNo, String text) {
        this.mission = mission;
        this.versionNo = versionNo;
        this.text = text;
        this.savedAt = Instant.now();
    }
}
