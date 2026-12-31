package edu.gtu.sptm.api.gtd;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.gtd.GtdDtos.CaptureRequest;
import edu.gtu.sptm.application.gtd.GtdDtos.InboxItemResponse;
import edu.gtu.sptm.application.gtd.GtdDtos.ProcessRequest;
import edu.gtu.sptm.application.gtd.GtdDtos.ProcessResponse;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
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

/** Boundary for InboxView and quick capture (UC-10, UC-11). */
@Tag(name = "Inbox")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/inbox")
public class InboxController {

    private final InboxService inbox;
    private final CurrentUser currentUser;

    public InboxController(InboxService inbox, CurrentUser currentUser) {
        this.inbox = inbox;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Unprocessed Inbox Items, oldest first")
    @GetMapping
    public List<InboxItemResponse> list() {
        return inbox.listUnprocessed(currentUser.id());
    }

    @Operation(summary = "Capture free text (201); a re-sent client id updates instead (200, NFR-7) (FR-29)")
    @PostMapping
    public ResponseEntity<InboxItemResponse> capture(@Valid @RequestBody CaptureRequest request) {
        Upserted<InboxItemResponse> result = inbox.capture(currentUser.id(), request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @Operation(summary = "Make a Task, keep for someday or discard (FR-31)")
    @PostMapping("/{id}/process")
    public ProcessResponse process(@PathVariable UUID id, @Valid @RequestBody ProcessRequest request) {
        return inbox.process(currentUser.id(), id, request);
    }

    @Operation(summary = "Remove an item that was captured by mistake")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        inbox.delete(currentUser.id(), id);
    }
}
