package edu.gtu.sptm.api;

import edu.gtu.sptm.CalendarStub;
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

/** The five scenarios of the RAD (Section 3.4.1), step by step over the API. */
class RadScenarioIntegrationTest extends ApiIntegrationTestBase {

    @Autowired edu.gtu.sptm.application.notification.ReminderScheduler scheduler;

    @Test
    void setUpMissionAndFirstTask() throws Exception {
        Session ayse = signUp();
        getJson(ayse, "/api/v1/me").andExpect(jsonPath("$.hasMissionStatement").value(false));
        putJson(ayse, "/api/v1/mission", """
                {"text":"To live with integrity, keep learning and support my family.",
                 "valuesAnswer":"integrity, family, learning","rolesAnswer":"student, daughter, team member"}""").andExpect(status().isCreated());
        UUID career = createSubMission(ayse, "Career / Education", null);
        createSubMission(ayse, "Health", null);
        createSubMission(ayse, "Family", null);
        UUID work = createContextId(ayse, "@work");
        Instant due = Instant.now().plus(47, ChronoUnit.HOURS);
        postJson(ayse, "/api/v1/tasks/suggest-quadrant", """
                {"dueAt":"%s","estimatedEffortMinutes":360,"subMissionId":"%s"}""".formatted(due, career))
                .andExpect(jsonPath("$.quadrant").value("Q1_URGENT_IMPORTANT"));
        String task = createTask(ayse, """
                {"title":"Prepare CSE443 RAD","dueAt":"%s","estimatedEffortMinutes":360,"subMissionId":"%s",
                 "contextIds":["%s"],"nextAction":true}""".formatted(due, career, work)).get("id").asText();
        postJson(ayse, "/api/v1/tasks/" + task + "/reminders", "{\"minutesBeforeDue\":1440}").andExpect(status().isCreated());

        getJson(ayse, "/api/v1/tasks/matrix").andExpect(jsonPath("$.quadrants.Q1_URGENT_IMPORTANT[0].id").value(task));
        getJson(ayse, "/api/v1/dashboard").andExpect(jsonPath("$.nextActions[0].context.name").value("@work"))
                .andExpect(jsonPath("$.nextActions[0].tasks[0].id").value(task));
    }

    @Test
    void captureAndProcessIdea() throws Exception {
        Session mehmet = signUpWithMission();
        UUID family = createSubMission(mehmet, "Family", null);
        UUID errands = createContextId(mehmet, "errands");
        String item = read(postJson(mehmet, "/api/v1/inbox", "{\"content\":\"renew passport\",\"source\":\"VOICE\"}")).get("id").asText();
        getJson(mehmet, "/api/v1/dashboard").andExpect(jsonPath("$.inboxCount").value(1));
        postJson(mehmet, "/api/v1/inbox/" + item + "/process", """
                {"outcome":"TASK","task":{"title":"renew passport","subMissionId":"%s","contextIds":["%s"],"nextAction":true}}"""
                .formatted(family, errands)).andExpect(jsonPath("$.remaining").value(0));
        getJson(mehmet, "/api/v1/next-actions").andExpect(jsonPath("$[0].context.name").value("@errands"))
                .andExpect(jsonPath("$[0].tasks[0].title").value("renew passport"));
    }

    @Test
    void syncMeetingAndFollowUp() throws Exception {
        Session ayse = signUpWithMission();
        String code = "scenario-" + UUID.randomUUID();
        CalendarStub.Calendar google = CalendarStub.open(code);
        String account = read(postJson(ayse, "/api/v1/calendar/accounts", """
                {"provider":"GOOGLE","authCode":"%s","codeVerifier":"v","redirectUri":"http://localhost/cb"}""".formatted(code))).get("id").asText();
        ZoneId zone = ZoneId.of("Europe/Istanbul");
        Instant at1430 = LocalDate.now(zone).atTime(14, 30).atZone(zone).toInstant();
        String event = "{\"summary\":\"RAD review\",\"start\":{\"dateTime\":\"%s\"},\"end\":{\"dateTime\":\"%s\"}}";
        google.put("rad", event.formatted(at1430, at1430.plusSeconds(1800)));
        String sync = "/api/v1/calendar/accounts/" + account + "/sync";
        postJson(ayse, sync, "").andExpect(status().isOk());
        String appointment = read(getJson(ayse, "/api/v1/dashboard")).at("/todaysAppointments/0/id").asText();

        String task = read(postJson(ayse, "/api/v1/appointments/" + appointment + "/follow-up-task", "")
                .andExpect(jsonPath("$.title").value("Follow-up: RAD review"))).get("id").asText();
        for (String step : new String[]{"fix use case diagram", "add glossary"}) {
            postJson(ayse, "/api/v1/tasks/" + task + "/checklist", "{\"text\":\"%s\"}".formatted(step)).andExpect(status().isCreated());
        }
        Instant at1500 = at1430.plusSeconds(1800);
        Instant at1600 = at1430.plusSeconds(5400);
        putJson(ayse, "/api/v1/appointments/" + appointment, "{\"title\":\"RAD review\",\"startAt\":\"%s\",\"endAt\":\"%s\"}"
                .formatted(at1500, at1500.plusSeconds(1800))).andExpect(status().isOk());
        google.put("rad", event.formatted(at1600, at1600.plusSeconds(1800)));
        postJson(ayse, sync, "").andExpect(jsonPath("$.conflicts").value(1));
        postJson(ayse, "/api/v1/appointments/" + appointment + "/resolve", "{\"keep\":\"REMOTE\"}")
                .andExpect(jsonPath("$.startAt").value(at1600.toString()));
    }

