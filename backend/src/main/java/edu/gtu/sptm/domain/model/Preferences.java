package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.TaskView;
import edu.gtu.sptm.domain.enums.Theme;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalTime;
import java.util.UUID;

/** User settings (FR-4). Exactly one per User, sharing the User's id. */
@Entity
@Table(name = "preferences")
@Getter
@Setter
@NoArgsConstructor
public class Preferences {

    @Id
    @Column(name = "user_id")
    private UUID userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 5)
    private String language = "en";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Theme theme = Theme.SYSTEM;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_view", nullable = false, length = 10)
    private TaskView defaultView = TaskView.LIST;

    @Enumerated(EnumType.STRING)
    @Column(name = "weekly_review_day", nullable = false, length = 9)
    private DayOfWeek weeklyReviewDay = DayOfWeek.SUNDAY;

    @Column(name = "weekly_review_time", nullable = false)
    private LocalTime weeklyReviewTime = LocalTime.of(20, 0);

    @Column(name = "notifications_enabled", nullable = false)
    private boolean notificationsEnabled = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    public Preferences(User user) {
        this.user = user;
    }
}
