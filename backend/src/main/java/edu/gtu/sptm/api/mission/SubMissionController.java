package edu.gtu.sptm.api.mission;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionNode;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionResponse;
import edu.gtu.sptm.application.mission.SubMissionService;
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

/** Boundary for the Sub-mission tree of MissionEditorView (FR-9 .. FR-11). */
@Tag(name = "Sub-missions")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/sub-missions")
public class SubMissionController {

    private final SubMissionService subMissions;
    private final CurrentUser currentUser;

    public SubMissionController(SubMissionService subMissions, CurrentUser currentUser) {
        this.subMissions = subMissions;
        this.currentUser = currentUser;
    }

    @Operation(summary = "All Sub-missions as a tree (FR-9)")
    @GetMapping
    public List<SubMissionNode> tree() {
        return subMissions.tree(currentUser.id());
    }

    @Operation(summary = "One Sub-mission")
    @GetMapping("/{id}")
    public SubMissionResponse get(@PathVariable UUID id) {
        return subMissions.get(currentUser.id(), id);
    }

    @Operation(summary = "Create (201); a re-sent client id updates instead (200, NFR-7) (FR-10)")
    @PostMapping
    public ResponseEntity<SubMissionResponse> create(@Valid @RequestBody SubMissionRequest request) {
        return MissionController.respond(subMissions.create(currentUser.id(), request));
    }

    @Operation(summary = "Replace title, description, parent, status, position; cycles → 422 (FR-9, FR-10)")
    @PutMapping("/{id}")
    public SubMissionResponse update(@PathVariable UUID id, @Valid @RequestBody SubMissionRequest request) {
        return subMissions.update(currentUser.id(), id, request);
    }

    @Operation(summary = "Remove; 422 while active Tasks or child Sub-missions remain (FR-11)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        subMissions.delete(currentUser.id(), id);
    }
}
