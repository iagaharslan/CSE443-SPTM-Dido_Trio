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

/** Achievements, time tracking, reports and the Dashboard over HTTP: FR-30, FR-41, FR-44 .. FR-46. */
class ProgressIntegrationTest extends ApiIntegrationTestBase {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    private void log(Session s, UUID task, String startedAt, int minutes) throws Exception {
        postJson(s, "/api/v1/tasks/" + task + "/time-entries", """
                {"startedAt":"%s","minutes":%d}""".formatted(startedAt, minutes)).andExpect(status().isCreated());
    }

    private void completeAt(UUID task, String time) {
        jdbc.update("update tasks set status = 'COMPLETED', completed_at = ?::timestamptz where id = ?", time, task);
    }

    @Test
    void completionIsLoggedOnceEvenWhenRepeated() throws Exception {   // FR-45
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Prepare RAD");
        UUID career = createSubMission(s, "Career", null);
        for (String status : new String[]{"COMPLETED", "IN_PROGRESS", "COMPLETED"}) {
            patchJson(s, "/api/v1/tasks/" + task, "{\"status\":\"%s\"}".formatted(status)).andExpect(status().isOk());
        }
        putJson(s, "/api/v1/sub-missions/" + career, "{\"title\":\"Career\",\"status\":\"COMPLETED\"}")
                .andExpect(status().isOk());
        createTask(s, "{\"title\":\"born done\",\"status\":\"COMPLETED\"}");

        JsonNode log = read(getJson(s, "/api/v1/achievements").andExpect(status().isOk()));
        assertThat(log.findValuesAsText("title")).containsExactlyInAnyOrder("Prepare RAD", "Career", "born done");
        deleteJson(s, "/api/v1/tasks/" + task).andExpect(status().isNoContent());
        assertThat(read(getJson(s, "/api/v1/achievements"))).hasSize(3);   // the log survives
        assertThat(read(getJson(s, "/api/v1/achievements?to=2020-01-01T00:00:00Z"))).isEmpty();
        getJson(s, "/api/v1/achievements?from=2021-01-01T00:00:00Z&to=2020-01-01T00:00:00Z").andExpect(status().isBadRequest());
    }

