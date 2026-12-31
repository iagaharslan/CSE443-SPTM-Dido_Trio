package edu.gtu.sptm.application.sync;

import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.context.ContextService;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.application.gtd.WeeklyReviewService;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.mission.SubMissionService;
import edu.gtu.sptm.application.progress.ReportService;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.application.sync.SyncDtos.EntityType;
import edu.gtu.sptm.application.sync.SyncDtos.PullResponse;
import edu.gtu.sptm.application.sync.SyncDtos.PulledChange;
import edu.gtu.sptm.application.task.TaskDtos.ReminderChange;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.domain.model.Achievement;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.Context;
import edu.gtu.sptm.domain.model.InboxItem;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.Reminder;
import edu.gtu.sptm.domain.model.SubMission;
import edu.gtu.sptm.domain.model.SyncableEntity;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.TimeEntry;
import edu.gtu.sptm.domain.model.WeeklyReview;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * Rows of all synchronized tables with sync_seq greater than a cursor, removals included (FR-51).
 * Must run in a REPEATABLE READ transaction: all queries have to see the same moment, otherwise a change
 * committed between two of them could be skipped for good.
 */
@Component
class ChangeFeedQuery {

    private final EntityManager em;
    private final TaskService tasks;

    ChangeFeedQuery(EntityManager em, TaskService tasks) {
        this.em = em;
        this.tasks = tasks;
    }

    PullResponse changedSince(UUID userId, long cursor, int limit) {
        List<PulledChange> all = new ArrayList<>();
        Reader read = new Reader(userId, cursor, limit + 1, all);
        read.syncable(MissionStatement.class, EntityType.MISSION, MissionService::toResponse);
        read.syncable(SubMission.class, EntityType.SUB_MISSION, SubMissionService::toResponse);
        read.syncable(Context.class, EntityType.CONTEXT, ContextService::toResponse);
        read.syncable(Task.class, EntityType.TASK, tasks::toResponse);
        read.syncable(Reminder.class, EntityType.REMINDER, r -> new ReminderChange(r.getId(),
                r.getTask() == null ? null : r.getTask().getId(), r.getKind(), r.getOffsetMinutes(),
                r.getRemindAt(), r.isDelivered()));
        read.syncable(InboxItem.class, EntityType.INBOX_ITEM, InboxService::toResponse);
        read.syncable(TimeEntry.class, EntityType.TIME_ENTRY, TimeTrackingService::toResponse);
        read.syncable(Appointment.class, EntityType.APPOINTMENT, AppointmentService::toResponse);
        read.rows(Achievement.class).forEach(a -> all.add(new PulledChange(EntityType.ACHIEVEMENT, a.getId(),
                a.getSyncSeq(), false, ReportService.toResponse(a))));
        read.rows(WeeklyReview.class).forEach(r -> all.add(new PulledChange(EntityType.WEEKLY_REVIEW, r.getId(),
                r.getSyncSeq(), false, WeeklyReviewService.toResponse(r))));

        all.sort(Comparator.comparingLong(PulledChange::seq));
        boolean hasMore = all.size() > limit;
        List<PulledChange> page = hasMore ? List.copyOf(all.subList(0, limit)) : all;
        return new PullResponse(page.isEmpty() ? cursor : page.getLast().seq(), hasMore, page);
    }

    private final class Reader {

        private final UUID userId;
        private final long cursor;
        private final int max;
        private final List<PulledChange> target;

        private Reader(UUID userId, long cursor, int max, List<PulledChange> target) {
            this.userId = userId;
            this.cursor = cursor;
            this.max = max;
            this.target = target;
        }

        <E extends SyncableEntity> void syncable(Class<E> entity, EntityType type, Function<E, Object> toData) {
            for (E e : rows(entity)) {
                target.add(new PulledChange(type, e.getId(), e.getSyncSeq(), e.isDeleted(),
                        e.isDeleted() ? null : toData.apply(e)));
            }
        }

        /** {@code entity} is one of the classes above, never user input. */
        <E> List<E> rows(Class<E> entity) {
            return em.createQuery("select e from " + entity.getSimpleName()
                            + " e where e.user.id = :userId and e.syncSeq > :cursor order by e.syncSeq", entity)
                    .setParameter("userId", userId)
                    .setParameter("cursor", cursor)
                    .setMaxResults(max)
                    .getResultList();
        }
    }
}
