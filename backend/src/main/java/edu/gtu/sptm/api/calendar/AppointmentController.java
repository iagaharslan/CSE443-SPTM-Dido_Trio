package edu.gtu.sptm.api.calendar;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.ConflictResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.FollowUpRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.ResolveRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for CalendarView (UC-13, UC-14). */
@Tag(name = "Calendar")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/appointments")
public class AppointmentController {

    private final AppointmentService appointments;
    private final CurrentUser currentUser;

    public AppointmentController(AppointmentService appointments, CurrentUser currentUser) {
        this.appointments = appointments;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Appointments that touch the time range; to is exclusive")
    @GetMapping
    public List<AppointmentResponse> list(@RequestParam Instant from, @RequestParam Instant to) {
        return appointments.list(currentUser.id(), from, to);
    }

    @Operation(summary = "One Appointment")
    @GetMapping("/{id}")
    public AppointmentResponse get(@PathVariable UUID id) {
        return appointments.get(currentUser.id(), id);
    }

    @Operation(summary = "Create (201); a re-sent client id updates instead (200, NFR-7) (FR-37)")
    @PostMapping
    public ResponseEntity<AppointmentResponse> create(@Valid @RequestBody AppointmentRequest request) {
        Upserted<AppointmentResponse> result = appointments.create(currentUser.id(), request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @Operation(summary = "Replace; a connected calendar receives the change at the next synchronization (FR-37)")
    @PutMapping("/{id}")
    public AppointmentResponse update(@PathVariable UUID id, @Valid @RequestBody AppointmentRequest request) {
        return appointments.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Remove, also from the connected calendar (FR-37)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        appointments.delete(currentUser.id(), id);
    }

    @Operation(summary = "Appointments changed both here and in the calendar, with both versions (FR-39)")
    @GetMapping("/conflicts")
    public List<ConflictResponse> conflicts() {
        return appointments.conflicts(currentUser.id());
    }

    @Operation(summary = "Keep the LOCAL or REMOTE version; 204 if keeping REMOTE removed the Appointment (FR-39)")
    @PostMapping("/{id}/resolve")
    public ResponseEntity<AppointmentResponse> resolve(@PathVariable UUID id,
                                                       @Valid @RequestBody ResolveRequest request) {
        return appointments.resolve(currentUser.id(), id, request.keep())
                .map(ResponseEntity::ok).orElse(ResponseEntity.noContent().build());
    }

    @Operation(summary = "Create a follow-up Task linked to the Appointment (FR-40)")
    @PostMapping("/{id}/follow-up-task")
    @ResponseStatus(HttpStatus.CREATED)
    public TaskResponse followUp(@PathVariable UUID id, @Valid @RequestBody(required = false) FollowUpRequest request) {
        return appointments.createFollowUp(currentUser.id(), id,
                request == null ? new FollowUpRequest(null, null, null, null, null) : request);
    }
}
