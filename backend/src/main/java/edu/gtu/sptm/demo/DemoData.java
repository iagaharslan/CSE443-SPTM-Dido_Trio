package edu.gtu.sptm.demo;

import edu.gtu.sptm.application.auth.AuthDtos.RegisterRequest;
import edu.gtu.sptm.application.auth.AuthService;
import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentRequest;
import edu.gtu.sptm.application.context.ContextDtos.ContextRequest;
import edu.gtu.sptm.application.context.ContextService;
import edu.gtu.sptm.application.gtd.GtdDtos.CaptureRequest;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.application.mission.MissionDtos.MissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionRequest;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.mission.SubMissionService;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryRequest;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.application.task.TaskDtos.ChecklistItemInput;
import edu.gtu.sptm.application.task.TaskDtos.ReminderRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.domain.enums.InboxSource;
import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.persistence.UserRepository;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * Example data for demonstrations: the User of the RAD scenarios. Runs only with the profile {@code demo} and
 * only once; the password comes from {@code SPTM_DEMO_PASSWORD}, so no known account can exist by accident.
 */
@Slf4j
@Component
@Profile("demo")
public class DemoData implements ApplicationRunner {

    public static final String EMAIL = "demo@sptm.example";
    private static final ZoneId ZONE = ZoneId.of("Europe/Istanbul");

    private final String password;
    private final Validator validator;
    private final AuthService auth;
    private final UserRepository users;
    private final MissionService missions;
    private final SubMissionService subMissions;
    private final ContextService contexts;
    private final TaskService tasks;
    private final InboxService inbox;
    private final TimeTrackingService time;
    private final AppointmentService appointments;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    public DemoData(@Value("${SPTM_DEMO_PASSWORD:}") String password, Validator validator, AuthService auth,
                    UserRepository users, MissionService missions, SubMissionService subMissions,
                    ContextService contexts, TaskService tasks, InboxService inbox, TimeTrackingService time,
                    AppointmentService appointments, JdbcTemplate jdbc, Clock clock) {
        this.password = password;
        this.validator = validator;
        this.auth = auth;
        this.users = users;
        this.missions = missions;
        this.subMissions = subMissions;
        this.contexts = contexts;
        this.tasks = tasks;
        this.inbox = inbox;
        this.time = time;
        this.appointments = appointments;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.existsByEmail(EMAIL)) {
            log.info("Demo data already exists ({})", EMAIL);
            return;
        }
        RegisterRequest account = new RegisterRequest("Ayşe Demo", EMAIL, password, true, ZONE.getId(), "en", "demo");
        var violations = validator.validate(account);
        if (!violations.isEmpty()) {
            throw new ConstraintViolationException("SPTM_DEMO_PASSWORD is missing or too weak", violations);
        }
        UUID user = auth.register(account, "demo").user().id();

        missions.save(user, new MissionRequest("To live with integrity and keep learning.", null, null, null));
        missions.save(user, new MissionRequest("To live with integrity, keep learning and support my family.",
                "integrity, family, learning", "student, daughter, team member", "an engineer people can trust"));
        UUID career = subMission(user, null, "Career / Education");
        UUID course = subMission(user, career, "CSE443 project");
        UUID health = subMission(user, null, "Health");
        UUID family = subMission(user, null, "Family");
        UUID work = context(user, "work");
        UUID home = context(user, "home");
        UUID phone = context(user, "phone");
        UUID errands = context(user, "errands");

        UUID sdd = task(user, "Finish the SDD", course, null, at(1, 17), 360, null, TaskStatus.IN_PROGRESS, true, work,
                new ChecklistItemInput(null, "Deployment diagram", true), new ChecklistItemInput(null, "Glossary", false));
        tasks.addReminder(user, sdd, new ReminderRequest(null, null, 120));
        UUID diagrams = task(user, "Draw the subsystem diagrams", course, sdd, at(1, 12), 90, null, TaskStatus.COMPLETED, false, work);
        task(user, "Review the traceability table", course, sdd, at(1, 15), 60, null, null, false, work);
        task(user, "Plan the spring semester", career, null, at(12, 12), 60, null, null, false, home);
        task(user, "Answer the survey of the student club", null, null, at(1, 20), 10, null, null, false, phone);
        task(user, "Sort old photos", null, null, null, 30, null, null, false, home);
        task(user, "Call grandmother", family, null, null, 20, null, null, true, phone);
        task(user, "Renew passport", family, null, at(-1, 12), 60, null, null, true, errands);
        task(user, "Start running twice a week", health, null, null, null, Quadrant.Q2_NOT_URGENT_IMPORTANT,
                TaskStatus.DEFERRED, false, null);

        // Some history for the reports
        finished(diagrams, 0);
        track(user, diagrams, 0, 40);
        String[] done = {"Write the use cases", "Interview the client", "Morning run", "Buy vegetables", "Read chapter 6"};
        UUID[] links = {course, course, health, family, career};
        for (int i = 0; i < done.length; i++) {
            UUID task = task(user, done[i], links[i], null, null, 60, null, TaskStatus.COMPLETED, false, i < 2 ? work : home);
            finished(task, i + 1);
            track(user, task, i + 1, 30 + 15 * i);
        }

        inbox.capture(user, new CaptureRequest(null, "Idea: a study group for the final exam", InboxSource.TEXT, null));
        inbox.capture(user, new CaptureRequest(null, "Buy a birthday present for Mehmet", InboxSource.VOICE, null));
        appointment(user, "RAD review with the advisor", "Room 204", 0, 14);
        appointment(user, "Dentist", null, 2, 10);
        log.info("Demo data created: sign in as {} with the password in SPTM_DEMO_PASSWORD", EMAIL);
    }

    private UUID subMission(UUID user, UUID parent, String title) {
        return subMissions.create(user, new SubMissionRequest(null, parent, title, null, null, null)).body().id();
    }

    private UUID context(UUID user, String name) {
        return contexts.create(user, new ContextRequest(null, name)).body().id();
    }

    private UUID task(UUID user, String title, UUID subMission, UUID parent, Instant due, Integer minutes,
                      Quadrant quadrant, TaskStatus status, boolean nextAction, UUID context,
                      ChecklistItemInput... checklist) {
        return tasks.create(user, new TaskRequest(null, title, null, subMission, parent, due, null, minutes, quadrant,
                status, nextAction, context == null ? null : List.of(context), List.of(checklist), null)).body().id();
    }

    private void track(UUID user, UUID task, int daysAgo, int minutes) {
        time.logManual(user, task, new TimeEntryRequest(null, ago(daysAgo).minusSeconds(minutes * 60L), minutes));
    }

    private void appointment(UUID user, String title, String location, int day, int hour) {
        Instant start = at(day, hour);
        appointments.create(user, new AppointmentRequest(null, title, null, location, start, start.plusSeconds(3600),
                false, null, null));
    }

    /** The services always record "now"; only the demo needs completions in the past. */
    private void finished(UUID task, int daysAgo) {
        Timestamp when = Timestamp.from(ago(daysAgo));
        jdbc.update("update tasks set completed_at = ? where id = ?", when, task);
        jdbc.update("update achievements set achieved_at = ? where task_id = ?", when, task);
    }

    private Instant ago(int days) {
        return clock.instant().minusSeconds(days * 86_400L + 60);
    }

    private Instant at(int dayFromToday, int hour) {
        return LocalDate.now(clock.withZone(ZONE)).plusDays(dayFromToday).atTime(hour, 0).atZone(ZONE).toInstant();
    }
}
