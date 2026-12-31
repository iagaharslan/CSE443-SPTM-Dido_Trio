package edu.gtu.sptm.api.progress;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.progress.ProgressDtos.AchievementResponse;
import edu.gtu.sptm.application.progress.ProgressDtos.Period;
import edu.gtu.sptm.application.progress.ProgressDtos.ProgressReport;
import edu.gtu.sptm.application.progress.ReportService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for InsightsView: Progress Reports and the achievement log (UC-16). */
@Tag(name = "Progress")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1)
public class ReportController {

    private final ReportService reports;
    private final CurrentUser currentUser;

    public ReportController(ReportService reports, CurrentUser currentUser) {
        this.reports = reports;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Progress Report of the day, week or month that contains the date (default today) (FR-46)")
    @GetMapping("/reports")
    public ProgressReport report(@RequestParam(defaultValue = "WEEK") Period period,
                                 @RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return reports.generate(currentUser.id(), period, date);
    }

    @Operation(summary = "Achievement log, newest first; from is inclusive, to exclusive (FR-45)")
    @GetMapping("/achievements")
    public List<AchievementResponse> achievements(@RequestParam(required = false) Instant from,
                                                  @RequestParam(required = false) Instant to) {
        return reports.achievements(currentUser.id(), from, to);
    }
}
