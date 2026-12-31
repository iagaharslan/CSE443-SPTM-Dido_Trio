package edu.gtu.sptm.api.task;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemPatch;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemRequest;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemResponse;
import edu.gtu.sptm.application.task.TaskDtos.MatrixResponse;
import edu.gtu.sptm.application.task.TaskDtos.QuadrantRequest;
import edu.gtu.sptm.application.task.TaskDtos.ReminderRequest;
import edu.gtu.sptm.application.task.TaskDtos.ReminderResponse;
import edu.gtu.sptm.application.task.TaskDtos.SuggestQuadrantRequest;
import edu.gtu.sptm.application.task.TaskDtos.SuggestQuadrantResponse;
import edu.gtu.sptm.application.task.TaskDtos.TaskPatch;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.application.task.TaskQuery;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Boundary for the task list, the Task Form (UC-5) and the Time Management Matrix. */
@Tag(name = "Tasks")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/tasks")
public class TaskController {

    private final TaskService tasks;
    private final CurrentUser currentUser;

    public TaskController(TaskService tasks, CurrentUser currentUser) {
        this.tasks = tasks;
        this.currentUser = currentUser;
    }

    @Operation(summary = "List with filters and sorting (FR-22, FR-23)")
    @GetMapping
    public List<TaskResponse> list(@ParameterObject TaskQuery query) {
        return tasks.list(currentUser.id(), query);
    }

    @Operation(summary = "One Task with contexts, checklist and reminders")
    @GetMapping("/{id}")
    public TaskResponse get(@PathVariable UUID id) {
        return tasks.get(currentUser.id(), id);
    }

    @Operation(summary = "Create (201); a re-sent client id updates instead (200, NFR-7) (FR-12, FR-13)")
    @PostMapping
    public ResponseEntity<TaskResponse> create(@Valid @RequestBody TaskRequest request) {
        Upserted<TaskResponse> result = tasks.create(currentUser.id(), request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @Operation(summary = "Replace; omitted optional fields are cleared")
    @PutMapping("/{id}")
    public TaskResponse replace(@PathVariable UUID id, @Valid @RequestBody TaskRequest request) {
        return tasks.replace(currentUser.id(), id, request);
    }

    @Operation(summary = "Change only the fields sent, e.g. status or nextAction (FR-42)")
    @PatchMapping("/{id}")
    public TaskResponse patch(@PathVariable UUID id, @Valid @RequestBody TaskPatch patch) {
        return tasks.patch(currentUser.id(), id, patch);
    }

    @Operation(summary = "Remove; cascade=false keeps the subtasks and moves them one level up (FR-19, FR-20)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean cascade) {
        tasks.delete(currentUser.id(), id, cascade);
    }

    @Operation(summary = "Archive; cascade=false keeps the subtasks active, one level up (FR-18, FR-20)")
    @PostMapping("/{id}/archive")
    public TaskResponse archive(@PathVariable UUID id, @RequestParam(defaultValue = "true") boolean cascade) {
        return tasks.archive(currentUser.id(), id, cascade);
    }

    @Operation(summary = "Restore from the archive; 422 while the parent is archived (FR-18)")
    @PostMapping("/{id}/unarchive")
    public TaskResponse unarchive(@PathVariable UUID id) {
        return tasks.unarchive(currentUser.id(), id);
    }

    @Operation(summary = "Open Tasks grouped by Quadrant (FR-24)")
    @GetMapping("/matrix")
    public MatrixResponse matrix(@RequestParam(required = false) UUID subMissionId,
                                 @RequestParam(required = false) UUID contextId) {
        return tasks.matrix(currentUser.id(), subMissionId, contextId);
    }

    @Operation(summary = "Pick or drag into a Quadrant; suggestions stop for this Task (FR-26, FR-27)")
    @PatchMapping("/{id}/quadrant")
    public TaskResponse quadrant(@PathVariable UUID id, @Valid @RequestBody QuadrantRequest request) {
        return tasks.overrideQuadrant(currentUser.id(), id, request.quadrant());
    }

    @Operation(summary = "Suggested Quadrant from due date and effort; nothing is saved (FR-25)")
    @PostMapping("/suggest-quadrant")
    public SuggestQuadrantResponse suggestQuadrant(@Valid @RequestBody SuggestQuadrantRequest request) {
        return tasks.suggestQuadrant(request);
    }

    @Operation(summary = "Add a checklist item at the end (FR-17)")
    @PostMapping("/{id}/checklist")
    @ResponseStatus(HttpStatus.CREATED)
    public ChecklistItemResponse addChecklistItem(@PathVariable UUID id,
                                                  @Valid @RequestBody ChecklistItemRequest request) {
        return tasks.addChecklistItem(currentUser.id(), id, request.text());
    }

    @Operation(summary = "Edit, tick or move a checklist item; returns the whole checklist (FR-17)")
    @PatchMapping("/{id}/checklist/{itemId}")
    public List<ChecklistItemResponse> patchChecklistItem(@PathVariable UUID id, @PathVariable UUID itemId,
                                                          @Valid @RequestBody ChecklistItemPatch patch) {
        return tasks.patchChecklistItem(currentUser.id(), id, itemId, patch);
    }

    @Operation(summary = "Remove a checklist item (FR-17)")
    @DeleteMapping("/{id}/checklist/{itemId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteChecklistItem(@PathVariable UUID id, @PathVariable UUID itemId) {
        tasks.deleteChecklistItem(currentUser.id(), id, itemId);
    }

    @Operation(summary = "Add an absolute or relative reminder (FR-47)")
    @PostMapping("/{id}/reminders")
    @ResponseStatus(HttpStatus.CREATED)
    public ReminderResponse addReminder(@PathVariable UUID id, @Valid @RequestBody ReminderRequest request) {
        return tasks.addReminder(currentUser.id(), id, request);
    }

    @Operation(summary = "Remove a reminder (FR-47)")
    @DeleteMapping("/{id}/reminders/{reminderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteReminder(@PathVariable UUID id, @PathVariable UUID reminderId) {
        tasks.deleteReminder(currentUser.id(), id, reminderId);
    }
}
