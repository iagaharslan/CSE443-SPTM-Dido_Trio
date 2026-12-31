package edu.gtu.sptm.api.mission;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.mission.MissionDtos.MissionProgress;
import edu.gtu.sptm.application.mission.MissionDtos.MissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.MissionResponse;
import edu.gtu.sptm.application.mission.MissionDtos.MissionVersionResponse;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Boundary for MissionEditorView (UC-2) and the mission progress widget (FR-43). */
@Tag(name = "Mission")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/mission")
public class MissionController {

    private final MissionService missions;
    private final CurrentUser currentUser;

    public MissionController(MissionService missions, CurrentUser currentUser) {
        this.missions = missions;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Current Mission Statement; 404 until it is defined (FR-6)")
    @GetMapping
    public MissionResponse get() {
        return missions.get(currentUser.id());
    }

    @Operation(summary = "Create (201) or revise (200) the Mission Statement; keeps the history (FR-5, FR-7)")
    @PutMapping
    public ResponseEntity<MissionResponse> save(@Valid @RequestBody MissionRequest request) {
        return respond(missions.save(currentUser.id(), request));
    }

    @Operation(summary = "Every text of the Mission Statement, oldest first (FR-8)")
    @GetMapping("/versions")
    public List<MissionVersionResponse> versions() {
        return missions.versions(currentUser.id());
    }

    @Operation(summary = "Make an earlier text the current one again; the history is kept (FR-8)")
    @PostMapping("/versions/{versionNo}/restore")
    public MissionResponse restore(@PathVariable int versionNo) {
        return missions.restoreVersion(currentUser.id(), versionNo);
    }

    @Operation(summary = "Completed share of Tasks for the mission and each Sub-mission (FR-43)")
    @GetMapping("/progress")
    public MissionProgress progress() {
        return missions.progress(currentUser.id());
    }

    static <T> ResponseEntity<T> respond(Upserted<T> result) {
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }
}
