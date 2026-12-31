package edu.gtu.sptm.api.sync;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.sync.DeviceSyncService;
import edu.gtu.sptm.application.sync.SyncDtos.PullResponse;
import edu.gtu.sptm.application.sync.SyncDtos.PushRequest;
import edu.gtu.sptm.application.sync.SyncDtos.PushResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.integration.notification.DeviceEventHub;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Boundary for the synchronization of the User's devices (UC-20). */
@Tag(name = "Sync")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/sync")
public class SyncController {

    private static final int MAX_LIMIT = 1000;

    private final DeviceSyncService sync;
    private final DeviceEventHub devices;
    private final CurrentUser currentUser;

    public SyncController(DeviceSyncService sync, DeviceEventHub devices, CurrentUser currentUser) {
        this.sync = sync;
        this.devices = devices;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Everything that changed after the cursor, removals included; 0 = all data (FR-51)")
    @GetMapping
    public PullResponse pull(@RequestParam(defaultValue = "0") long since,
                             @RequestParam(defaultValue = "500") int limit) {
        if (since < 0 || limit < 1 || limit > MAX_LIMIT) {
            throw ApiException.validation(Map.of(since < 0 ? "since" : "limit",
                    since < 0 ? "must not be negative" : "must be between 1 and " + MAX_LIMIT));
        }
        return sync.pullChanges(currentUser.id(), since, limit);
    }

    @Operation(summary = "Send offline changes; every change gets its own result (FR-50, FR-51, NFR-7)")
    @PostMapping
    public PushResponse push(@Valid @RequestBody PushRequest request) {
        return sync.pushChanges(currentUser.id(), request);
    }

    @Operation(summary = "Event stream: 'change' (call GET /sync) and 'notification' (FR-48, NFR-10)")
    @GetMapping(path = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events() {
        return devices.open(currentUser.id());
    }
}
