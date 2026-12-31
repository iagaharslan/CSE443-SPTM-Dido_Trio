package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import edu.gtu.sptm.domain.enums.TaskStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC-2 Define Mission Statement over HTTP: FR-5 .. FR-8, FR-43, NFR-26, NFR-27. */
class MissionIntegrationTest extends ApiIntegrationTestBase {

    @Test
    void missionIsMissingUntilDefined() throws Exception {   // FR-5 routing
        Session s = signUp();
        getJson(s, "/api/v1/mission")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
        getJson(s, "/api/v1/mission/versions").andExpect(status().isNotFound());
        getJson(s, "/api/v1/mission/progress").andExpect(status().isNotFound());
    }

    @Test
    void firstSaveCreatesMissionWithGuidedAnswers() throws Exception {   // FR-5, FR-6
        Session s = signUp();
        putJson(s, "/api/v1/mission", """
                {"text":"  To live with integrity  ","valuesAnswer":"Honesty","rolesAnswer":"Student",
                 "visionAnswer":"   "}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("To live with integrity"))
                .andExpect(jsonPath("$.valuesAnswer").value("Honesty"))
                .andExpect(jsonPath("$.rolesAnswer").value("Student"))
                .andExpect(jsonPath("$.visionAnswer").doesNotExist())
                .andExpect(jsonPath("$.currentVersionNo").value(1))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());

        getJson(s, "/api/v1/me").andExpect(jsonPath("$.hasMissionStatement").value(true));
        getJson(s, "/api/v1/mission").andExpect(jsonPath("$.text").value("To live with integrity"));
    }

    @Test
    void revisionsBuildAChronologicalHistory() throws Exception {   // FR-7, FR-8
        Session s = signUpWithMission();
        putJson(s, "/api/v1/mission", """
                {"text":"To live with integrity and keep learning"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersionNo").value(2));
        // Saving the same text again (e.g. only an answer changed) adds no version.
        putJson(s, "/api/v1/mission", """
                {"text":"To live with integrity and keep learning","valuesAnswer":"Curiosity"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersionNo").value(2))
                .andExpect(jsonPath("$.valuesAnswer").value("Curiosity"));

        JsonNode versions = read(getJson(s, "/api/v1/mission/versions").andExpect(status().isOk()));
        assertThat(versions).hasSize(2);
        assertThat(versions.get(0).get("versionNo").asInt()).isEqualTo(1);
        assertThat(versions.get(0).get("text").asText()).isEqualTo("To live with integrity");
        assertThat(versions.get(0).get("current").asBoolean()).isFalse();
        assertThat(versions.get(0).get("validUntil").asText())
                .isEqualTo(versions.get(1).get("validFrom").asText());
        assertThat(versions.get(1).get("text").asText()).endsWith("keep learning");
        assertThat(versions.get(1).get("current").asBoolean()).isTrue();
        assertThat(versions.get(1).has("validUntil")).isFalse();   // nulls are omitted (non_null)
    }

    @Test
    void blankMissionIsRejectedWithFieldError() throws Exception {   // UC-2 alt. flow 3a
        Session s = signUpWithMission();
        putJson(s, "/api/v1/mission", """
                {"text":"   "}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.text").exists());
    }

    @Test
    void missionTextIsStoredEncrypted() throws Exception {   // NFR-26
        Session s = signUpWithMission();
        putJson(s, "/api/v1/mission", """
                {"text":"A second text","valuesAnswer":"Family"}""").andExpect(status().isOk());

        String text = jdbc.queryForObject("select text from mission_statements where user_id = ?",
                String.class, s.userId());
        String answer = jdbc.queryForObject("select values_answer from mission_statements where user_id = ?",
                String.class, s.userId());
        String oldVersion = jdbc.queryForObject("""
                select v.text from mission_versions v join mission_statements m on m.id = v.mission_id
                where m.user_id = ?""", String.class, s.userId());
        assertThat(text).startsWith("enc:v1:").doesNotContain("second");
        assertThat(answer).startsWith("enc:v1:");
        assertThat(oldVersion).startsWith("enc:v1:");
    }

    @Test
    void progressRollsUpTasksThroughTheSubMissionTree() throws Exception {   // FR-43
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID degree = createSubMission(s, "Degree", career);
        UUID health = createSubMission(s, "Health", null);

        insertTask(s, career, TaskStatus.COMPLETED, false);
        insertTask(s, career, TaskStatus.IN_PROGRESS, false);
        insertTask(s, career, TaskStatus.NOT_STARTED, true);   // archived: not counted
        insertTask(s, degree, TaskStatus.COMPLETED, false);
        insertTask(s, degree, TaskStatus.COMPLETED, true);     // archived: not counted either
        insertTask(s, null, TaskStatus.NOT_STARTED, false);    // linked to the mission only
        UUID removed = insertTask(s, health, TaskStatus.COMPLETED, false);
        jdbc.update("update tasks set deleted_at = now() where id = ?", removed);   // tombstone: not counted

        JsonNode p = read(getJson(s, "/api/v1/mission/progress").andExpect(status().isOk()));
        assertThat(p.get("totalTasks").asLong()).isEqualTo(4);
        assertThat(p.get("completedTasks").asLong()).isEqualTo(2);
        assertThat(p.get("percent").asInt()).isEqualTo(50);

        JsonNode careerNode = p.get("subMissions").get(0);
        assertThat(careerNode.get("title").asText()).isEqualTo("Career");
        assertThat(careerNode.get("totalTasks").asLong()).isEqualTo(3);
        assertThat(careerNode.get("completedTasks").asLong()).isEqualTo(2);
        assertThat(careerNode.get("percent").asInt()).isEqualTo(66);
        JsonNode degreeNode = careerNode.get("children").get(0);
        assertThat(degreeNode.get("percent").asInt()).isEqualTo(100);

        JsonNode healthNode = p.get("subMissions").get(1);
        assertThat(healthNode.get("totalTasks").asLong()).isZero();
        assertThat(healthNode.get("percent").asInt()).isZero();
    }

    @Test
    void anEarlierTextCanBeRestored() throws Exception {   // FR-8
        Session s = signUpWithMission();
        putJson(s, "/api/v1/mission", "{\"text\":\"Second text\"}").andExpect(status().isOk());

        postJson(s, "/api/v1/mission/versions/1/restore", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("To live with integrity"))
                .andExpect(jsonPath("$.currentVersionNo").value(3));
        assertThat(read(getJson(s, "/api/v1/mission/versions")).get(1).get("text").asText()).isEqualTo("Second text");
        postJson(s, "/api/v1/mission/versions/9/restore", "").andExpect(status().isNotFound());
    }

    @Test
    void progressCountsOnlyTheUsersOwnTasks() throws Exception {   // NFR-27
        Session ayse = signUpWithMission();
        Session other = signUpWithMission();
        insertTask(other, null, TaskStatus.COMPLETED, false);

        getJson(ayse, "/api/v1/mission/progress")
                .andExpect(jsonPath("$.totalTasks").value(0))
                .andExpect(jsonPath("$.subMissions").isEmpty());
    }
}
