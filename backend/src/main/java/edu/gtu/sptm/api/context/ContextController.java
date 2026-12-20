package edu.gtu.sptm.api.context;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.context.ContextDtos.ContextRequest;
import edu.gtu.sptm.application.context.ContextDtos.ContextResponse;
import edu.gtu.sptm.application.context.ContextService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Boundary for the Context list in settings and the task editor (FR-28). */
@Tag(name = "Contexts")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/contexts")
public class ContextController {

    private final ContextService contexts;
    private final CurrentUser currentUser;

    public ContextController(ContextService contexts, CurrentUser currentUser) {
        this.contexts = contexts;
        this.currentUser = currentUser;
    }

    @Operation(summary = "All Contexts, by name")
    @GetMapping
    public List<ContextResponse> list() {
        return contexts.list(currentUser.id());
    }

    @Operation(summary = "One Context")
    @GetMapping("/{id}")
    public ContextResponse get(@PathVariable UUID id) {
        return contexts.get(currentUser.id(), id);
    }

    @Operation(summary = "Create (201); a re-sent client id updates instead (200, NFR-7); duplicate name → 409")
    @PostMapping
    public ResponseEntity<ContextResponse> create(@Valid @RequestBody ContextRequest request) {
        Upserted<ContextResponse> result = contexts.create(currentUser.id(), request);
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @Operation(summary = "Rename; duplicate name → 409")
    @PutMapping("/{id}")
    public ContextResponse update(@PathVariable UUID id, @Valid @RequestBody ContextRequest request) {
        return contexts.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Remove the Context and its tags on Tasks; the Tasks stay")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        contexts.delete(currentUser.id(), id);
    }
}
