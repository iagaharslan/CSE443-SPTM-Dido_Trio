package edu.gtu.sptm.api.task;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.task.TaskDtos.NextActionGroup;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Boundary for NextActionsView (FR-32). */
@Tag(name = "Tasks")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/next-actions")
public class NextActionController {

    private final TaskService tasks;
    private final CurrentUser currentUser;

    public NextActionController(TaskService tasks, CurrentUser currentUser) {
        this.tasks = tasks;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Next Actions grouped by Context; untagged Tasks last (FR-32)")
    @GetMapping
    public List<NextActionGroup> nextActions(@RequestParam(required = false) UUID contextId) {
        return tasks.nextActions(currentUser.id(), contextId);
    }
}
