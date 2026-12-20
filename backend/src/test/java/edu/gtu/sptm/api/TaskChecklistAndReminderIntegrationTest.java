package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Checklist (FR-17) and Reminders (FR-47) of a Task over HTTP. */
class TaskChecklistAndReminderIntegrationTest extends ApiIntegrationTestBase {

    private UUID addItem(Session s, UUID task, String text) throws Exception {
        JsonNode item = read(postJson(s, "/api/v1/tasks/" + task + "/checklist", """
                {"text":"%s"}""".formatted(text)).andExpect(status().isCreated()));
        return UUID.fromString(item.get("id").asText());
    }

    private static String texts(JsonNode list) {
        StringBuilder sb = new StringBuilder();
        list.forEach(n -> sb.append(n.get("text").asText()).append(n.get("position").asInt()).append(','));
        return sb.toString();
    }

    @Test
    void checklistItemsCanBeAddedTickedMovedAndRemoved() throws Exception {   // FR-17
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Trip");
        UUID passport = addItem(s, task, "Passport");
        UUID tickets = addItem(s, task, "Tickets");
        UUID charger = addItem(s, task, "Charger");

        patchJson(s, "/api/v1/tasks/" + task + "/checklist/" + passport, """
                {"done":true}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].done").value(true));

        JsonNode moved = read(patchJson(s, "/api/v1/tasks/" + task + "/checklist/" + charger, """
                {"position":0,"text":"Phone charger"}""").andExpect(status().isOk()));
        assertThat(texts(moved)).isEqualTo("Phone charger0,Passport1,Tickets2,");

        deleteJson(s, "/api/v1/tasks/" + task + "/checklist/" + passport).andExpect(status().isNoContent());
        JsonNode taskBody = read(getJson(s, "/api/v1/tasks/" + task));
        assertThat(texts(taskBody.get("checklist"))).isEqualTo("Phone charger0,Tickets1,");

        // Position past the end moves to the end.
        JsonNode last = read(patchJson(s, "/api/v1/tasks/" + task + "/checklist/" + charger, """
                {"position":99}""").andExpect(status().isOk()));
        assertThat(texts(last)).isEqualTo("Tickets0,Phone charger1,");
        assertThat(tickets).isNotNull();
    }

    @Test
    void checklistValidationAndUnknownItems() throws Exception {
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Trip");
        postJson(s, "/api/v1/tasks/" + task + "/checklist", """
                {"text":"  "}""").andExpect(status().isBadRequest());
        patchJson(s, "/api/v1/tasks/" + task + "/checklist/" + UUID.randomUUID(), """
                {"done":true}""").andExpect(status().isNotFound());
        deleteJson(s, "/api/v1/tasks/" + task + "/checklist/" + UUID.randomUUID()).andExpect(status().isNotFound());

        // An item of another Task of the same User cannot be reached through this Task.
        UUID otherTask = createTaskId(s, "Other");
        UUID item = addItem(s, otherTask, "x");
        patchJson(s, "/api/v1/tasks/" + task + "/checklist/" + item, """
                {"done":true}""").andExpect(status().isNotFound());
    }

    @Test
    void checklistTextIsStoredEncrypted() throws Exception {   // NFR-26
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Trip");
        UUID item = addItem(s, task, "Secret");
        assertThat(jdbc.queryForObject("select text from checklist_items where id = ?", String.class, item))
                .startsWith("enc:v1:");
    }

    @Test
    void absoluteReminderMustBeInTheFuture() throws Exception {   // FR-47
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Pay rent");
        Instant at = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

        postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"remindAt":"%s"}""".formatted(at))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.kind").value("ABSOLUTE"))
                .andExpect(jsonPath("$.delivered").value(false));
        postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"remindAt":"%s"}""".formatted(Instant.now().minus(1, ChronoUnit.HOURS)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.remindAt").exists());
        postJson(s, "/api/v1/tasks/" + task + "/reminders", "{}")
                .andExpect(status().isBadRequest());
        postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"remindAt":"%s","minutesBeforeDue":10}""".formatted(at))
                .andExpect(status().isBadRequest());
    }

    @Test
    void relativeReminderFollowsTheDueDate() throws Exception {   // FR-47
        Session s = signUpWithMission();
        UUID noDue = createTaskId(s, "Someday");
        postJson(s, "/api/v1/tasks/" + noDue + "/reminders", """
                {"minutesBeforeDue":30}""")
                .andExpect(status().isUnprocessableEntity());

        Instant due = Instant.now().plus(3, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);
        UUID task = UUID.fromString(createTask(s, """
                {"title":"Meeting","dueAt":"%s"}""".formatted(due)).get("id").asText());
        JsonNode reminder = read(postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"minutesBeforeDue":30}""").andExpect(status().isCreated()));
        assertThat(reminder.get("kind").asText()).isEqualTo("RELATIVE");
        assertThat(Instant.parse(reminder.get("remindAt").asText())).isEqualTo(due.minus(Duration.ofMinutes(30)));

        Instant newDue = due.plus(1, ChronoUnit.DAYS);
        JsonNode moved = read(patchJson(s, "/api/v1/tasks/" + task, """
                {"dueAt":"%s"}""".formatted(newDue)).andExpect(status().isOk()));
        assertThat(Instant.parse(moved.at("/reminders/0/remindAt").asText()))
                .isEqualTo(newDue.minus(Duration.ofMinutes(30)));

        // Clearing the due date (PUT without dueAt) removes relative reminders.
        putJson(s, "/api/v1/tasks/" + task, """
                {"title":"Meeting"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reminders").isEmpty());
    }

    @Test
    void reminderCanBeRemoved() throws Exception {
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Pay rent");
        JsonNode reminder = read(postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"remindAt":"%s"}""".formatted(Instant.now().plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isCreated()));
        String rid = reminder.get("id").asText();

        deleteJson(s, "/api/v1/tasks/" + task + "/reminders/" + rid).andExpect(status().isNoContent());
        deleteJson(s, "/api/v1/tasks/" + task + "/reminders/" + rid).andExpect(status().isNotFound());
        getJson(s, "/api/v1/tasks/" + task).andExpect(jsonPath("$.reminders").isEmpty());
        // The tombstone stays so other devices drop it too (FR-51); the scheduler skips it.
        assertThat(jdbc.queryForObject("select deleted_at is not null from reminders where id = ?::uuid",
                Boolean.class, rid)).isTrue();
    }

    @Test
    void deletingATaskRemovesItsReminders() throws Exception {
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "Pay rent");
        postJson(s, "/api/v1/tasks/" + task + "/reminders", """
                {"remindAt":"%s"}""".formatted(Instant.now().plus(1, ChronoUnit.DAYS)))
                .andExpect(status().isCreated());
        deleteJson(s, "/api/v1/tasks/" + task).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("select count(*) from reminders where task_id = ? and deleted_at is null",
                Long.class, task)).isZero();
    }
}
