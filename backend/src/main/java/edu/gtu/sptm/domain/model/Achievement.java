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
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/** A logged completion of exactly one Task or one Sub-mission (FR-45). */
@Entity
@Table(name = "achievements")
@Getter
@Setter
@NoArgsConstructor
public class Achievement extends AbstractEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false, updatable = false)
    private User user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "task_id")
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sub_mission_id")
    private SubMission subMission;

    /** Copied from the Task/Sub-mission so the log survives later deletion. */
    @Column(nullable = false)
    @Convert(converter = EncryptedString.class)
    private String title;

    @Column(name = "achieved_at", nullable = false)
    private Instant achievedAt;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String note;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "sync_seq", insertable = false, updatable = false)
    private Long syncSeq;

    public static Achievement forTask(Task task) {
        Achievement a = new Achievement();
        a.user = task.getUser();
        a.task = task;
        a.title = task.getTitle();
        a.achievedAt = task.getCompletedAt() != null ? task.getCompletedAt() : Instant.now();
        return a;
    }

    public static Achievement forSubMission(SubMission subMission) {
        Achievement a = new Achievement();
        a.user = subMission.getUser();
        a.subMission = subMission;
        a.title = subMission.getTitle();
        a.achievedAt = Instant.now();
        return a;
    }
}
