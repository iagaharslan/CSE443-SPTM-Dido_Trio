package edu.gtu.sptm.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Duration;
import java.time.Instant;

/** A recorded period of time spent on a Task, by timer or entered manually (FR-44). */
@Entity
@Table(name = "time_entries")
@Getter
@Setter
@NoArgsConstructor
public class TimeEntry extends SyncableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private Task task;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "duration_seconds")
    private Long durationSeconds;

    @Column(nullable = false)
    private boolean manual;

    public static TimeEntry start(Task task, Instant now) {
        TimeEntry e = new TimeEntry();
        e.setUser(task.getUser());
        e.task = task;
        e.startedAt = now;
        return e;
    }

    public static TimeEntry manual(Task task, Instant startedAt, Duration duration) {
        if (duration.isNegative() || duration.isZero()) {
            throw new IllegalArgumentException("Time spent must be positive");
        }
        TimeEntry e = new TimeEntry();
        e.setUser(task.getUser());
        e.task = task;
        e.manual = true;
        e.startedAt = startedAt;
        e.endedAt = startedAt.plus(duration);
        e.durationSeconds = duration.toSeconds();
        return e;
    }

    public boolean isRunning() {
        return endedAt == null;
    }

    public void stop(Instant now) {
        if (isRunning()) {
            endedAt = now.isBefore(startedAt) ? startedAt : now;
            durationSeconds = Duration.between(startedAt, endedAt).toSeconds();
        }
    }
}
