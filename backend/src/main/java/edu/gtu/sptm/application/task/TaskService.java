package edu.gtu.sptm.application.task;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemInput;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemPatch;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemResponse;
import edu.gtu.sptm.application.task.TaskDtos.ContextRef;
import edu.gtu.sptm.application.task.TaskDtos.MatrixResponse;
import edu.gtu.sptm.application.task.TaskDtos.NextActionGroup;
import edu.gtu.sptm.application.task.TaskDtos.ReminderRequest;
import edu.gtu.sptm.application.task.TaskDtos.ReminderResponse;
import edu.gtu.sptm.application.task.TaskDtos.SuggestQuadrantRequest;
import edu.gtu.sptm.application.task.TaskDtos.SuggestQuadrantResponse;
import edu.gtu.sptm.application.task.TaskDtos.TaskPatch;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.ReminderKind;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.event.TaskCompletedEvent;
import edu.gtu.sptm.domain.event.TaskRetiredEvent;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.ChecklistItem;
import edu.gtu.sptm.domain.model.Context;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.Reminder;
import edu.gtu.sptm.domain.model.SubMission;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.policy.QuadrantSuggestionPolicy;
import edu.gtu.sptm.persistence.ContextRepository;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import static edu.gtu.sptm.persistence.TaskSpecifications.archived;
import static edu.gtu.sptm.persistence.TaskSpecifications.childOf;
import static edu.gtu.sptm.persistence.TaskSpecifications.dueBefore;
import static edu.gtu.sptm.persistence.TaskSpecifications.dueFrom;
import static edu.gtu.sptm.persistence.TaskSpecifications.inSubMission;
import static edu.gtu.sptm.persistence.TaskSpecifications.nextAction;
import static edu.gtu.sptm.persistence.TaskSpecifications.ownedBy;
import static edu.gtu.sptm.persistence.TaskSpecifications.quadrantIn;
import static edu.gtu.sptm.persistence.TaskSpecifications.statusIn;
import static edu.gtu.sptm.persistence.TaskSpecifications.statusNot;
import static edu.gtu.sptm.persistence.TaskSpecifications.taggedWith;
import static edu.gtu.sptm.persistence.TaskSpecifications.topLevel;
import static edu.gtu.sptm.persistence.TaskSpecifications.withoutSubMission;

/**
 * Control object of UC-5 Create Task and the task management use cases (RAD Table 6: CreateTaskControl):
 * CRUD, hierarchy and archive (FR-12 .. FR-20), filtering and sorting (FR-22, FR-23), prioritization
 * (FR-24 .. FR-27), checklist (FR-17), reminders (FR-47) and Next Actions (FR-32).
 */
@Service
@Transactional
public class TaskService {

