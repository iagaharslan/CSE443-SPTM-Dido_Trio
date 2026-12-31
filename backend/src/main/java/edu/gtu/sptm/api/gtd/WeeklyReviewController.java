package edu.gtu.sptm.api.gtd;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.gtd.GtdDtos.CompleteReviewRequest;
import edu.gtu.sptm.application.gtd.GtdDtos.ReviewAgenda;
import edu.gtu.sptm.application.gtd.GtdDtos.ReviewPatch;
import edu.gtu.sptm.application.gtd.GtdDtos.WeeklyReviewResponse;
import edu.gtu.sptm.application.gtd.WeeklyReviewService;
import edu.gtu.sptm.application.notification.NotificationDtos.PostponeResponse;
import edu.gtu.sptm.application.notification.WeeklyReviewPrompts;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for WeeklyReviewView (UC-12). */
@Tag(name = "Weekly Review")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/weekly-reviews")
public class WeeklyReviewController {

    private final WeeklyReviewService reviews;
    private final WeeklyReviewPrompts prompts;
    private final CurrentUser currentUser;

    public WeeklyReviewController(WeeklyReviewService reviews, WeeklyReviewPrompts prompts, CurrentUser currentUser) {
        this.reviews = reviews;
        this.prompts = prompts;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Start (201) or continue the unfinished review (200) (FR-34)")
    @PostMapping
    public ResponseEntity<WeeklyReviewResponse> start() {
        Upserted<WeeklyReviewResponse> result = reviews.startOrResume(currentUser.id());
        return ResponseEntity.status(result.created() ? HttpStatus.CREATED : HttpStatus.OK).body(result.body());
    }

    @Operation(summary = "All reviews with their notes, newest first (FR-35)")
    @GetMapping
    public List<WeeklyReviewResponse> history() {
        return reviews.history(currentUser.id());
    }

    @Operation(summary = "Mission, Inbox, overdue/upcoming/deferred Tasks and report of the open review (FR-34)")
    @GetMapping("/current/agenda")
    public ReviewAgenda agenda() {
        return reviews.agenda(currentUser.id());
    }

    @Operation(summary = "\"Later\": repeat the prompt in 24 hours (UC-12 alt. flow 2a)")
    @PostMapping("/postpone")
    public PostponeResponse postpone() {
        return prompts.postpone(currentUser.id());
    }

    @Operation(summary = "Save the current step and notes to continue later")
    @PatchMapping("/{id}")
    public WeeklyReviewResponse saveStep(@PathVariable UUID id, @Valid @RequestBody ReviewPatch patch) {
        return reviews.saveStep(currentUser.id(), id, patch);
    }

    @Operation(summary = "Complete with notes (FR-35)")
    @PostMapping("/{id}/complete")
    public WeeklyReviewResponse complete(@PathVariable UUID id,
                                         @Valid @RequestBody(required = false) CompleteReviewRequest request) {
        return reviews.complete(currentUser.id(), id, request == null ? null : request.notes());
    }
}
