package edu.gtu.sptm.api.progress;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.progress.ProgressDtos.TaskTimeResponse;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryRequest;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryResponse;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for the focus timer and time entries (UC-15). */
@Tag(name = "Progress")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1)
public class TimeTrackingController {

    private final TimeTrackingService time;
    private final CurrentUser currentUser;

    public TimeTrackingController(TimeTrackingService time, CurrentUser currentUser) {
        this.time = time;
        this.currentUser = currentUser;
    }

    @Operation(summary = "The running timer; 204 when none is running (FR-44)")
    @GetMapping("/timer")
    public ResponseEntity<TimeEntryResponse> running() {
        return time.running(currentUser.id()).map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @Operation(summary = "Start the timer; a timer on another Task is stopped and saved (FR-44)")
    @PostMapping("/tasks/{taskId}/timer/start")
    public ResponseEntity<TimeEntryResponse> start(@PathVariable UUID taskId) {
        return respond(time.startTimer(currentUser.id(), taskId));
    }

    @Operation(summary = "Stop the timer and save the time; 409 when it is not running on this Task (FR-44)")
    @PostMapping("/tasks/{taskId}/timer/stop")
    public TimeEntryResponse stop(@PathVariable UUID taskId) {
        return time.stopTimer(currentUser.id(), taskId);
    }

    @Operation(summary = "Time entries of a Task and their sum")
    @GetMapping("/tasks/{taskId}/time-entries")
    public TaskTimeResponse list(@PathVariable UUID taskId) {
        return time.timeOf(currentUser.id(), taskId);
    }

    @Operation(summary = "Enter time spent by hand (FR-44)")
    @PostMapping("/tasks/{taskId}/time-entries")
    public ResponseEntity<TimeEntryResponse> log(@PathVariable UUID taskId,
                                                 @Valid @RequestBody TimeEntryRequest request) {
        return respond(time.logManual(currentUser.id(), taskId, request));
    }

    @Operation(summary = "Remove a time entry")
    @DeleteMapping("/time-entries/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        time.delete(currentUser.id(), id);
    }

    private static ResponseEntity<TimeEntryResponse> respond(Upserted<TimeEntryResponse> result) {
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }
}