    @Test
    void onlyOneTimerRuns() throws Exception {   // FR-44
        Session s = signUpWithMission();
        UUID a = createTaskId(s, "A");
        UUID b = createTaskId(s, "B");
        getJson(s, "/api/v1/timer").andExpect(status().isNoContent());
        postJson(s, "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.running").value(true));
        postJson(s, "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isOk());
        postJson(s, "/api/v1/tasks/" + b + "/timer/stop", "").andExpect(status().isConflict());
        jdbc.update("update time_entries set started_at = started_at - interval '10 minutes' where task_id = ?", a);

        postJson(s, "/api/v1/tasks/" + b + "/timer/start", "").andExpect(status().isCreated());
        getJson(s, "/api/v1/timer").andExpect(jsonPath("$.taskId").value(b.toString()));
        JsonNode timeOfA = read(getJson(s, "/api/v1/tasks/" + a + "/time-entries"));
        assertThat(timeOfA.get("totalSeconds").asLong()).isBetween(600L, 660L);

        // Completing a Task ends its timer.
        patchJson(s, "/api/v1/tasks/" + b, "{\"status\":\"COMPLETED\"}").andExpect(status().isOk());
        getJson(s, "/api/v1/timer").andExpect(status().isNoContent());

        postJson(s, "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isCreated());
        postJson(s, "/api/v1/tasks/" + a + "/timer/stop", "").andExpect(status().isOk()).andExpect(jsonPath("$.running").value(false));
        postJson(s, "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isCreated());
        postJson(s, "/api/v1/tasks/" + a + "/archive", "").andExpect(status().isOk());
        getJson(s, "/api/v1/timer").andExpect(status().isNoContent());
        postJson(s, "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isUnprocessableEntity());
        postJson(signUpWithMission(), "/api/v1/tasks/" + a + "/timer/start", "").andExpect(status().isNotFound());
    }

    @Test
    void manualTimeIsValidatedAndRemovable() throws Exception {   // FR-44
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "A");
        String url = "/api/v1/tasks/" + task + "/time-entries";
        String body = "{\"id\":\"%s\",\"minutes\":25}".formatted(UUID.randomUUID());
        String id = read(postJson(s, url, body).andExpect(status().isCreated())).get("id").asText();
        postJson(s, url, body).andExpect(status().isOk());   // NFR-7
        postJson(s, url, "{\"minutes\":0}").andExpect(status().isBadRequest());
        postJson(s, url, "{\"minutes\":5,\"startedAt\":\"2099-01-01T00:00:00Z\"}").andExpect(status().isBadRequest());
        getJson(s, url).andExpect(jsonPath("$.totalSeconds").value(1500));
        deleteJson(s, "/api/v1/time-entries/" + id).andExpect(status().isNoContent());
        getJson(s, url).andExpect(jsonPath("$.totalSeconds").value(0));
        deleteJson(s, "/api/v1/time-entries/" + id).andExpect(status().isNotFound());
    }

    @Test
    void reportSplitsTimeAndUsesTheUsersDays() throws Exception {   // FR-46
        Session s = signUpWithMission();   // Europe/Istanbul, UTC+3
        UUID career = createSubMission(s, "Career", null);
        UUID work = createContextId(s, "work");
        UUID home = createContextId(s, "home");
        UUID rad = UUID.fromString(createTask(s, """
                {"title":"RAD","subMissionId":"%s","contextIds":["%s","%s"]}""".formatted(career, work, home)).get("id").asText());
        UUID run = createTaskId(s, "Run");

        log(s, rad, "2026-03-11T10:00:00Z", 90);
        // Monday 9 March starts at 21:00Z on Sunday; half of this hour belongs to the week before.
        log(s, run, "2026-03-08T20:30:00Z", 60);
        completeAt(rad, "2026-03-08T21:30:00Z");   // Monday 00:30 in Istanbul
        completeAt(run, "2026-03-08T20:59:00Z");   // Sunday 23:59, previous week

        JsonNode week = read(getJson(s, "/api/v1/reports?period=WEEK&date=2026-03-12").andExpect(status().isOk()));
        assertThat(week.get("from").asText()).isEqualTo("2026-03-09");
        assertThat(week.get("to").asText()).isEqualTo("2026-03-15");
        assertThat(week.get("completedCount").asInt()).isEqualTo(1);
        assertThat(week.get("previousCompletedCount").asInt()).isEqualTo(1);
        assertThat(week.at("/trend/0/completed").asInt()).isEqualTo(1);
        assertThat(week.get("trackedMinutes").asInt()).isEqualTo(120);
        assertThat(week.at("/timeBySubMission/0/name").asText()).isEqualTo("Career");
        assertThat(week.at("/timeBySubMission/0/minutes").asInt()).isEqualTo(90);
        assertThat(week.at("/timeBySubMission/0/percent").asInt()).isEqualTo(75);
        assertThat(week.at("/timeBySubMission/1/minutes").asInt()).isEqualTo(30);
        assertThat(week.at("/timeBySubMission/1").has("name")).isFalse();
        assertThat(week.get("timeByContext")).hasSize(3);

        JsonNode day = read(getJson(s, "/api/v1/reports?period=DAY&date=2026-03-09"));
        assertThat(day.get("trend")).hasSize(24);
        assertThat(day.at("/trend/0/completed").asInt()).isEqualTo(1);
        JsonNode month = read(getJson(s, "/api/v1/reports?period=MONTH&date=2026-03-31"));
        assertThat(month.get("trend")).hasSize(31);
        assertThat(month.get("completedCount").asInt()).isEqualTo(2);
        assertThat(month.get("trackedMinutes").asInt()).isEqualTo(150);
        getJson(s, "/api/v1/reports?period=YEAR").andExpect(status().isBadRequest());
        getJson(signUp(), "/api/v1/reports?period=MONTH&date=2026-03-31").andExpect(jsonPath("$.completedCount").value(0));
    }

    @Test
    void dashboardWorksBeforeAndAfterTheFirstMission() throws Exception {   // FR-10, FR-30, FR-41
        Session s = signUp();
        getJson(s, "/api/v1/dashboard").andExpect(status().isOk())
                .andExpect(jsonPath("$.mission").doesNotExist()).andExpect(jsonPath("$.inboxCount").value(0));

        putJson(s, "/api/v1/mission", "{\"text\":\"Keep learning\"}").andExpect(status().isCreated());
        createTask(s, "{\"title\":\"Call\",\"nextAction\":true}");
        postJson(s, "/api/v1/inbox", "{\"content\":\"idea\"}").andExpect(status().isCreated());
        LocalDate today = LocalDate.now(ISTANBUL);
        Instant noon = today.atTime(12, 0).atZone(ISTANBUL).toInstant();
        String appointment = "{\"title\":\"%s\",\"startAt\":\"%s\",\"endAt\":\"%s\",\"allDay\":%s}";
        postJson(s, "/api/v1/appointments", appointment.formatted("RAD review", noon, noon.plusSeconds(3600), false))
                .andExpect(status().isCreated());
        // Yesterday's all-day event ends exactly when today starts: it is not an Appointment of today.
        postJson(s, "/api/v1/appointments", appointment.formatted("Holiday",
                today.minusDays(1).atStartOfDay(ISTANBUL).toInstant(), today.atStartOfDay(ISTANBUL).toInstant(), true))
                .andExpect(status().isCreated());
        postJson(s, "/api/v1/weekly-reviews", "").andExpect(status().isCreated());

        JsonNode d = read(getJson(s, "/api/v1/dashboard").andExpect(status().isOk()));
        assertThat(d.at("/mission/text").asText()).isEqualTo("Keep learning");
        assertThat(d.at("/nextActions/0/tasks/0/title").asText()).isEqualTo("Call");
        assertThat(d.get("todaysAppointments").findValuesAsText("title")).containsExactly("RAD review");
        assertThat(d.get("inboxCount").asInt()).isEqualTo(1);
        assertThat(d.get("weeklyReviewOpen").asBoolean()).isTrue();
    }
}
