package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import edu.gtu.sptm.domain.enums.TaskStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sub-missions over HTTP: FR-9, FR-10, FR-11, NFR-7, NFR-26, NFR-27. */
class SubMissionIntegrationTest extends ApiIntegrationTestBase {

    @Test
    void subMissionNeedsAMissionStatementFirst() throws Exception {
        Session s = signUp();
        postJson(s, "/api/v1/sub-missions", """
                {"title":"Career"}""")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"));
    }

    @Test
    void createReturnsDefaultsAndValidatesTitle() throws Exception {   // FR-10
        Session s = signUpWithMission();
        postJson(s, "/api/v1/sub-missions", """
                {"title":"  Career  ","description":"Grow as an engineer"}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Career"))
                .andExpect(jsonPath("$.status").value("NOT_STARTED"))
                .andExpect(jsonPath("$.position").value(0))
                .andExpect(jsonPath("$.parentId").doesNotExist());

        postJson(s, "/api/v1/sub-missions", """
                {"title":" ","position":-1}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.position").exists());
    }

    @Test
    void treeNestsChildrenInPositionOrder() throws Exception {   // FR-9
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID health = createSubMission(s, "Health", null);
        UUID degree = createSubMission(s, "Degree", career);
        UUID english = createSubMission(s, "English", career);
        UUID thesis = createSubMission(s, "Thesis", degree);   // third level

        JsonNode tree = read(getJson(s, "/api/v1/sub-missions").andExpect(status().isOk()));
        assertThat(tree).hasSize(2);
        assertThat(tree.get(0).get("id").asText()).isEqualTo(career.toString());
        assertThat(tree.get(1).get("id").asText()).isEqualTo(health.toString());
        JsonNode children = tree.get(0).get("children");
        assertThat(children.get(0).get("id").asText()).isEqualTo(degree.toString());
        assertThat(children.get(0).get("position").asInt()).isZero();
        assertThat(children.get(1).get("id").asText()).isEqualTo(english.toString());
        assertThat(children.get(1).get("position").asInt()).isEqualTo(1);
        assertThat(children.get(0).at("/children/0/id").asText()).isEqualTo(thesis.toString());
    }

    @Test
    void updateMovesAndChangesStatus() throws Exception {   // FR-9, FR-10
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID health = createSubMission(s, "Health", null);
        UUID degree = createSubMission(s, "Degree", career);

        putJson(s, "/api/v1/sub-missions/" + degree, """
                {"title":"Degree","parentId":"%s","status":"IN_PROGRESS"}""".formatted(health))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").value(health.toString()))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.version").value(1));

        // Without status the status stays; without parent it moves to the top level.
        putJson(s, "/api/v1/sub-missions/" + degree, """
                {"title":"University degree"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").doesNotExist())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.position").value(2));
    }

    @Test
    void cyclesAreRejected() throws Exception {   // FR-9
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID degree = createSubMission(s, "Degree", career);
        UUID thesis = createSubMission(s, "Thesis", degree);

        putJson(s, "/api/v1/sub-missions/" + career, """
                {"title":"Career","parentId":"%s"}""".formatted(thesis))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"));
        putJson(s, "/api/v1/sub-missions/" + career, """
                {"title":"Career","parentId":"%s"}""".formatted(career))
                .andExpect(status().isUnprocessableEntity());
        getJson(s, "/api/v1/sub-missions/" + career).andExpect(jsonPath("$.parentId").doesNotExist());
    }

    @Test
    void resendingTheSameClientIdUpdatesInsteadOfDuplicating() throws Exception {   // NFR-7
        Session s = signUpWithMission();
        UUID id = UUID.randomUUID();
        postJson(s, "/api/v1/sub-missions", """
                {"id":"%s","title":"Offline"}""".formatted(id))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(id.toString()));
        postJson(s, "/api/v1/sub-missions", """
                {"id":"%s","title":"Offline (edited)"}""".formatted(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Offline (edited)"));

        assertThat(read(getJson(s, "/api/v1/sub-missions"))).hasSize(1);

        deleteJson(s, "/api/v1/sub-missions/" + id).andExpect(status().isNoContent());
        postJson(s, "/api/v1/sub-missions", """
                {"id":"%s","title":"Late re-send"}""".formatted(id))
                .andExpect(status().isConflict());
    }

    @Test
    void subMissionWithActiveTasksCannotBeRemoved() throws Exception {   // FR-11
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID task = insertTask(s, career, TaskStatus.IN_PROGRESS, false);

        deleteJson(s, "/api/v1/sub-missions/" + career)
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("1 active task")));

        jdbc.update("update tasks set archived = true, archived_at = now() where id = ?", task);
        deleteJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isNoContent());

        getJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isNotFound());
        assertThat(read(getJson(s, "/api/v1/sub-missions"))).isEmpty();
        // Tombstone stays for device sync (FR-51).
        assertThat(jdbc.queryForObject("select deleted_at is not null from sub_missions where id = ?",
                Boolean.class, career)).isTrue();
    }

    @Test
    void subMissionWithChildrenCannotBeRemoved() throws Exception {   // FR-11
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID degree = createSubMission(s, "Degree", career);

        deleteJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isUnprocessableEntity());
        deleteJson(s, "/api/v1/sub-missions/" + degree).andExpect(status().isNoContent());
        deleteJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isNoContent());
    }

    @Test
    void titleIsStoredEncrypted() throws Exception {   // NFR-26
        Session s = signUpWithMission();
        UUID id = createSubMission(s, "Secret plan", null);
        assertThat(jdbc.queryForObject("select title from sub_missions where id = ?", String.class, id))
                .startsWith("enc:v1:");
    }

    @Test
    void anotherUsersSubMissionsAreInvisible() throws Exception {   // NFR-27
        Session owner = signUpWithMission();
        Session other = signUpWithMission();
        UUID career = createSubMission(owner, "Career", null);

        getJson(other, "/api/v1/sub-missions/" + career).andExpect(status().isNotFound());
        putJson(other, "/api/v1/sub-missions/" + career, """
                {"title":"Hacked"}""").andExpect(status().isNotFound());
        deleteJson(other, "/api/v1/sub-missions/" + career).andExpect(status().isNotFound());
        postJson(other, "/api/v1/sub-missions", """
                {"title":"Child","parentId":"%s"}""".formatted(career))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.parentId").exists());
        // Re-using someone else's id must not overwrite their row.
        postJson(other, "/api/v1/sub-missions", """
                {"id":"%s","title":"Hijack"}""".formatted(career))
                .andExpect(status().isConflict());

        getJson(owner, "/api/v1/sub-missions/" + career).andExpect(jsonPath("$.title").value("Career"));
        assertThat(read(getJson(other, "/api/v1/sub-missions"))).isEmpty();
    }
}
