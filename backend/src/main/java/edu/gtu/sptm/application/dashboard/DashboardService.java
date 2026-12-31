package edu.gtu.sptm.application.dashboard;

import edu.gtu.sptm.application.calendar.AppointmentService;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentResponse;
import edu.gtu.sptm.application.gtd.InboxService;
import edu.gtu.sptm.application.mission.MissionDtos.MissionProgress;
import edu.gtu.sptm.application.mission.MissionDtos.MissionResponse;
import edu.gtu.sptm.application.mission.MissionService;
import edu.gtu.sptm.application.notification.NotificationService;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeEntryResponse;
import edu.gtu.sptm.application.progress.TimeTrackingService;
import edu.gtu.sptm.application.task.TaskDtos.NextActionGroup;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.persistence.WeeklyReviewRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Everything the Dashboard shows, in one call (FR-10, FR-30, FR-41). */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    private final MissionService missions;
    private final TaskService tasks;
    private final AppointmentService appointments;
    private final InboxService inbox;
    private final NotificationService notifications;
    private final TimeTrackingService time;
    private final WeeklyReviewRepository reviews;

    public DashboardService(MissionService missions, TaskService tasks, AppointmentService appointments,
                            InboxService inbox, NotificationService notifications, TimeTrackingService time,
                            WeeklyReviewRepository reviews) {
        this.missions = missions;
        this.tasks = tasks;
        this.appointments = appointments;
        this.inbox = inbox;
        this.notifications = notifications;
        this.time = time;
        this.reviews = reviews;
    }

    /**
     * @param mission              absent until a Mission Statement is defined; so is {@code progress}
     * @param todaysAppointments   today in the User's time zone
     * @param runningTimer         absent when no timer is running
     * @param weeklyReviewOpen     an unfinished Weekly Review can be continued
     */
    public record Dashboard(MissionResponse mission, MissionProgress progress, List<NextActionGroup> nextActions,
                            List<AppointmentResponse> todaysAppointments, long inboxCount, long unreadNotifications,
                            int calendarConflicts, TimeEntryResponse runningTimer, boolean weeklyReviewOpen) {
    }

    public Dashboard get(UUID userId) {
        MissionResponse mission = missions.find(userId).orElse(null);
        return new Dashboard(mission, mission == null ? null : missions.progress(userId),
                tasks.nextActions(userId, null), appointments.today(userId), inbox.countUnprocessed(userId),
                notifications.countUnread(userId), appointments.conflicts(userId).size(),
                time.running(userId).orElse(null), reviews.findByUserIdAndCompletedAtIsNull(userId).isPresent());
    }
}
