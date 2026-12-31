package edu.gtu.sptm.application.sync;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentRequest;
import edu.gtu.sptm.application.context.ContextDtos.ContextRequest;
import edu.gtu.sptm.application.context.ContextService;
import edu.gtu.sptm.application.gtd.GtdDtos.CaptureRequest;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.application.mission.MissionDtos.MissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionRequest;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.mission.SubMissionService;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryRequest;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.application.sync.SyncDtos.EntityType;
import edu.gtu.sptm.application.task.TaskDtos.ReminderRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.enums.InboxOutcome;
import edu.gtu.sptm.domain.enums.ReminderKind;
import edu.gtu.sptm.domain.model.Reminder;
import edu.gtu.sptm.domain.model.SyncableEntity;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.persistence.AppointmentRepository;
import edu.gtu.sptm.persistence.ContextRepository;
import edu.gtu.sptm.persistence.InboxItemRepository;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.ReminderRepository;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.TimeEntryRepository;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;

/** The entity types that a device may change (FR-50). Each handler maps the sync form to a service call. */
@Configuration
class SyncHandlers {

    private final ObjectMapper json;
    private final Validator validator;

    SyncHandlers(ObjectMapper json, Validator validator) {
        this.json = json;
        this.validator = validator;
    }

    @FunctionalInterface
    private interface Saver {
        void save(UUID userId, UUID id, ObjectNode data);
    }

    @FunctionalInterface
    private interface Remover {
        void remove(UUID userId, UUID id, ObjectNode options);
    }

    /**
     * A User has one Mission Statement, whatever id a device gave it while offline. It cannot be removed.
     */
    @Bean
    SyncHandler missionSync(MissionStatementRepository missions, MissionService service) {
        return handler(EntityType.MISSION, (userId, id) -> missions.findByUserIdAndDeletedAtIsNull(userId),
                (m, data) -> data.put("text", m.getText()).put("valuesAnswer", m.getValuesAnswer())
                        .put("rolesAnswer", m.getRolesAnswer()).put("visionAnswer", m.getVisionAnswer()),
                (userId, id, data) -> service.save(userId, read(data, MissionRequest.class)),
                (userId, id, options) -> {
                    throw ApiException.businessRule("The Mission Statement cannot be removed");
                });
    }

    @Bean
    SyncHandler subMissionSync(SubMissionRepository subMissions, SubMissionService service) {
        return handler(EntityType.SUB_MISSION, (userId, id) -> subMissions.findByIdAndUserId(id, userId),
                (s, data) -> data.put("title", s.getTitle()).put("description", s.getDescription())
                        .put("parentId", text(s.getParent() == null ? null : s.getParent().getId()))
                        .put("status", s.getStatus().name()).put("position", s.getPosition()),
                (userId, id, data) -> service.create(userId, read(withId(data, id), SubMissionRequest.class)),
                (userId, id, options) -> service.delete(userId, id));
    }

    @Bean
    SyncHandler contextSync(ContextRepository contexts, ContextService service) {
        return handler(EntityType.CONTEXT, (userId, id) -> contexts.findByIdAndUserId(id, userId),
                (c, data) -> data.put("name", c.getName()),
                (userId, id, data) -> service.create(userId, read(withId(data, id), ContextRequest.class)),
                (userId, id, options) -> service.delete(userId, id));
    }

    /**
     * Besides the fields of {@link TaskRequest} a device may send {@code archived}. For DELETE and for
     * archiving, {@code cascade} (default true) answers whether the subtasks are included (FR-20).
     */
    @Bean
    SyncHandler taskSync(TaskRepository tasks, TaskService service) {
        return handler(EntityType.TASK, (userId, id) -> tasks.findByIdAndUserId(id, userId), this::describe,
                (userId, id, data) -> {
                    boolean archived = data.path("archived").asBoolean(false);
                    boolean cascade = cascade(data);
                    data.remove(List.of("archived", "cascade"));
                    boolean wasArchived = !service.create(userId, read(withId(data, id), TaskRequest.class)).created()
                            && service.get(userId, id).archived();
                    if (archived && !wasArchived) {
                        service.archive(userId, id, cascade);
                    } else if (!archived && wasArchived) {
                        service.unarchive(userId, id);
                    }
                },
                (userId, id, options) -> service.delete(userId, id, cascade(options)));
    }