    @Test
    void sundayWeeklyReview() throws Exception {
        Session mehmet = signUpWithMission();
        String late = createTask(mehmet, "{\"title\":\"late\",\"dueAt\":\"%s\"}".formatted(Instant.now().minusSeconds(99999))).get("id").asText();
        String run = createTask(mehmet, "{\"title\":\"start running twice a week\",\"status\":\"DEFERRED\"}").get("id").asText();
        scheduler.scheduleWeeklyReviewPrompts();
        jdbc.update("update reminders set remind_at = now() where user_id = ?", mehmet.userId());
        scheduler.pollDueReminders();
        getJson(mehmet, "/api/v1/notifications").andExpect(jsonPath("$[0].title").value("Time for your Weekly Review"));

        String review = read(postJson(mehmet, "/api/v1/weekly-reviews", "")).get("id").asText();
        patchJson(mehmet, "/api/v1/tasks/" + late, "{\"dueAt\":\"%s\"}".formatted(Instant.now().plusSeconds(99999))).andExpect(status().isOk());
        patchJson(mehmet, "/api/v1/tasks/" + run, "{\"status\":\"NOT_STARTED\"}").andExpect(status().isOk());
        getJson(mehmet, "/api/v1/weekly-reviews/current/agenda").andExpect(jsonPath("$.overdue").isEmpty()).andExpect(jsonPath("$.deferred").isEmpty());
        putJson(mehmet, "/api/v1/mission", "{\"text\":\"To live with integrity and stay healthy\"}").andExpect(jsonPath("$.currentVersionNo").value(2));
        postJson(mehmet, "/api/v1/weekly-reviews/" + review + "/complete", "{\"notes\":\"Health was neglected\"}").andExpect(jsonPath("$.currentStep").value("DONE"));
    }

    @Test
    void offlineUpdate() throws Exception {
        Session ayse = signUpWithMission();
        UUID a = createTaskId(ayse, "a");
        UUID b = createTaskId(ayse, "b");
        long laptopCursor = read(getJson(ayse, "/api/v1/sync")).get("cursor").asLong();
        StringBuilder outbox = new StringBuilder();
        for (UUID task : new UUID[]{a, b}) {
            outbox.append("{\"type\":\"TASK\",\"id\":\"%s\",\"op\":\"UPSERT\",\"baseVersion\":0,\"data\":{\"status\":\"COMPLETED\"},\"base\":{\"status\":\"NOT_STARTED\"}},".formatted(task));
        }
        for (int i = 0; i < 3; i++) {
            outbox.append("{\"type\":\"INBOX_ITEM\",\"id\":\"%s\",\"op\":\"UPSERT\",\"data\":{\"content\":\"idea %d\"}}%s".formatted(UUID.randomUUID(), i, i < 2 ? "," : ""));
        }
        postJson(ayse, "/api/v1/sync", "{\"changes\":[" + outbox + "]}").andExpect(status().isOk());

        JsonNode laptop = read(getJson(ayse, "/api/v1/sync?since=" + laptopCursor)).get("changes");
        assertThat(laptop.findValuesAsText("type")).containsExactlyInAnyOrder("TASK", "TASK", "ACHIEVEMENT", "ACHIEVEMENT", "INBOX_ITEM", "INBOX_ITEM", "INBOX_ITEM");
        getJson(ayse, "/api/v1/dashboard").andExpect(jsonPath("$.inboxCount").value(3));
    }
}
