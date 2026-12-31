package edu.gtu.sptm.api.calendar;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.calendar.CalendarDtos.AccountPatch;
import edu.gtu.sptm.application.calendar.CalendarDtos.AccountResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.ConnectRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.ProviderResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.SyncResult;
import edu.gtu.sptm.application.calendar.CalendarSyncService;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for the calendar accounts in SettingsView (UC-13). */
@Tag(name = "Calendar")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1 + "/calendar")
public class CalendarAccountController {

    private final CalendarSyncService calendars;
    private final CurrentUser currentUser;

    public CalendarAccountController(CalendarSyncService calendars, CurrentUser currentUser) {
        this.calendars = calendars;
        this.currentUser = currentUser;
    }

    @Operation(summary = "Providers and what a client needs to open their consent page (FR-36)")
    @GetMapping("/providers")
    public List<ProviderResponse> providers() {
        return calendars.providers();
    }

    @Operation(summary = "Connected calendar accounts")
    @GetMapping("/accounts")
    public List<AccountResponse> list() {
        return calendars.list(currentUser.id());
    }

    @Operation(summary = "Connect with the authorization code of the provider (FR-36)")
    @PostMapping("/accounts")
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse connect(@Valid @RequestBody ConnectRequest request) {
        return calendars.connect(currentUser.id(), request);
    }

    @Operation(summary = "Switch synchronization or the export of Task due dates on or off (FR-37, FR-38)")
    @PatchMapping("/accounts/{id}")
    public AccountResponse update(@PathVariable UUID id, @RequestBody AccountPatch patch) {
        return calendars.update(currentUser.id(), id, patch);
    }

    @Operation(summary = "Disconnect: tokens and the Appointments of this calendar are removed from SPTM")
    @DeleteMapping("/accounts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void disconnect(@PathVariable UUID id) {
        calendars.disconnect(currentUser.id(), id);
    }

    @Operation(summary = "Synchronize now; 503 if the provider cannot be reached (FR-37)")
    @PostMapping("/accounts/{id}/sync")
    public SyncResult sync(@PathVariable UUID id) {
        return calendars.synchronize(currentUser.id(), id);
    }
}
