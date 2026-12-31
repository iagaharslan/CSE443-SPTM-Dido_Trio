package edu.gtu.sptm.api.dashboard;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.dashboard.DashboardService;
import edu.gtu.sptm.application.dashboard.DashboardService.Dashboard;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for DashboardView. */
@Tag(name = "Dashboard")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/dashboard")
public class DashboardController {

    private final DashboardService dashboard;
    private final CurrentUser currentUser;

    public DashboardController(DashboardService dashboard, CurrentUser currentUser) {
        this.dashboard = dashboard;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Mission, Next Actions, today's Appointments and counters in one call (FR-10, FR-30, FR-41)")
    @GetMapping
    public Dashboard get() {
        return dashboard.get(currentUser.id());
    }
}
