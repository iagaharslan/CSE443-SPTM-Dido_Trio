package edu.gtu.sptm.application.progress;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.progress.ProgressDtos.TaskTimeResponse;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryRequest;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.event.TaskCompletedEvent;
import edu.gtu.sptm.domain.event.TaskRetiredEvent;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.TimeEntry;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.TimeEntryRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Time spent on Tasks, by timer or entered by hand (FR-44). A User has at most one running timer. */
@Service
@Transactional
public class TimeTrackingService {

    private final TimeEntryRepository entries;
    private final TaskRepository tasks;
    private final Clock clock;

    public TimeTrackingService(TimeEntryRepository entries, TaskRepository tasks, Clock clock) {
        this.entries = entries;
        this.tasks = tasks;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Optional<TimeEntryResponse> running(UUID userId) {
        return entries.findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(userId).map(TimeTrackingService::toResponse);
    }

    @Transactional(readOnly = true)
    public TaskTimeResponse timeOf(UUID userId, UUID taskId) {
        requireTask(userId, taskId);
        List<TimeEntry> list = entries.findByTaskIdAndUserIdAndDeletedAtIsNullOrderByStartedAtDesc(taskId, userId);
        long total = list.stream().mapToLong(e -> e.isRunning()
                ? Math.max(0, Duration.between(e.getStartedAt(), clock.instant()).toSeconds())
                : e.getDurationSeconds()).sum();
        return new TaskTimeResponse(total, list.stream().map(TimeTrackingService::toResponse).toList());
    }

    /**
     * Starts the timer. A timer that runs on another Task is stopped and saved first; starting it
     * twice on the same Task returns the running entry.
     */
    public Upserted<TimeEntryResponse> startTimer(UUID userId, UUID taskId) {
        Task task = requireTask(userId, taskId);
        if (task.isArchived()) {
            throw ApiException.businessRule("The Task is archived");
        }
        TimeEntry current = entries.findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(userId).orElse(null);
        if (current != null) {
            if (current.getTask().equals(task)) {
                return new Upserted<>(toResponse(current), false);
            }
            current.stop(clock.instant());
            entries.flush();   // frees the "one running timer" index before the insert
        }
        return new Upserted<>(toResponse(entries.saveAndFlush(TimeEntry.start(task, clock.instant()))), true);
    }

    public TimeEntryResponse stopTimer(UUID userId, UUID taskId) {
        requireTask(userId, taskId);
        TimeEntry running = entries.findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(userId)
                .filter(e -> e.getTask().getId().equals(taskId))
                .orElseThrow(() -> ApiException.conflict("No timer is running on this Task"));
        running.stop(clock.instant());
        entries.flush();
        return toResponse(running);
    }

    public Upserted<TimeEntryResponse> logManual(UUID userId, UUID taskId, TimeEntryRequest r) {
        Task task = requireTask(userId, taskId);
        if (r.id() != null) {
            TimeEntry existing = entries.findByIdAndUserId(r.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This time entry was removed on another device");
                }
                return new Upserted<>(toResponse(existing), false);
            }
            if (entries.existsById(r.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        Instant now = clock.instant();
        Duration duration = Duration.ofMinutes(r.minutes());
        Instant start = r.startedAt() == null ? now.minus(duration) : r.startedAt();
        if (start.isAfter(now)) {
            throw ApiException.validation(Map.of("startedAt", "must not be in the future"));
        }
        TimeEntry entry = TimeEntry.manual(task, start, duration);
        if (r.id() != null) {
            entry.setId(r.id());
        }
        return new Upserted<>(toResponse(entries.saveAndFlush(entry)), true);
    }

    public void delete(UUID userId, UUID entryId) {
        entries.findByIdAndUserIdAndDeletedAtIsNull(entryId, userId)
                .orElseThrow(() -> ApiException.notFound("Time entry"))
                .markDeleted();
    }

    /** Nobody works on a completed, archived or removed Task any more. */
    @EventListener
    public void onCompleted(TaskCompletedEvent event) {
        stopRunningOn(event.task());
    }

    @EventListener
    public void onRetired(TaskRetiredEvent event) {
        stopRunningOn(event.task());
    }

    private void stopRunningOn(Task task) {
        entries.findByUserIdAndEndedAtIsNullAndDeletedAtIsNull(task.getUser().getId())
                .filter(e -> e.getTask().equals(task))
                .ifPresent(e -> e.stop(clock.instant()));
    }

    private Task requireTask(UUID userId, UUID taskId) {
        return tasks.findByIdAndUserIdAndDeletedAtIsNull(taskId, userId)
                .orElseThrow(() -> ApiException.notFound("Task"));
    }

    public static TimeEntryResponse toResponse(TimeEntry e) {
        return new TimeEntryResponse(e.getId(), e.getTask().getId(), e.getStartedAt(), e.getEndedAt(),
                e.getDurationSeconds(), e.isManual(), e.isRunning(), e.getVersion());
    }
}
