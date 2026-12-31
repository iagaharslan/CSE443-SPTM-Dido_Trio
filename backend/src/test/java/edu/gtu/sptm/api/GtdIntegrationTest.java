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

/** Inbox and Weekly Review over HTTP: FR-29 .. FR-31, FR-34, FR-35. */
class GtdIntegrationTest extends ApiIntegrationTestBase {

    private UUID capture(Session s, String text) throws Exception {
        return UUID.fromString(read(postJson(s, "/api/v1/inbox", "{\"content\":\"%s\"}".formatted(text))
                .andExpect(status().isCreated())).get("id").asText());
    }

    @Test
    void capturedItemsAreListedOldestFirstAndEncrypted() throws Exception {   // FR-29, NFR-26
        Session s = signUp();   // works before a Mission Statement exists
        UUID first = capture(s, "renew passport");
        capture(s, "call dentist");
        JsonNode list = read(getJson(s, "/api/v1/inbox").andExpect(status().isOk()));
        assertThat(list).hasSize(2);
        assertThat(list.get(0).get("content").asText()).isEqualTo("renew passport");
        assertThat(jdbc.queryForObject("select content from inbox_items where id = ?", String.class, first))
                .startsWith("enc:v1:");
        postJson(s, "/api/v1/inbox", "{\"content\":\"  \"}").andExpect(status().isBadRequest());
    }

    @Test
    void resendingACapturedItemCreatesNoDuplicate() throws Exception {   // NFR-7
        Session s = signUp();
        String body = "{\"id\":\"%s\",\"content\":\"idea\",\"source\":\"VOICE\"}".formatted(UUID.randomUUID());
        postJson(s, "/api/v1/inbox", body).andExpect(status().isCreated());
        postJson(s, "/api/v1/inbox", body).andExpect(status().isOk()).andExpect(jsonPath("$.source").value("VOICE"));
        assertThat(read(getJson(s, "/api/v1/inbox"))).hasSize(1);
        postJson(signUp(), "/api/v1/inbox", body).andExpect(status().isConflict());
    }

    @Test
    void processingMakesATaskSomedayOrTrash() throws Exception {   // FR-31
        Session s = signUpWithMission();
        UUID context = createContextId(s, "errands");
        UUID task = capture(s, "renew passport");
        UUID someday = capture(s, "learn piano");
        UUID trash = capture(s, "asdf");

        postJson(s, "/api/v1/inbox/" + task + "/process", """
                {"outcome":"TASK","task":{"title":"Renew passport","nextAction":true,"contextIds":["%s"]}}"""
                .formatted(context))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.title").value("Renew passport"))
                .andExpect(jsonPath("$.item.processed").value(true))
                .andExpect(jsonPath("$.remaining").value(2));
        postJson(s, "/api/v1/inbox/" + someday + "/process", "{\"outcome\":\"SOMEDAY\"}")
                .andExpect(jsonPath("$.task.title").value("learn piano"))
                .andExpect(jsonPath("$.task.status").value("DEFERRED"));
        postJson(s, "/api/v1/inbox/" + trash + "/process", "{\"outcome\":\"TRASH\"}")
                .andExpect(jsonPath("$.task").doesNotExist())
                .andExpect(jsonPath("$.remaining").value(0));

        postJson(s, "/api/v1/inbox/" + task + "/process", "{\"outcome\":\"TASK\"}").andExpect(status().isConflict());
        assertThat(read(getJson(s, "/api/v1/tasks"))).hasSize(2);
    }

    @Test
    void aRefusedTaskFormLeavesTheItemUnprocessed() throws Exception {   // UC-11 alt. flow 4a
        Session s = signUpWithMission();
        UUID item = capture(s, "x");
        postJson(s, "/api/v1/inbox/" + item + "/process", """
                {"outcome":"TASK","task":{"title":"x","subMissionId":"%s"}}""".formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest());
        postJson(s, "/api/v1/inbox/" + item + "/process", "{\"outcome\":\"TASK\",\"task\":{}}")
                .andExpect(status().isBadRequest());
        assertThat(read(getJson(s, "/api/v1/inbox"))).hasSize(1);
        postJson(signUpWithMission(), "/api/v1/inbox/" + item + "/process", "{\"outcome\":\"TRASH\"}")
                .andExpect(status().isNotFound());   // NFR-27
    }

    @Test
    void longTextIsKeptInTheDescription() throws Exception {
        Session s = signUpWithMission();
        UUID item = capture(s, "a".repeat(400));
        postJson(s, "/api/v1/inbox/" + item + "/process", "{\"outcome\":\"TASK\"}")
                .andExpect(jsonPath("$.task.description").value("a".repeat(400)));
    }

    @Test
    void weeklyReviewIsGuidedResumedAndStored() throws Exception {   // FR-34, FR-35
        Session s = signUpWithMission();
        capture(s, "idea");
        Instant now = Instant.now();
        createTask(s, "{\"title\":\"late\",\"dueAt\":\"%s\"}".formatted(now.minus(1, ChronoUnit.DAYS)));
        createTask(s, "{\"title\":\"soon\",\"dueAt\":\"%s\"}".formatted(now.plus(3, ChronoUnit.DAYS)));
        createTask(s, "{\"title\":\"far\",\"dueAt\":\"%s\"}".formatted(now.plus(30, ChronoUnit.DAYS)));
        createTask(s, "{\"title\":\"maybe\",\"status\":\"DEFERRED\"}");
        createTask(s, "{\"title\":\"done\",\"status\":\"COMPLETED\"}");
        getJson(s, "/api/v1/weekly-reviews/current/agenda").andExpect(status().isNotFound());

        String id = read(postJson(s, "/api/v1/weekly-reviews", "").andExpect(status().isCreated())).get("id").asText();
        JsonNode agenda = read(getJson(s, "/api/v1/weekly-reviews/current/agenda").andExpect(status().isOk()));
        assertThat(agenda.at("/mission/text").asText()).isEqualTo("To live with integrity");
        assertThat(agenda.get("inbox")).hasSize(1);
        assertThat(agenda.get("overdue").findValuesAsText("title")).containsExactly("late");
        assertThat(agenda.get("upcoming").findValuesAsText("title")).containsExactly("soon");
        assertThat(agenda.get("deferred").findValuesAsText("title")).containsExactly("maybe");
        assertThat(agenda.at("/report/completedCount").asInt()).isEqualTo(1);
        assertThat(agenda.at("/report/trend")).hasSize(7);

        patchJson(s, "/api/v1/weekly-reviews/" + id, "{\"step\":\"TASKS\",\"notes\":\"so far\"}").andExpect(status().isOk());
        postJson(s, "/api/v1/weekly-reviews", "").andExpect(status().isOk())   // resumed
                .andExpect(jsonPath("$.id").value(id)).andExpect(jsonPath("$.currentStep").value("TASKS"));
        patchJson(s, "/api/v1/weekly-reviews/" + id, "{\"step\":\"DONE\"}").andExpect(status().isUnprocessableEntity());

        postJson(s, "/api/v1/weekly-reviews/" + id + "/complete", "{\"notes\":\"Health was neglected\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.notes").value("Health was neglected"));
        postJson(s, "/api/v1/weekly-reviews/" + id + "/complete", "").andExpect(status().isConflict());
        assertThat(read(getJson(s, "/api/v1/weekly-reviews"))).hasSize(1);
        postJson(s, "/api/v1/weekly-reviews", "").andExpect(status().isCreated());
    }
}
