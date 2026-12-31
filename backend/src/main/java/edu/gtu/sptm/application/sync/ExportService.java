package edu.gtu.sptm.application.sync;

import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentResponse;
import edu.gtu.sptm.application.context.ContextDtos.ContextResponse;
import edu.gtu.sptm.application.context.ContextService;
import edu.gtu.sptm.application.gtd.GtdDtos.InboxItemResponse;
import edu.gtu.sptm.application.gtd.GtdDtos.WeeklyReviewResponse;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.application.gtd.WeeklyReviewService;
import edu.gtu.sptm.application.mission.MissionDtos.MissionResponse;
import edu.gtu.sptm.application.mission.MissionDtos.MissionVersionResponse;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionNode;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.mission.SubMissionService;
import edu.gtu.sptm.application.progress.ProgressDtos.AchievementResponse;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryResponse;
import edu.gtu.sptm.application.progress.ReportService;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.application.task.TaskDtos.ContextRef;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.application.user.UserDtos.MeResponse;
import edu.gtu.sptm.application.user.UserDtos.PreferencesDto;
import edu.gtu.sptm.application.user.UserService;
import edu.gtu.sptm.persistence.AppointmentRepository;
import edu.gtu.sptm.persistence.InboxItemRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.TimeEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** The User's data in an open format (FR-52, NFR-21; data portability, NFR-25). */
@Service
@Transactional   // reading Preferences may create the default row
public class ExportService {

    private final UserService users;
    private final MissionService missions;
    private final SubMissionService subMissions;
    private final ContextService contexts;
    private final TaskService taskService;
    private final ReportService reports;
    private final WeeklyReviewService reviews;
    private final TaskRepository tasks;
    private final InboxItemRepository inbox;
    private final TimeEntryRepository timeEntries;
    private final AppointmentRepository appointments;
    private final Clock clock;

    public ExportService(UserService users, MissionService missions, SubMissionService subMissions,
                         ContextService contexts, TaskService taskService, ReportService reports,
                         WeeklyReviewService reviews, TaskRepository tasks, InboxItemRepository inbox,
                         TimeEntryRepository timeEntries, AppointmentRepository appointments, Clock clock) {
        this.users = users;
        this.missions = missions;
        this.subMissions = subMissions;
        this.contexts = contexts;
        this.taskService = taskService;
        this.reports = reports;
        this.reviews = reviews;
        this.tasks = tasks;
        this.inbox = inbox;
        this.timeEntries = timeEntries;
        this.appointments = appointments;
        this.clock = clock;
    }

    /** Archived Tasks and processed Inbox Items are included; removed objects are not. */
    public record ExportDocument(Instant exportedAt, MeResponse user, PreferencesDto preferences,
                                 MissionResponse mission, List<MissionVersionResponse> missionVersions,
                                 List<SubMissionNode> subMissions, List<ContextResponse> contexts,
                                 List<TaskResponse> tasks, List<AchievementResponse> achievements,
                                 List<TimeEntryResponse> timeEntries, List<InboxItemResponse> inbox,
                                 List<AppointmentResponse> appointments, List<WeeklyReviewResponse> weeklyReviews) {
    }

    public ExportDocument exportJson(UUID userId) {
        MissionResponse mission = missions.find(userId).orElse(null);
        return new ExportDocument(clock.instant(), users.me(userId), users.getPreferences(userId), mission,
                mission == null ? List.of() : missions.versions(userId), subMissions.tree(userId),
                contexts.list(userId), allTasks(userId), reports.achievements(userId, null, null),
                timeEntries.findByUserIdAndDeletedAtIsNullOrderByStartedAtAsc(userId).stream()
                        .map(TimeTrackingService::toResponse).toList(),
                inbox.findByUserIdAndDeletedAtIsNullOrderByCapturedAtAsc(userId).stream()
                        .map(InboxService::toResponse).toList(),
                appointments.findByUserIdAndDeletedAtIsNullOrderByStartAtAsc(userId).stream()
                        .map(AppointmentService::toResponse).toList(),
                reviews.history(userId));
    }

    /** A ZIP archive with tasks.csv, mission-versions.csv and achievements.csv. */
    public byte[] exportCsv(UUID userId) {
        List<MissionVersionResponse> versions = missions.find(userId).isEmpty() ? List.of() : missions.versions(userId);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            write(zip, "tasks.csv", List.of("id", "title", "description", "status", "quadrant", "dueAt", "location",
                            "estimatedEffortMinutes", "subMissionId", "parentId", "contexts", "nextAction", "archived",
                            "createdAt", "completedAt"),
                    allTasks(userId).stream().map(t -> row(t.id(), t.title(), t.description(), t.status(), t.quadrant(),
                            t.dueAt(), t.location(), t.estimatedEffortMinutes(), t.subMissionId(), t.parentId(),
                            t.contexts().stream().map(ContextRef::name).collect(Collectors.joining(" ")),
                            t.nextAction(), t.archived(), t.createdAt(), t.completedAt())));
            write(zip, "mission-versions.csv", List.of("versionNo", "text", "validFrom", "validUntil", "current"),
                    versions.stream().map(v -> row(v.versionNo(), v.text(), v.validFrom(), v.validUntil(), v.current())));
            write(zip, "achievements.csv", List.of("id", "title", "achievedAt", "taskId", "subMissionId", "note"),
                    reports.achievements(userId, null, null).stream().map(a -> row(a.id(), a.title(), a.achievedAt(),
                            a.taskId(), a.subMissionId(), a.note())));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return bytes.toByteArray();
    }

    private List<TaskResponse> allTasks(UUID userId) {
        return tasks.findByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(userId).stream()
                .map(taskService::toResponse).toList();
    }

    private static void write(ZipOutputStream zip, String name, List<String> header, Stream<String> rows)
            throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        // The byte order mark makes Excel read Turkish letters correctly.
        String text = "\uFEFF" + String.join(",", header) + "\r\n" + rows.collect(Collectors.joining());
        zip.write(text.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private static String row(Object... values) {
        return Stream.of(values).map(v -> cell(v == null ? "" : v.toString())).collect(Collectors.joining(",")) + "\r\n";
    }

    /** RFC 4180 quoting. Text that a spreadsheet would run as a formula gets a leading apostrophe. */
    static String cell(String value) {
        String safe = !value.isEmpty() && "=+-\t".indexOf(value.charAt(0)) >= 0 ? "'" + value : value;
        return safe.contains(",") || safe.contains("\"") || safe.contains("\n") || safe.contains("\r")
                ? "\"" + safe.replace("\"", "\"\"") + "\"" : safe;
    }
}
