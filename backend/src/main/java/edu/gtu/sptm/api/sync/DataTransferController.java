package edu.gtu.sptm.api.sync;

import edu.gtu.sptm.api.ApiPaths;
import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.IcsImportResult;
import edu.gtu.sptm.application.sync.ExportService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.security.CurrentUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Boundary for data export and calendar file import in SettingsView (UC-18). */
@Tag(name = "Import and export")
@SecurityRequirement(name = "bearer")
@RestController
@RequestMapping(ApiPaths.V1)
public class DataTransferController {

    private static final int MAX_ICS_BYTES = 5 * 1024 * 1024;

    private final ExportService exports;
    private final AppointmentService appointments;
    private final CurrentUser currentUser;

    public DataTransferController(ExportService exports, AppointmentService appointments, CurrentUser currentUser) {
        this.exports = exports;
        this.appointments = appointments;
        this.currentUser = currentUser;
    }

    @Operation(summary = "All data as json, csv (ZIP with three files) or ics (Appointments) (FR-52, NFR-21)")
    @GetMapping("/export")
    public ResponseEntity<Object> export(@RequestParam(defaultValue = "json") String format) {
        UUID userId = currentUser.id();
        return switch (format) {
            case "json" -> file("sptm-export.json", MediaType.APPLICATION_JSON, exports.exportJson(userId));
            case "csv" -> file("sptm-export.zip", MediaType.valueOf("application/zip"), exports.exportCsv(userId));
            case "ics" -> file("sptm-calendar.ics", MediaType.valueOf("text/calendar;charset=UTF-8"),
                    appointments.exportIcs(userId).getBytes(StandardCharsets.UTF_8));
            default -> throw ApiException.validation(Map.of("format", "must be json, csv or ics"));
        };
    }

    @Operation(summary = "Import Appointments from an .ics file sent as the request body (NFR-21)")
    @PostMapping(path = "/import/ics", consumes = {"text/calendar", MediaType.APPLICATION_OCTET_STREAM_VALUE})
    public IcsImportResult importIcs(@RequestBody byte[] file) {
        if (file.length > MAX_ICS_BYTES) {
            throw ApiException.validation(Map.of("file", "must not be larger than 5 MB"));
        }
        return appointments.importIcs(currentUser.id(), file);
    }

    private static ResponseEntity<Object> file(String name, MediaType type, Object body) {
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"").body(body);
    }
}
