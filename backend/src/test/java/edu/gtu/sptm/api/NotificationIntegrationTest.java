package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Delivery of Reminders by the System Clock (UC-17): FR-33, FR-48, FR-49, and the urgency refresh (FR-25). */
class NotificationIntegrationTest extends ApiIntegrationTestBase {

    @Autowired edu.gtu.sptm.application.notification.ReminderScheduler scheduler;
    @Autowired edu.gtu.sptm.application.task.UrgencyRefresher urgency;

    private UUID taskWithDueReminder(Session s, String title) throws Exception {
        UUID task = createTaskId(s, title);
        postJson(s, "/api/v1/tasks/" + task + "/reminders", "{\"remindAt\":\"2099-01-01T00:00:00Z\"}")
                .andExpect(status().isCreated());
        jdbc.update("update reminders set remind_at = now() - interval '1 second' where task_id = ?", task);
        return task;
    }

    private JsonNode notifications(Session s) throws Exception {
        return read(getJson(s, "/api/v1/notifications").andExpect(status().isOk()));
    }

    @Test
    void aDueReminderIsDeliveredExactlyOnce() throws Exception {   // FR-48
        Session s = signUpWithMission();
        UUID task = taskWithDueReminder(s, "Pay rent");
        Thread other = Thread.startVirtualThread(scheduler::pollDueReminders);   // a second server
        scheduler.pollDueReminders();
        other.join();
        scheduler.pollDueReminders();

        JsonNode list = notifications(s);
        assertThat(list).hasSize(1);
        assertThat(list.at("/0/title").asText()).isEqualTo("Pay rent");
        assertThat(list.at("/0/taskId").asText()).isEqualTo(task.toString());
        assertThat(list.at("/0/inAppOnly").asBoolean()).isFalse();
        getJson(s, "/api/v1/tasks/" + task).andExpect(jsonPath("$.reminders[0].delivered").value(true));

        String id = list.at("/0/id").asText();
        postJson(signUp(), "/api/v1/notifications/" + id + "/read", "").andExpect(status().isNotFound());   // NFR-27
        postJson(s, "/api/v1/notifications/" + id + "/read", "").andExpect(jsonPath("$.readAt").exists());
        assertThat(read(getJson(s, "/api/v1/notifications?unreadOnly=true"))).isEmpty();
        postJson(s, "/api/v1/notifications/read-all", "").andExpect(status().isNoContent());
    }

    @Test
    void disabledNotificationsStayInsideTheApplication() throws Exception {   // FR-49
        Session s = signUpWithMission();
        putJson(s, "/api/v1/me/preferences", """
                {"language":"tr","theme":"DARK","defaultView":"LIST","weeklyReviewDay":"SUNDAY",
                 "weeklyReviewTime":"20:00","notificationsEnabled":false}""").andExpect(status().isOk());
        taskWithDueReminder(s, "quiet");
        scheduler.pollDueReminders();
        assertThat(notifications(s).at("/0/inAppOnly").asBoolean()).isTrue();
    }

    @Test
    void nobodyIsRemindedOfAFinishedTask() throws Exception {
        Session s = signUpWithMission();
        UUID task = taskWithDueReminder(s, "done");
        patchJson(s, "/api/v1/tasks/" + task, "{\"status\":\"COMPLETED\"}").andExpect(status().isOk());
        scheduler.pollDueReminders();
        assertThat(notifications(s)).isEmpty();
    }

    @Test
    void theWeeklyPromptRepeatsMovesAndCanBePostponed() throws Exception {   // FR-33, UC-12 alt. flow 2a
        Session s = signUp();
        scheduler.scheduleWeeklyReviewPrompts();
        scheduler.scheduleWeeklyReviewPrompts();   // no second prompt
        String pending = "select %s from reminders where user_id = ? and kind = 'WEEKLY_REVIEW' and not delivered";
        assertThat(jdbc.queryForObject(pending.formatted("count(*)"), Integer.class, s.userId())).isEqualTo(1);

        String day = LocalDate.now(ZoneId.of("Europe/Istanbul")).plusDays(3).getDayOfWeek().name();
        putJson(s, "/api/v1/me/preferences", """
                {"language":"en","theme":"DARK","defaultView":"LIST","weeklyReviewDay":"%s",
                 "weeklyReviewTime":"09:30","notificationsEnabled":true}""".formatted(day)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject(pending.formatted("to_char(remind_at at time zone 'Europe/Istanbul', 'FMDAY HH24:MI')"),
                String.class, s.userId())).isEqualTo(day + " 09:30");

        Instant later = Instant.parse(read(postJson(s, "/api/v1/weekly-reviews/postpone", "")
                .andExpect(status().isOk())).get("remindAt").asText());
        assertThat(later).isBetween(Instant.now().plus(23, ChronoUnit.HOURS), Instant.now().plus(24, ChronoUnit.HOURS));

        jdbc.update("update reminders set remind_at = now() - interval '1 minute' where user_id = ?", s.userId());
        scheduler.pollDueReminders();
        assertThat(notifications(s).at("/0/kind").asText()).isEqualTo("WEEKLY_REVIEW");
        assertThat(jdbc.queryForObject(pending.formatted("count(*)"), Integer.class, s.userId())).isEqualTo(1);
    }

    @Test
    void suggestedUrgencyFollowsTheClock() throws Exception {   // FR-25, FR-26
        Session s = signUpWithMission();
        String body = "{\"title\":\"%s\",\"dueAt\":\"%s\"%s}";
        Instant far = Instant.now().plus(9, ChronoUnit.DAYS);
        UUID suggested = UUID.fromString(createTask(s, body.formatted("a", far, "")).get("id").asText());
        UUID chosen = UUID.fromString(createTask(s, body.formatted("b", far, ",\"quadrant\":\"Q2_NOT_URGENT_IMPORTANT\"")).get("id").asText());
        jdbc.update("update tasks set due_at = now() + interval '1 day' where user_id = ?", s.userId());
        urgency.refreshAll();
        getJson(s, "/api/v1/tasks/" + suggested).andExpect(jsonPath("$.urgent").value(true)).andExpect(jsonPath("$.version").value(0));
        getJson(s, "/api/v1/tasks/" + chosen).andExpect(jsonPath("$.urgent").value(false));
    }
}
