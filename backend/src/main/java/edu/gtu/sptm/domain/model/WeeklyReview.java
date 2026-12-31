package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.ReviewStep;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * A guided GTD Weekly Review (FR-34, FR-35). The current step is stored so the
 * User can leave and continue later (UC-12 quality requirement).
 */
@Entity
@Table(name = "weekly_reviews")
@Getter
@Setter
@NoArgsConstructor
public class WeeklyReview extends OwnedEntity {

    @Column(name = "started_at", nullable = false)
    private Instant startedAt = Instant.now();

    @Setter(AccessLevel.NONE)
    @Column(name = "completed_at")
    private Instant completedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "current_step", nullable = false, length = 16)
    private ReviewStep currentStep = ReviewStep.MISSION;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String notes;

    @Column(name = "sync_seq", insertable = false, updatable = false)
    private Long syncSeq;

    public WeeklyReview(User user) {
        setUser(user);
    }

    public boolean isCompleted() {
        return completedAt != null;
    }

    /** UC-12: the User can leave and continue at the saved step later. */
    public void saveStep(ReviewStep step) {
        if (isCompleted()) {
            throw new IllegalStateException("Weekly Review is already completed");
        }
        if (step == ReviewStep.DONE) {
            throw new IllegalArgumentException("Complete the Weekly Review instead of moving to DONE");
        }
        this.currentStep = step;
    }

    public void complete(String finalNotes) {
        if (isCompleted()) {
            throw new IllegalStateException("Weekly Review is already completed");
        }
        if (finalNotes != null) {
            this.notes = finalNotes;
        }
        this.currentStep = ReviewStep.DONE;
        this.completedAt = Instant.now();
    }
}
