package edu.gtu.sptm.application.gtd;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.gtd.GtdDtos.ReviewAgenda;
import edu.gtu.sptm.application.gtd.GtdDtos.ReviewPatch;
import edu.gtu.sptm.application.gtd.GtdDtos.WeeklyReviewResponse;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.mission.SubMissionService;
import edu.gtu.sptm.application.progress.ReportService;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.WeeklyReview;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserRepository;
import edu.gtu.sptm.persistence.WeeklyReviewRepository;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static edu.gtu.sptm.persistence.TaskSpecifications.archived;
import static edu.gtu.sptm.persistence.TaskSpecifications.dueBefore;
import static edu.gtu.sptm.persistence.TaskSpecifications.dueFrom;
import static edu.gtu.sptm.persistence.TaskSpecifications.ownedBy;
import static edu.gtu.sptm.persistence.TaskSpecifications.statusIn;

/** Control object of UC-12 Perform Weekly Review (RAD Table 6: WeeklyReviewControl; FR-34, FR-35). */
@Service
@Transactional
public class WeeklyReviewService {

    private static final Duration UPCOMING = Duration.ofDays(7);
    private static final Set<TaskStatus> OPEN = Set.of(TaskStatus.NOT_STARTED, TaskStatus.IN_PROGRESS);

    private final WeeklyReviewRepository reviews;
    private final UserRepository users;
    private final TaskRepository tasks;
    private final TaskService taskService;
    private final InboxService inbox;
    private final MissionService missions;
    private final SubMissionService subMissions;
    private final ReportService reports;
    private final Clock clock;

    public WeeklyReviewService(WeeklyReviewRepository reviews, UserRepository users, TaskRepository tasks,
                               TaskService taskService, InboxService inbox, MissionService missions,
                               SubMissionService subMissions, ReportService reports, Clock clock) {
        this.reviews = reviews;
        this.users = users;
        this.tasks = tasks;
        this.taskService = taskService;
        this.inbox = inbox;
        this.missions = missions;
        this.subMissions = subMissions;
        this.reports = reports;
        this.clock = clock;
    }

    /** Continues the unfinished review, or starts a new one. */
    public Upserted<WeeklyReviewResponse> startOrResume(UUID userId) {
        WeeklyReview open = reviews.findByUserIdAndCompletedAtIsNull(userId).orElse(null);
        if (open != null) {
            return new Upserted<>(toResponse(open), false);
        }
        WeeklyReview review = new WeeklyReview(users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists")));
        review.setStartedAt(clock.instant());
        return new Upserted<>(toResponse(reviews.saveAndFlush(review)), true);
    }

    @Transactional(readOnly = true)
    public List<WeeklyReviewResponse> history(UUID userId) {
        return reviews.findByUserIdOrderByStartedAtDesc(userId).stream()
                .map(WeeklyReviewService::toResponse).toList();
    }

    /** FR-34: everything the steps of the open review show. */
    @Transactional(readOnly = true)
    public ReviewAgenda agenda(UUID userId) {
        WeeklyReview review = reviews.findByUserIdAndCompletedAtIsNull(userId)
                .orElseThrow(() -> ApiException.notFound("Open Weekly Review"));
        Instant now = clock.instant();
        return new ReviewAgenda(toResponse(review), missions.find(userId).orElse(null), subMissions.tree(userId),
                inbox.listUnprocessed(userId),
                find(ownedBy(userId).and(archived(false)).and(statusIn(OPEN)).and(dueBefore(now))),
                find(ownedBy(userId).and(archived(false)).and(statusIn(OPEN))
                        .and(dueFrom(now)).and(dueBefore(now.plus(UPCOMING)))),
                find(ownedBy(userId).and(archived(false)).and(statusIn(Set.of(TaskStatus.DEFERRED)))),
                reports.lastSevenDays(userId));
    }

    public WeeklyReviewResponse saveStep(UUID userId, UUID id, ReviewPatch patch) {
        WeeklyReview review = require(userId, id);
        review.saveStep(patch.step() == null ? review.getCurrentStep() : patch.step());
        if (patch.notes() != null) {
            review.setNotes(patch.notes());
        }
        reviews.flush();
        return toResponse(review);
    }

    /** FR-35. Notes that were saved earlier are kept when none are sent. */
    public WeeklyReviewResponse complete(UUID userId, UUID id, String notes) {
        WeeklyReview review = require(userId, id);
        review.complete(notes);
        reviews.flush();
        return toResponse(review);
    }

    private List<TaskResponse> find(Specification<Task> spec) {
        return tasks.findAll(spec, Sort.by("dueAt", "createdAt")).stream().map(taskService::toResponse).toList();
    }

    private WeeklyReview require(UUID userId, UUID id) {
        return reviews.findByIdAndUserId(id, userId).orElseThrow(() -> ApiException.notFound("Weekly Review"));
    }

    public static WeeklyReviewResponse toResponse(WeeklyReview r) {
        return new WeeklyReviewResponse(r.getId(), r.getStartedAt(), r.getCompletedAt(), r.getCurrentStep(),
                r.getNotes(), r.getVersion());
    }
}