    private static final Comparator<Task> BY_DUE_THEN_CREATED = Comparator
            .comparing(Task::getDueAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Task::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()));

    private final TaskRepository tasks;
    private final MissionStatementRepository missions;
    private final SubMissionRepository subMissions;
    private final ContextRepository contexts;
    private final Clock clock;
    private final EntityManager entityManager;
    private final ApplicationEventPublisher events;

    public TaskService(TaskRepository tasks, MissionStatementRepository missions, SubMissionRepository subMissions,
                       ContextRepository contexts, Clock clock, EntityManager entityManager,
                       ApplicationEventPublisher events) {
        this.tasks = tasks;
        this.missions = missions;
        this.subMissions = subMissions;
        this.contexts = contexts;
        this.clock = clock;
        this.entityManager = entityManager;
        this.events = events;
    }

    // ---- Queries ----------------------------------------------------------------

    /** FR-22, FR-23. */
    @Transactional(readOnly = true)
    public List<TaskResponse> list(UUID userId, TaskQuery q) {
        Specification<Task> spec = ownedBy(userId).and(archived(Boolean.TRUE.equals(q.archived())));
        if (q.parentId() != null) {
            spec = spec.and(childOf(q.parentId()));
        } else if (!Boolean.TRUE.equals(q.includeSubtasks())) {
            spec = spec.and(topLevel());
        }
        if (q.subMissionId() != null) {
            spec = spec.and(inSubMission(q.subMissionId()));
        } else if (Boolean.TRUE.equals(q.noSubMission())) {
            spec = spec.and(withoutSubMission());
        }
        if (q.contextId() != null) {
            spec = spec.and(taggedWith(q.contextId()));
        }
        if (q.status() != null && !q.status().isEmpty()) {
            spec = spec.and(statusIn(q.status()));
        }
        if (q.quadrant() != null && !q.quadrant().isEmpty()) {
            spec = spec.and(quadrantIn(q.quadrant()));
        }
        if (q.dueFrom() != null) {
            spec = spec.and(dueFrom(q.dueFrom()));
        }
        if (q.dueTo() != null) {
            spec = spec.and(dueBefore(q.dueTo()));
        }
        if (q.nextAction() != null) {
            spec = spec.and(nextAction(q.nextAction()));
        }
        return tasks.findAll(spec, sortOf(q.sort(), q.direction())).stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public TaskResponse get(UUID userId, UUID id) {
        return toResponse(require(userId, id));
    }

    /**
     * FR-24: open (not completed, not archived) Tasks and subtasks in the four Quadrants,
     * each list ordered by due date.
     */
    @Transactional(readOnly = true)
    public MatrixResponse matrix(UUID userId, UUID subMissionId, UUID contextId) {
        Specification<Task> spec = ownedBy(userId).and(archived(false)).and(statusNot(TaskStatus.COMPLETED));
        if (subMissionId != null) {
            spec = spec.and(inSubMission(subMissionId));
        }
        if (contextId != null) {
            spec = spec.and(taggedWith(contextId));
        }
        Map<Quadrant, List<TaskResponse>> grouped = new EnumMap<>(Quadrant.class);
        for (Quadrant quadrant : Quadrant.values()) {
            grouped.put(quadrant, new ArrayList<>());
        }
        tasks.findAll(spec).stream()
                .sorted(BY_DUE_THEN_CREATED)
                .forEach(t -> grouped.get(t.getQuadrant()).add(toResponse(t)));
        return new MatrixResponse(grouped);
    }

    /**
     * FR-32: Next Actions grouped by Context, groups by name; untagged Tasks come last.
     * A Task with two Contexts appears in both groups.
     */
    @Transactional(readOnly = true)
    public List<NextActionGroup> nextActions(UUID userId, UUID contextId) {
        Map<UUID, ContextRef> refs = new LinkedHashMap<>();
        Map<UUID, List<Task>> byContext = new LinkedHashMap<>();
        List<Task> untagged = new ArrayList<>();
        for (Task t : tasks.findNextActions(userId)) {
            List<Context> live = t.getContexts().stream().filter(c -> !c.isDeleted()).toList();
            if (live.isEmpty()) {
                untagged.add(t);
            }
            for (Context c : live) {
                refs.putIfAbsent(c.getId(), new ContextRef(c.getId(), c.getName()));
                byContext.computeIfAbsent(c.getId(), k -> new ArrayList<>()).add(t);
            }
        }
        List<NextActionGroup> groups = new ArrayList<>();
        refs.values().stream()
                .filter(ref -> contextId == null || ref.id().equals(contextId))
                .sorted(Comparator.comparing(ContextRef::name, String.CASE_INSENSITIVE_ORDER))
                .forEach(ref -> groups.add(new NextActionGroup(ref, responses(byContext.get(ref.id())))));
        if (contextId == null && !untagged.isEmpty()) {
            groups.add(new NextActionGroup(null, responses(untagged)));
        }
        return groups;
    }

    /** FR-25: the Quadrant the system would choose; nothing is saved. */
    @Transactional(readOnly = true)
    public SuggestQuadrantResponse suggestQuadrant(SuggestQuadrantRequest r) {
        QuadrantSuggestionPolicy.Suggestion s = r.important() != null
                ? QuadrantSuggestionPolicy.suggest(r.important(), r.dueAt(), clock.instant())
                : QuadrantSuggestionPolicy.suggest(r.dueAt(), r.estimatedEffortMinutes(),
                        r.subMissionId() != null, clock.instant());
        return new SuggestQuadrantResponse(s.quadrant(), s.quadrant().isImportant(), s.quadrant().isUrgent(),
                s.reason());
    }

    // ---- Commands ---------------------------------------------------------------

    /**
     * FR-12, FR-13: every Task is linked to the Mission Statement, optionally to one Sub-mission.
     * A client-generated id that already exists for this User updates that row (NFR-7).
     */
    public Upserted<TaskResponse> create(UUID userId, TaskRequest r) {
        if (r.id() != null) {
            Task existing = tasks.findByIdAndUserId(r.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This Task was removed on another device");
                }
                return new Upserted<>(replaceAndPublish(userId, existing, r), false);
            }
            if (tasks.existsById(r.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        return new Upserted<>(toResponse(insert(userId, r, null)), true);
    }

    /** FR-40: a new Task that keeps a link to the Appointment it follows up. */
    public TaskResponse createFollowUp(UUID userId, TaskRequest r, Appointment appointment) {
        return toResponse(insert(userId, r, appointment));
    }

    /** Creates a Task for another use case (Inbox processing) that needs the entity itself. */
    public Task insert(UUID userId, TaskRequest r, Appointment followUpOf) {
        MissionStatement mission = missions.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> ApiException.businessRule("Define your Mission Statement before adding Tasks"));
        Task task = new Task(mission.getUser(), mission, r.title().trim());
        if (r.id() != null) {
            task.setId(r.id());
        }
        task.setFollowUpOf(followUpOf);
        boolean completed = applyReplace(userId, task, r);
        task = tasks.saveAndFlush(task);
        if (completed) {
            events.publishEvent(new TaskCompletedEvent(task));
        }
        return task;
    }

    public TaskResponse replace(UUID userId, UUID id, TaskRequest r) {
        return replaceAndPublish(userId, require(userId, id), r);
    }

    private TaskResponse replaceAndPublish(UUID userId, Task task, TaskRequest r) {
        checkVersion(task, r.version());
        boolean completed = applyReplace(userId, task, r);
        if (completed) {
            events.publishEvent(new TaskCompletedEvent(task));
        }
        tasks.flush();
        return toResponse(task);
    }

    public TaskResponse patch(UUID userId, UUID id, TaskPatch p) {
        Task task = require(userId, id);
        checkVersion(task, p.version());
        if (p.title() != null) {
            task.setTitle(requireText("title", p.title()));
        }
        if (p.description() != null) {
            task.setDescription(blankToNull(p.description()));
        }
        if (p.location() != null) {
            task.setLocation(blankToNull(p.location()));
        }
        if (p.estimatedEffortMinutes() != null) {
            task.setEstimatedEffortMinutes(p.estimatedEffortMinutes());
        }
        if (p.subMissionId() != null) {
            task.setSubMission(resolveSubMission(userId, p.subMissionId()));
        }
        if (p.parentId() != null) {
            task.moveUnder(resolveParent(userId, p.parentId()));
        }
        if (p.dueAt() != null) {
            changeDueDate(task, p.dueAt());
        }
        boolean completed = p.status() != null && task.changeStatus(p.status());
        if (p.nextAction() != null) {
            task.setNextAction(p.nextAction());
        }
        if (p.contextIds() != null) {
            replaceContexts(userId, task, p.contextIds());
        }
        suggest(task);
        if (completed) {
            events.publishEvent(new TaskCompletedEvent(task));
        }
        tasks.flush();
        return toResponse(task);
    }

    /**
     * Removes the Task and its reminders; tombstones stay for sync (FR-51).
     *
     * @param cascade the User's answer to "also the subtasks?" (FR-20); false moves the direct
     *                subtasks up to this Task's parent
     */
    public void delete(UUID userId, UUID id, boolean cascade) {
        Task task = require(userId, id);
        if (!cascade) {
            releaseSubtasks(task);
        }
        tombstone(task);
    }

    /** FR-18. For {@code cascade} see {@link #delete}. */
    public TaskResponse archive(UUID userId, UUID id, boolean cascade) {
        Task task = require(userId, id);
        if (!cascade) {
            releaseSubtasks(task);
        }
        archiveTree(task);
        tasks.flush();
        return toResponse(task);
    }

    /** FR-18: restores only this Task; a subtask of an archived Task cannot come back alone. */
    public TaskResponse unarchive(UUID userId, UUID id) {
        Task task = require(userId, id);
        if (task.getParent() != null && task.getParent().isArchived()) {
            throw ApiException.businessRule("Restore the parent Task first");
        }
        task.unarchive();
        tasks.flush();
        return toResponse(task);
    }

    /** FR-26, FR-27: the User's choice wins over later suggestions. */
    public TaskResponse overrideQuadrant(UUID userId, UUID id, Quadrant quadrant) {
        Task task = require(userId, id);
        task.overrideQuadrant(quadrant);
        tasks.flush();
        return toResponse(task);
    }

    // ---- Checklist (FR-17) ------------------------------------------------------

    public ChecklistItemResponse addChecklistItem(UUID userId, UUID taskId, String text) {
        Task task = require(userId, taskId);
        ChecklistItem item = task.addChecklistItem(requireText("text", text));
        touch(task);
        tasks.flush();
        return toResponse(item);
    }

    /** @return the whole checklist, because moving an item renumbers the others */
    public List<ChecklistItemResponse> patchChecklistItem(UUID userId, UUID taskId, UUID itemId,
                                                          ChecklistItemPatch p) {
        Task task = require(userId, taskId);
        ChecklistItem item = requireItem(task, itemId);
        if (p.text() != null) {
            item.setText(requireText("text", p.text()));
        }
        if (p.done() != null) {
            item.setDone(p.done());
        }
        if (p.position() != null) {
            List<ChecklistItem> order = orderedChecklist(task);
            order.remove(item);
            order.add(Math.min(p.position(), order.size()), item);
            renumber(order);
        }
        touch(task);
        tasks.flush();
        return orderedChecklist(task).stream().map(TaskService::toResponse).toList();
    }

    public void deleteChecklistItem(UUID userId, UUID taskId, UUID itemId) {
        Task task = require(userId, taskId);
        ChecklistItem item = requireItem(task, itemId);
        task.getChecklist().remove(item);   // orphan removal deletes the row
        renumber(orderedChecklist(task));
        touch(task);
    }

    // ---- Reminders (FR-47) ------------------------------------------------------

    public ReminderResponse addReminder(UUID userId, UUID taskId, ReminderRequest r) {
        if ((r.remindAt() == null) == (r.minutesBeforeDue() == null)) {
            throw ApiException.validation(Map.of(
                    "remindAt", "give either remindAt or minutesBeforeDue",
                    "minutesBeforeDue", "give either remindAt or minutesBeforeDue"));
        }
        Task task = require(userId, taskId);
        if (r.id() != null) {
            Reminder sent = task.getReminders().stream().filter(x -> x.getId().equals(r.id())).findFirst().orElse(null);
            if (sent != null) {
                if (sent.isDeleted()) {
                    throw ApiException.conflict("This Reminder was removed on another device");
                }
                return toResponse(sent);
            }
        }
        Reminder reminder;
        if (r.remindAt() != null) {
            if (!r.remindAt().isAfter(clock.instant())) {
                throw ApiException.validation(Map.of("remindAt", "must be in the future"));
            }
            reminder = Reminder.absolute(task, r.remindAt());
        } else {
            reminder = Reminder.relative(task, r.minutesBeforeDue());   // no due date → 422
        }
        if (r.id() != null) {
            reminder.setId(r.id());
        }
        task.addReminder(reminder);
        touch(task);
        tasks.flush();
        return toResponse(reminder);
    }

    public void deleteReminder(UUID userId, UUID taskId, UUID reminderId) {
        Task task = require(userId, taskId);
        Reminder reminder = task.getReminders().stream()
                .filter(x -> x.getId().equals(reminderId) && !x.isDeleted())
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Reminder"));
        reminder.markDeleted();
        touch(task);
    }

    // ---- Helpers ----------------------------------------------------------------

    /**
     * Checklist items and reminders are separate rows: changing only them would leave the Task's
     * version and sync_seq as they were, and other devices would not notice (FR-51).
     */
    private void touch(Task task) {
        entityManager.lock(task, LockModeType.PESSIMISTIC_FORCE_INCREMENT);
    }

    /**
     * PUT semantics: omitted optional fields are cleared; status, quadrant, nextAction and checklist are kept.
     *
     * @return true if the Task has just been completed
     */
    private boolean applyReplace(UUID userId, Task task, TaskRequest r) {
        task.setTitle(requireText("title", r.title()));
        task.setDescription(blankToNull(r.description()));
        task.setLocation(blankToNull(r.location()));
        task.setEstimatedEffortMinutes(r.estimatedEffortMinutes());
        task.setSubMission(r.subMissionId() == null ? null : resolveSubMission(userId, r.subMissionId()));
        task.moveUnder(r.parentId() == null ? null : resolveParent(userId, r.parentId()));   // cycle → 422
        changeDueDate(task, r.dueAt());
        boolean completed = r.status() != null && task.changeStatus(r.status());
        if (r.nextAction() != null) {
            task.setNextAction(r.nextAction());
        }
        replaceContexts(userId, task, r.contextIds() == null ? List.of() : r.contextIds());
        if (r.quadrant() != null) {
            task.overrideQuadrant(r.quadrant());
        } else {
            suggest(task);
        }
        if (r.checklist() != null) {
            replaceChecklist(task, r.checklist());
        }
        return completed;
    }

    private void replaceChecklist(Task task, List<ChecklistItemInput> wanted) {
        List<ChecklistItem> before = orderedChecklist(task);
        Map<UUID, ChecklistItem> byId = new LinkedHashMap<>();
        before.forEach(i -> byId.put(i.getId(), i));
        boolean changed = before.size() != wanted.size();
        List<ChecklistItem> after = new ArrayList<>();
        for (ChecklistItemInput input : wanted) {
            ChecklistItem item = input.id() == null ? null : byId.remove(input.id());
            if (item == null) {
                item = task.addChecklistItem(input.text().trim());
                if (input.id() != null) {
                    item.setId(input.id());
                }
                changed = true;
            }
            changed |= !item.getText().equals(input.text().trim()) || item.isDone() != input.done()
                    || item.getPosition() != after.size();
            item.setText(input.text().trim());
            item.setDone(input.done());
            after.add(item);
        }
        task.getChecklist().retainAll(after);   // orphan removal deletes the rows
        renumber(after);
        if (changed && !task.isNew()) {
            touch(task);
        }
    }

    /** FR-25: re-evaluated whenever due date or effort may have changed; ignored after an override. */
    private void suggest(Task task) {
        task.applySuggestedQuadrant(QuadrantSuggestionPolicy.suggest(task.getDueAt(),
                task.getEstimatedEffortMinutes(), task.getSubMission() != null, clock.instant()).quadrant());
    }

    /** Relative reminders follow the due date; without a due date they are removed (FR-47). */
    private void changeDueDate(Task task, Instant dueAt) {
        if (Objects.equals(task.getDueAt(), dueAt)) {
            return;
        }
        task.setDueAt(dueAt);
        for (Reminder reminder : task.getReminders()) {
            if (reminder.isDeleted() || reminder.getKind() != ReminderKind.RELATIVE) {
                continue;
            }
            if (dueAt == null) {
                reminder.markDeleted();
            } else {
                reminder.recompute();
            }
        }
    }

    private void replaceContexts(UUID userId, Task task, List<UUID> ids) {
        Set<UUID> wanted = new LinkedHashSet<>(ids);
        List<Context> found = wanted.isEmpty() ? List.of()
                : contexts.findByIdInAndUserIdAndDeletedAtIsNull(wanted, userId);
        if (found.size() != wanted.size()) {
            throw ApiException.validation(Map.of("contextIds", "contains an unknown Context"));
        }
        task.getContexts().retainAll(new HashSet<>(found));
        task.getContexts().addAll(found);
    }

    private SubMission resolveSubMission(UUID userId, UUID id) {
        return subMissions.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.validation(Map.of("subMissionId", "does not exist")));
    }

    private Task resolveParent(UUID userId, UUID id) {
        return tasks.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.validation(Map.of("parentId", "does not exist")));
    }

    private static void checkVersion(Task task, Long expected) {
        if (expected != null && expected != task.getVersion()) {
            throw ApiException.conflict("The Task was changed on another device; reload and try again");
        }
    }

    /** FR-20: the User keeps the subtasks, so they move one level up instead of losing their parent. */
    private static void releaseSubtasks(Task task) {
        task.getSubtasks().stream().filter(s -> !s.isDeleted()).forEach(s -> s.moveUnder(task.getParent()));
        task.getSubtasks().clear();
    }

    private void tombstone(Task task) {
        for (Task sub : task.getSubtasks()) {
            if (!sub.isDeleted()) {
                tombstone(sub);
            }
        }
        task.getReminders().forEach(Reminder::markDeleted);
        task.markDeleted();
        events.publishEvent(new TaskRetiredEvent(task));
    }

    private void archiveTree(Task task) {
        for (Task sub : task.getSubtasks()) {
            if (!sub.isDeleted()) {
                archiveTree(sub);
            }
        }
        task.archive();
        events.publishEvent(new TaskRetiredEvent(task));
    }

    private Task require(UUID userId, UUID id) {
        return tasks.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.notFound("Task"));
    }

    private static ChecklistItem requireItem(Task task, UUID itemId) {
        return task.getChecklist().stream()
                .filter(i -> i.getId().equals(itemId))
                .findFirst()
                .orElseThrow(() -> ApiException.notFound("Checklist item"));
    }

    private static List<ChecklistItem> orderedChecklist(Task task) {
        List<ChecklistItem> items = new ArrayList<>(task.getChecklist());
        items.sort(Comparator.comparingInt(ChecklistItem::getPosition));
        return items;
    }

    private static void renumber(List<ChecklistItem> items) {
        for (int i = 0; i < items.size(); i++) {
            items.get(i).setPosition(i);
        }
    }

    private static Sort sortOf(String sort, String direction) {
        String property = switch (sort == null ? "dueAt" : sort) {
            case "dueAt" -> "dueAt";
            case "quadrant" -> "quadrant";
            case "createdAt" -> "createdAt";
            default -> throw ApiException.validation(Map.of("sort", "must be one of dueAt, quadrant, createdAt"));
        };
        Sort.Direction dir = switch (direction == null ? "asc" : direction.toLowerCase()) {
            case "asc" -> Sort.Direction.ASC;
            case "desc" -> Sort.Direction.DESC;
            default -> throw ApiException.validation(Map.of("direction", "must be asc or desc"));
        };
        // Stable order inside equal keys; PostgreSQL puts missing due dates last when ascending.
        return Sort.by(dir, property).and(Sort.by("createdAt", "id"));
    }

    private static String requireText(String field, String value) {
        if (value == null || value.isBlank()) {
            throw ApiException.validation(Map.of(field, "must not be blank"));
        }
        return value.trim();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private List<TaskResponse> responses(List<Task> list) {
        return list.stream().sorted(BY_DUE_THEN_CREATED).map(this::toResponse).toList();
    }

    public TaskResponse toResponse(Task t) {
        List<ContextRef> ctx = t.getContexts().stream()
                .filter(c -> !c.isDeleted())
                .map(c -> new ContextRef(c.getId(), c.getName()))
                .sorted(Comparator.comparing(ContextRef::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<ChecklistItemResponse> checklist = orderedChecklist(t).stream().map(TaskService::toResponse).toList();
        List<ReminderResponse> reminders = t.getReminders().stream()
                .filter(r -> !r.isDeleted())
                .sorted(Comparator.comparing(Reminder::getRemindAt))
                .map(TaskService::toResponse)
                .toList();
        List<Task> subtasks = t.activeSubtasks();
        int done = (int) subtasks.stream().filter(s -> s.getStatus() == TaskStatus.COMPLETED).count();
        Integer percent = subtasks.isEmpty() ? null : done * 100 / subtasks.size();
        Quadrant quadrant = t.getQuadrant();
        return new TaskResponse(t.getId(),
                t.getSubMission() == null ? null : t.getSubMission().getId(),
                t.getParent() == null ? null : t.getParent().getId(),
                t.getFollowUpOf() == null ? null : t.getFollowUpOf().getId(),
                t.getTitle(), t.getDescription(), t.getDueAt(), t.getLocation(), t.getEstimatedEffortMinutes(),
                quadrant, quadrant.isImportant(), quadrant.isUrgent(), t.isQuadrantOverridden(),
                t.getStatus(), t.isNextAction(), t.isArchived(), t.getArchivedAt(), t.getCompletedAt(),
                ctx, checklist, reminders, subtasks.size(), done, percent, t.getVersion(), t.getCreatedAt(), t.getUpdatedAt());
    }

    private static ChecklistItemResponse toResponse(ChecklistItem i) {
        return new ChecklistItemResponse(i.getId(), i.getText(), i.isDone(), i.getPosition());
    }

    private static ReminderResponse toResponse(Reminder r) {
        return new ReminderResponse(r.getId(), r.getKind(), r.getOffsetMinutes(), r.getRemindAt(), r.isDelivered());
    }
}
