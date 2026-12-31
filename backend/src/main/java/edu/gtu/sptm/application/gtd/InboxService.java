package edu.gtu.sptm.application.gtd;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.gtd.GtdDtos.CaptureRequest;
import edu.gtu.sptm.application.gtd.GtdDtos.InboxItemResponse;
import edu.gtu.sptm.application.gtd.GtdDtos.ProcessRequest;
import edu.gtu.sptm.application.gtd.GtdDtos.ProcessResponse;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.enums.InboxOutcome;
import edu.gtu.sptm.domain.enums.InboxSource;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.InboxItem;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.InboxItemRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Control object of UC-10 Capture and UC-11 Process Inbox (RAD Table 6: ProcessInboxControl; FR-29 .. FR-31). */
@Service
@Transactional
public class InboxService {

    private static final int MAX_TITLE = 300;

    private final InboxItemRepository inbox;
    private final UserRepository users;
    private final TaskRepository tasks;
    private final TaskService taskService;
    private final Clock clock;

    public InboxService(InboxItemRepository inbox, UserRepository users, TaskRepository tasks,
                        TaskService taskService, Clock clock) {
        this.inbox = inbox;
        this.users = users;
        this.tasks = tasks;
        this.taskService = taskService;
        this.clock = clock;
    }

    /** UC-11 step 2: unprocessed items, oldest first. */
    @Transactional(readOnly = true)
    public List<InboxItemResponse> listUnprocessed(UUID userId) {
        return inbox.findByUserIdAndProcessedFalseAndDeletedAtIsNullOrderByCapturedAtAsc(userId).stream()
                .map(InboxService::toResponse).toList();
    }

    /** FR-30. */
    @Transactional(readOnly = true)
    public long countUnprocessed(UUID userId) {
        return inbox.countByUserIdAndProcessedFalseAndDeletedAtIsNull(userId);
    }

    /** FR-29. A client-generated id that already exists for this User updates that item (NFR-7). */
    public Upserted<InboxItemResponse> capture(UUID userId, CaptureRequest r) {
        if (r.id() != null) {
            InboxItem existing = inbox.findByIdAndUserId(r.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This Inbox Item was removed on another device");
                }
                if (!existing.getContent().equals(r.content().trim())) {
                    existing.edit(r.content());
                }
                inbox.flush();
                return new Upserted<>(toResponse(existing), false);
            }
            if (inbox.existsById(r.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        User user = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
        InboxItem item = new InboxItem(user, r.content(), r.source() == null ? InboxSource.TEXT : r.source());
        if (r.id() != null) {
            item.setId(r.id());
        }
        item.setCapturedAt(r.capturedAt() == null ? clock.instant() : r.capturedAt());
        return new Upserted<>(toResponse(inbox.saveAndFlush(item)), true);
    }

    /**
     * FR-31, UC-11 steps 4-5. The Task and the processed mark are saved together, so an item is
     * never lost and never turned into two Tasks.
     */
    public ProcessResponse process(UUID userId, UUID itemId, ProcessRequest r) {
        InboxItem item = require(userId, itemId);
        if (item.isProcessed()) {
            throw ApiException.conflict("Inbox Item is already processed");
        }
        Task task = null;
        if (r.outcome() != InboxOutcome.TRASH) {
            TaskRequest form = r.task() == null ? formFrom(item.getContent()) : r.task();
            task = taskService.insert(userId, r.outcome() == InboxOutcome.SOMEDAY ? deferred(form) : form, null);
        }
        item.process(r.outcome(), task);
        inbox.flush();
        return new ProcessResponse(toResponse(item), task == null ? null : taskService.toResponse(task),
                countUnprocessed(userId));
    }

    /** Records a decision that a device took offline; it sent the created Task separately (FR-50). */
    public InboxItemResponse markProcessed(UUID userId, UUID itemId, InboxOutcome outcome, UUID resultingTaskId) {
        InboxItem item = require(userId, itemId);
        Task task = resultingTaskId == null ? null
                : tasks.findByIdAndUserId(resultingTaskId, userId)
                .orElseThrow(() -> ApiException.validation(Map.of("resultingTaskId", "does not exist")));
        item.process(outcome, task);
        inbox.flush();
        return toResponse(item);
    }

    public void delete(UUID userId, UUID itemId) {
        require(userId, itemId).markDeleted();
    }

    private InboxItem require(UUID userId, UUID id) {
        return inbox.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.notFound("Inbox Item"));
    }

    /** The first line becomes the title; a longer text is kept completely in the description. */
    private static TaskRequest formFrom(String content) {
        String firstLine = content.strip().lines().findFirst().orElseThrow().strip();
        String title = firstLine.length() > MAX_TITLE ? firstLine.substring(0, MAX_TITLE - 1) + "…" : firstLine;
        return new TaskRequest(null, title, title.equals(content.strip()) ? null : content, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    private static TaskRequest deferred(TaskRequest r) {
        return new TaskRequest(r.id(), r.title(), r.description(), r.subMissionId(), r.parentId(), r.dueAt(),
                r.location(), r.estimatedEffortMinutes(), r.quadrant(), TaskStatus.DEFERRED, r.nextAction(),
                r.contextIds(), r.checklist(), r.version());
    }

    public static InboxItemResponse toResponse(InboxItem i) {
        return new InboxItemResponse(i.getId(), i.getContent(), i.getSource(), i.getCapturedAt(), i.isProcessed(),
                i.getProcessedAt(), i.getOutcome(),
                i.getResultingTask() == null ? null : i.getResultingTask().getId(), i.getVersion());
    }
}