    /** Reminders are created and removed, never edited. */
    @Bean
    SyncHandler reminderSync(ReminderRepository reminders, TaskService service) {
        return handler(EntityType.REMINDER, (userId, id) -> reminders.findByIdAndUserId(id, userId),
                (r, data) -> {
                    data.put("taskId", text(r.getTask() == null ? null : r.getTask().getId()));
                    if (r.getKind() == ReminderKind.RELATIVE) {
                        data.put("minutesBeforeDue", r.getOffsetMinutes());
                    } else {
                        data.put("remindAt", r.getRemindAt().toString());
                    }
                },
                (userId, id, data) -> {
                    if (reminders.findByIdAndUserId(id, userId).isPresent()) {
                        throw ApiException.businessRule("A Reminder cannot be edited; remove it and add a new one");
                    }
                    UUID taskId = uuid(data, "taskId", true);
                    data.remove("taskId");
                    service.addReminder(userId, taskId, read(withId(data, id), ReminderRequest.class));
                },
                (userId, id, options) -> {
                    Reminder r = reminders.findByIdAndUserId(id, userId).orElseThrow();
                    if (r.getTask() == null) {
                        throw ApiException.businessRule("The Weekly Review prompt is set in Preferences");
                    }
                    service.deleteReminder(userId, r.getTask().getId(), id);
                });
    }

    /**
     * A device that processes an item offline first sends the Task it created and then this item with
     * {@code outcome} and {@code resultingTaskId} (FR-31, FR-50).
     */
    @Bean
    SyncHandler inboxSync(InboxItemRepository inbox, InboxService service) {
        return handler(EntityType.INBOX_ITEM, (userId, id) -> inbox.findByIdAndUserId(id, userId),
                (i, data) -> data.put("content", i.getContent()).put("source", i.getSource().name())
                        .put("capturedAt", i.getCapturedAt().toString())
                        .put("outcome", i.getOutcome() == null ? null : i.getOutcome().name())
                        .put("resultingTaskId", text(i.getResultingTask() == null ? null : i.getResultingTask().getId())),
                (userId, id, data) -> {
                    InboxOutcome outcome = outcome(data);
                    UUID taskId = uuid(data, "resultingTaskId", false);
                    data.remove(List.of("outcome", "resultingTaskId"));
                    boolean processed = service.capture(userId, read(withId(data, id), CaptureRequest.class))
                            .body().processed();
                    if (outcome != null && !processed) {
                        service.markProcessed(userId, id, outcome, taskId);
                    }
                },
                (userId, id, options) -> service.delete(userId, id));
    }

    /** Finished time entries; a timer that ran offline is sent when it was stopped (FR-44). */
    @Bean
    SyncHandler timeEntrySync(TimeEntryRepository entries, TimeTrackingService service) {
        return handler(EntityType.TIME_ENTRY, (userId, id) -> entries.findByIdAndUserId(id, userId),
                (e, data) -> data.put("taskId", e.getTask().getId().toString())
                        .put("startedAt", e.getStartedAt().toString())
                        .put("minutes", e.getDurationSeconds() == null ? null : (int) (e.getDurationSeconds() / 60)),
                (userId, id, data) -> {
                    if (entries.findByIdAndUserId(id, userId).isPresent()) {
                        throw ApiException.businessRule("A time entry cannot be edited; remove it and add a new one");
                    }
                    UUID taskId = uuid(data, "taskId", true);
                    data.remove("taskId");
                    service.logManual(userId, taskId, read(withId(data, id), TimeEntryRequest.class));
                },
                (userId, id, options) -> service.delete(userId, id));
    }

    @Bean
    SyncHandler appointmentSync(AppointmentRepository appointments, AppointmentService service) {
        return handler(EntityType.APPOINTMENT, (userId, id) -> appointments.findByIdAndUserId(id, userId),
                (a, data) -> data.put("title", a.getTitle()).put("description", a.getDescription())
                        .put("location", a.getLocation()).put("startAt", a.getStartAt().toString())
                        .put("endAt", a.getEndAt().toString()).put("allDay", a.isAllDay())
                        .put("calendarAccountId",
                                text(a.getCalendarAccount() == null ? null : a.getCalendarAccount().getId())),
                (userId, id, data) -> service.create(userId, read(withId(data, id), AppointmentRequest.class)),
                (userId, id, options) -> service.delete(userId, id));
    }

