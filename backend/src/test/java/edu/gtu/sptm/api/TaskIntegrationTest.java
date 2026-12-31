package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Task CRUD, hierarchy and archive over HTTP: FR-12, FR-13, FR-15, FR-18, FR-28, NFR-7, NFR-26, NFR-27. */
class TaskIntegrationTest extends ApiIntegrationTestBase {

    @Test
    void taskNeedsAMissionStatement() throws Exception {   // FR-13
        Session s = signUp();
        postJson(s, "/api/v1/tasks", """
                {"title":"Read a book"}""")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE"));
    }

    @Test
    void createWithAllFieldsAndDefaults() throws Exception {   // FR-12
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID home = createContextId(s, "home");
        UUID work = createContextId(s, "work");
        Instant due = Instant.now().plus(10, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

        JsonNode task = createTask(s, """
                {"title":"  Prepare RAD  ","description":"Chapter 3","subMissionId":"%s","dueAt":"%s",
                 "location":"Library","estimatedEffortMinutes":90,"contextIds":["%s","%s"]}"""
                .formatted(career, due, work, home));

        assertThat(task.get("title").asText()).isEqualTo("Prepare RAD");
        assertThat(task.get("subMissionId").asText()).isEqualTo(career.toString());
        assertThat(Instant.parse(task.get("dueAt").asText())).isEqualTo(due);
        assertThat(task.get("status").asText()).isEqualTo("NOT_STARTED");
        assertThat(task.get("quadrant").asText()).isEqualTo("Q2_NOT_URGENT_IMPORTANT");
        assertThat(task.get("quadrantOverridden").asBoolean()).isFalse();
        assertThat(task.get("nextAction").asBoolean()).isFalse();
        assertThat(task.get("archived").asBoolean()).isFalse();
        assertThat(task.get("subtaskCount").asInt()).isZero();
        assertThat(task.get("contexts")).extracting(c -> c.get("name").asText()).containsExactly("@home", "@work");
        assertThat(task.has("parentId")).isFalse();
    }

    @Test
    void invalidInputGivesFieldErrors() throws Exception {   // UC-5 alt. flow 6a
        Session s = signUpWithMission();
        postJson(s, "/api/v1/tasks", """
                {"title":"","estimatedEffortMinutes":-1}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.title").exists())
                .andExpect(jsonPath("$.fieldErrors.estimatedEffortMinutes").exists());
        postJson(s, "/api/v1/tasks", """
                {"title":"x","status":"DONE"}""")
                .andExpect(status().isBadRequest());
        postJson(s, "/api/v1/tasks", """
                {"title":"x","subMissionId":"%s"}""".formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.subMissionId").exists());
        postJson(s, "/api/v1/tasks", """
                {"title":"x","contextIds":["%s"]}""".formatted(UUID.randomUUID()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.contextIds").exists());
    }

    @Test
    void putReplacesAndClearsOmittedFieldsButKeepsStatus() throws Exception {
        Session s = signUpWithMission();
        UUID home = createContextId(s, "home");
        UUID id = UUID.fromString(createTask(s, """
                {"title":"Draft","description":"old","location":"Home","status":"IN_PROGRESS",
                 "nextAction":true,"contextIds":["%s"]}""".formatted(home)).get("id").asText());

        putJson(s, "/api/v1/tasks/" + id, """
                {"title":"Final"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Final"))
                .andExpect(jsonPath("$.description").doesNotExist())
                .andExpect(jsonPath("$.location").doesNotExist())
                .andExpect(jsonPath("$.contexts").isEmpty())
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.nextAction").value(true))
                .andExpect(jsonPath("$.version").value(1));
    }

    @Test
    void patchChangesOnlyTheGivenFields() throws Exception {   // FR-42
        Session s = signUpWithMission();
        UUID id = UUID.fromString(createTask(s, """
                {"title":"Gym","description":"Leg day"}""").get("id").asText());

        patchJson(s, "/api/v1/tasks/" + id, """
                {"status":"COMPLETED"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty())
                .andExpect(jsonPath("$.description").value("Leg day"));
        patchJson(s, "/api/v1/tasks/" + id, """
                {"status":"IN_PROGRESS","nextAction":true}""")
                .andExpect(jsonPath("$.completedAt").doesNotExist())
                .andExpect(jsonPath("$.nextAction").value(true));
        patchJson(s, "/api/v1/tasks/" + id, """
                {"title":""}""").andExpect(status().isBadRequest());
    }

    @Test
    void staleVersionIsRejected() throws Exception {   // two devices edit the same Task
        Session s = signUpWithMission();
        UUID id = createTaskId(s, "Shared");
        patchJson(s, "/api/v1/tasks/" + id, """
                {"title":"Phone edit","version":0}""").andExpect(status().isOk());
        patchJson(s, "/api/v1/tasks/" + id, """
                {"title":"Laptop edit","version":0}""")
                .andExpect(status().isConflict());
        getJson(s, "/api/v1/tasks/" + id).andExpect(jsonPath("$.title").value("Phone edit"));
    }

    @Test
    void resendingTheSameClientIdUpdatesInsteadOfDuplicating() throws Exception {   // NFR-7
        Session s = signUpWithMission();
        UUID id = UUID.randomUUID();
        postJson(s, "/api/v1/tasks", """
                {"id":"%s","title":"Offline"}""".formatted(id)).andExpect(status().isCreated());
        postJson(s, "/api/v1/tasks", """
                {"id":"%s","title":"Offline"}""".formatted(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
        assertThat(read(getJson(s, "/api/v1/tasks"))).hasSize(1);
    }

    @Test
    void hierarchyHasThreeLevelsAndRejectsCycles() throws Exception {   // FR-15, FR-20
        Session s = signUpWithMission();
        UUID root = createTaskId(s, "Thesis");
        UUID chapter = UUID.fromString(createTask(s, """
                {"title":"Chapter 1","parentId":"%s"}""".formatted(root)).get("id").asText());
        UUID section = UUID.fromString(createTask(s, """
                {"title":"Section 1.1","parentId":"%s"}""".formatted(chapter)).get("id").asText());

        getJson(s, "/api/v1/tasks/" + root).andExpect(jsonPath("$.subtaskCount").value(1));
        assertThat(read(getJson(s, "/api/v1/tasks"))).hasSize(1);                      // top level only
        assertThat(read(getJson(s, "/api/v1/tasks?includeSubtasks=true"))).hasSize(3);
        JsonNode children = read(getJson(s, "/api/v1/tasks?parentId=" + chapter));
        assertThat(children).hasSize(1);
        assertThat(children.get(0).get("id").asText()).isEqualTo(section.toString());

        patchJson(s, "/api/v1/tasks/" + root, """
                {"parentId":"%s"}""".formatted(section))
                .andExpect(status().isUnprocessableEntity());
        putJson(s, "/api/v1/tasks/" + root, """
                {"title":"Thesis","parentId":"%s"}""".formatted(root))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void archivingTakesSubtasksAlongAndRestoreIsTopDown() throws Exception {   // FR-18
        Session s = signUpWithMission();
        UUID root = createTaskId(s, "Move house");
        UUID child = UUID.fromString(createTask(s, """
                {"title":"Pack","parentId":"%s","nextAction":true}""".formatted(root)).get("id").asText());

        postJson(s, "/api/v1/tasks/" + root + "/archive", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(true))
                .andExpect(jsonPath("$.archivedAt").isNotEmpty());
        getJson(s, "/api/v1/tasks/" + child)
                .andExpect(jsonPath("$.archived").value(true))
                .andExpect(jsonPath("$.nextAction").value(false));
        assertThat(read(getJson(s, "/api/v1/tasks"))).isEmpty();
        assertThat(read(getJson(s, "/api/v1/tasks?archived=true"))).hasSize(1);

        postJson(s, "/api/v1/tasks/" + child + "/unarchive", "").andExpect(status().isUnprocessableEntity());
        postJson(s, "/api/v1/tasks/" + root + "/unarchive", "")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.archived").value(false));
        postJson(s, "/api/v1/tasks/" + child + "/unarchive", "").andExpect(status().isOk());
    }

    @Test
    void deleteRemovesSubtasksAsTombstones() throws Exception {   // FR-51
        Session s = signUpWithMission();
        UUID root = createTaskId(s, "Trip");
        UUID child = UUID.fromString(createTask(s, """
                {"title":"Book hotel","parentId":"%s"}""".formatted(root)).get("id").asText());

        deleteJson(s, "/api/v1/tasks/" + root).andExpect(status().isNoContent());

        getJson(s, "/api/v1/tasks/" + root).andExpect(status().isNotFound());
        getJson(s, "/api/v1/tasks/" + child).andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("select count(*) from tasks where id in (?, ?) and deleted_at is not null",
                Long.class, root, child)).isEqualTo(2);
    }

    @Test
    void personalTextIsStoredEncrypted() throws Exception {   // NFR-26
        Session s = signUpWithMission();
        UUID id = UUID.fromString(createTask(s, """
                {"title":"Doctor appointment","description":"Bring results","location":"Clinic"}""")
                .get("id").asText());
        jdbc.query("select title, description, location from tasks where id = ?", rs -> {
            assertThat(rs.getString("title")).startsWith("enc:v1:");
            assertThat(rs.getString("description")).startsWith("enc:v1:");
            assertThat(rs.getString("location")).startsWith("enc:v1:");
        }, id);
    }

    @Test
    void anotherUsersTasksAreInvisible() throws Exception {   // NFR-27
        Session owner = signUpWithMission();
        Session other = signUpWithMission();
        UUID task = createTaskId(owner, "Private");
        UUID ownerContext = createContextId(owner, "home");
        UUID ownerSub = createSubMission(owner, "Career", null);

        getJson(other, "/api/v1/tasks/" + task).andExpect(status().isNotFound());
        patchJson(other, "/api/v1/tasks/" + task, """
                {"title":"Hacked"}""").andExpect(status().isNotFound());
        deleteJson(other, "/api/v1/tasks/" + task).andExpect(status().isNotFound());
        postJson(other, "/api/v1/tasks/" + task + "/archive", "").andExpect(status().isNotFound());
        postJson(other, "/api/v1/tasks/" + task + "/checklist", """
                {"text":"x"}""").andExpect(status().isNotFound());
        postJson(other, "/api/v1/tasks", """
                {"title":"x","parentId":"%s"}""".formatted(task))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.parentId").exists());
        postJson(other, "/api/v1/tasks", """
                {"title":"x","contextIds":["%s"]}""".formatted(ownerContext))
                .andExpect(status().isBadRequest());
        postJson(other, "/api/v1/tasks", """
                {"title":"x","subMissionId":"%s"}""".formatted(ownerSub))
                .andExpect(status().isBadRequest());
        postJson(other, "/api/v1/tasks", """
                {"id":"%s","title":"Hijack"}""".formatted(task))
                .andExpect(status().isConflict());

        assertThat(read(getJson(other, "/api/v1/tasks"))).isEmpty();
        getJson(owner, "/api/v1/tasks/" + task).andExpect(jsonPath("$.title").value("Private"));
    }

    @Test
    void subMissionDeleteRuleSeesTasksCreatedOverHttp() throws Exception {   // FR-11 with real Tasks
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID task = UUID.fromString(createTask(s, """
                {"title":"Apply","subMissionId":"%s"}""".formatted(career)).get("id").asText());

        deleteJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isUnprocessableEntity());
        postJson(s, "/api/v1/tasks/" + task + "/archive", "").andExpect(status().isOk());
        deleteJson(s, "/api/v1/sub-missions/" + career).andExpect(status().isNoContent());
    }

    @Test
    void theUserMayKeepTheSubtasks() throws Exception {   // FR-20
        Session s = signUpWithMission();
        UUID root = createTaskId(s, "root");
        UUID middle = child(s, "middle", root);
        UUID leaf = child(s, "leaf", middle);

        postJson(s, "/api/v1/tasks/" + middle + "/archive?cascade=false", "").andExpect(status().isOk());
        getJson(s, "/api/v1/tasks/" + leaf)
                .andExpect(jsonPath("$.archived").value(false))
                .andExpect(jsonPath("$.parentId").value(root.toString()));

        deleteJson(s, "/api/v1/tasks/" + root + "?cascade=false").andExpect(status().isNoContent());
        getJson(s, "/api/v1/tasks/" + root).andExpect(status().isNotFound());
        getJson(s, "/api/v1/tasks/" + leaf)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parentId").doesNotExist());
    }

    @Test
    void aParentShowsTheProgressOfItsSubtasks() throws Exception {   // FR-43
        Session s = signUpWithMission();
        UUID root = createTaskId(s, "root");
        getJson(s, "/api/v1/tasks/" + root).andExpect(jsonPath("$.progressPercent").doesNotExist());
        UUID first = child(s, "first", root);
        child(s, "second", root);
        UUID third = child(s, "third", root);
        patchJson(s, "/api/v1/tasks/" + first, "{\"status\":\"COMPLETED\"}").andExpect(status().isOk());
        postJson(s, "/api/v1/tasks/" + third + "/archive", "").andExpect(status().isOk());

        getJson(s, "/api/v1/tasks/" + root)
                .andExpect(jsonPath("$.subtaskCount").value(2))
                .andExpect(jsonPath("$.completedSubtaskCount").value(1))
                .andExpect(jsonPath("$.progressPercent").value(50));
    }

    private UUID child(Session s, String title, UUID parent) throws Exception {
        return UUID.fromString(createTask(s, "{\"title\":\"%s\",\"parentId\":\"%s\"}".formatted(title, parent))
                .get("id").asText());
    }
}