    // ---- Helpers ----------------------------------------------------------------

    private void describe(Task t, ObjectNode data) {
        data.put("title", t.getTitle()).put("description", t.getDescription())
                .put("subMissionId", text(t.getSubMission() == null ? null : t.getSubMission().getId()))
                .put("parentId", text(t.getParent() == null ? null : t.getParent().getId()))
                .put("dueAt", t.getDueAt() == null ? null : t.getDueAt().toString())
                .put("location", t.getLocation()).put("estimatedEffortMinutes", t.getEstimatedEffortMinutes())
                // Only a Quadrant chosen by the User: sending a suggested one back would turn it into a choice.
                .put("quadrant", t.isQuadrantOverridden() ? t.getQuadrant().name() : null)
                .put("status", t.getStatus().name()).put("nextAction", t.isNextAction())
                .put("archived", t.isArchived());
        var contextIds = data.putArray("contextIds");
        t.getContexts().stream().filter(c -> !c.isDeleted()).map(c -> c.getId().toString()).sorted()
                .forEach(contextIds::add);
        var checklist = data.putArray("checklist");
        t.getChecklist().stream().sorted(Comparator.comparingInt(i -> i.getPosition())).forEach(i ->
                checklist.addObject().put("id", i.getId().toString()).put("text", i.getText()).put("done", i.isDone()));
    }

    private <E extends SyncableEntity> SyncHandler handler(EntityType type,
                                                           BiFunction<UUID, UUID, Optional<E>> finder,
                                                           BiConsumer<E, ObjectNode> describer, Saver saver,
                                                           Remover remover) {
        return new SyncHandler() {
            @Override
            public EntityType type() {
                return type;
            }

            @Override
            public Optional<State> find(UUID userId, UUID id) {
                return finder.apply(userId, id).map(e -> {
                    ObjectNode data = json.createObjectNode();
                    describer.accept(e, data);
                    return new State(e.getVersion(), e.isDeleted(), data);
                });
            }

            @Override
            public void save(UUID userId, UUID id, ObjectNode data) {
                saver.save(userId, id, data);
            }

            @Override
            public void delete(UUID userId, UUID id, ObjectNode options) {
                remover.remove(userId, id, options);
            }
        };
    }

    /** The same checks as for a request body of the object's own endpoint. */
    private <T> T read(ObjectNode data, Class<T> type) {
        T request;
        try {
            request = json.treeToValue(data, type);
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw ApiException.validation(Map.of("data", "has a field with a wrong type or value"));
        }
        Map<String, String> errors = new LinkedHashMap<>();
        for (ConstraintViolation<T> v : validator.validate(request)) {
            errors.putIfAbsent(v.getPropertyPath().toString(), v.getMessage());
        }
        if (!errors.isEmpty()) {
            throw ApiException.validation(errors);
        }
        return request;
    }

    private static ObjectNode withId(ObjectNode data, UUID id) {
        data.remove("version");
        return data.put("id", id.toString());
    }

    private static boolean cascade(ObjectNode options) {
        return options == null || options.path("cascade").asBoolean(true);
    }

    private static InboxOutcome outcome(ObjectNode data) {
        JsonNode value = data.path("outcome");
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        try {
            return InboxOutcome.valueOf(value.asText());
        } catch (IllegalArgumentException e) {
            throw ApiException.validation(Map.of("outcome", "must be TASK, SOMEDAY or TRASH"));
        }
    }

    private static UUID uuid(ObjectNode data, String field, boolean required) {
        JsonNode value = data.path(field);
        if (value.isMissingNode() || value.isNull()) {
            if (required) {
                throw ApiException.validation(Map.of(field, "must not be null"));
            }
            return null;
        }
        try {
            return UUID.fromString(value.asText());
        } catch (IllegalArgumentException e) {
            throw ApiException.validation(Map.of(field, "is not a UUID"));
        }
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }
}
