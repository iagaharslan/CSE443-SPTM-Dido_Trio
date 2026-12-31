package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Filtering, sorting, the Matrix and Next Actions over HTTP: FR-22 .. FR-27, FR-32. */
class TaskPrioritizationIntegrationTest extends ApiIntegrationTestBase {

    private static String inDays(int days) {
        return Instant.now().plus(days, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString();
    }

    private UUID task(Session s, String json) throws Exception {
        return UUID.fromString(createTask(s, json).get("id").asText());
    }

    private static String ids(JsonNode list) {
        StringBuilder sb = new StringBuilder();
        list.forEach(n -> sb.append(n.get("title").asText()).append(','));
        return sb.toString();
    }

    @Test
    void quadrantIsSuggestedFromDueDateUntilTheUserOverridesIt() throws Exception {   // FR-25, FR-26
        Session s = signUpWithMission();
        JsonNode soon = createTask(s, """
                {"title":"Exam","estimatedEffortMinutes":60,"dueAt":"%s"}""".formatted(inDays(1)));
        assertThat(soon.get("quadrant").asText()).isEqualTo("Q1_URGENT_IMPORTANT");
        UUID id = UUID.fromString(soon.get("id").asText());

        // Moving the due date far away makes it not urgent any more.
        patchJson(s, "/api/v1/tasks/" + id, """
                {"dueAt":"%s"}""".formatted(inDays(20)))
                .andExpect(jsonPath("$.quadrant").value("Q2_NOT_URGENT_IMPORTANT"));

        patchJson(s, "/api/v1/tasks/" + id + "/quadrant", """
                {"quadrant":"Q4_NOT_URGENT_NOT_IMPORTANT"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quadrant").value("Q4_NOT_URGENT_NOT_IMPORTANT"))
                .andExpect(jsonPath("$.quadrantOverridden").value(true));
        // A later due-date change no longer moves it (FR-26).
        patchJson(s, "/api/v1/tasks/" + id, """
                {"dueAt":"%s"}""".formatted(inDays(1)))
                .andExpect(jsonPath("$.quadrant").value("Q4_NOT_URGENT_NOT_IMPORTANT"));

        patchJson(s, "/api/v1/tasks/" + id + "/quadrant", """
                {}""").andExpect(status().isBadRequest());
    }

    @Test
    void explicitQuadrantOnCreateCountsAsOverride() throws Exception {   // FR-26
        Session s = signUpWithMission();
        createTaskAndExpect(s, """
                {"title":"Call back","quadrant":"Q3_URGENT_NOT_IMPORTANT"}""");
    }

    private void createTaskAndExpect(Session s, String json) throws Exception {
        postJson(s, "/api/v1/tasks", json)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quadrant").value("Q3_URGENT_NOT_IMPORTANT"))
                .andExpect(jsonPath("$.important").value(false))
                .andExpect(jsonPath("$.urgent").value(true))
                .andExpect(jsonPath("$.quadrantOverridden").value(true));
    }

    @Test
    void suggestEndpointSavesNothing() throws Exception {   // FR-25
        Session s = signUpWithMission();
        postJson(s, "/api/v1/tasks/suggest-quadrant", """
                {"dueAt":"%s","estimatedEffortMinutes":45}""".formatted(inDays(1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quadrant").value("Q1_URGENT_IMPORTANT"))
                .andExpect(jsonPath("$.reason").value("DUE_SOON"));
        postJson(s, "/api/v1/tasks/suggest-quadrant", """
                {"important":false}""")
                .andExpect(jsonPath("$.quadrant").value("Q4_NOT_URGENT_NOT_IMPORTANT"))
                .andExpect(jsonPath("$.reason").value("NO_DUE_DATE"));
        assertThat(read(getJson(s, "/api/v1/tasks"))).isEmpty();
    }

    @Test
    void filtersCombine() throws Exception {   // FR-22
        Session s = signUpWithMission();
        UUID career = createSubMission(s, "Career", null);
        UUID work = createContextId(s, "work");
        task(s, """
                {"title":"A","subMissionId":"%s","contextIds":["%s"],"dueAt":"%s","status":"IN_PROGRESS"}"""
                .formatted(career, work, inDays(3)));
        task(s, """
                {"title":"B","subMissionId":"%s","dueAt":"%s"}""".formatted(career, inDays(30)));
        task(s, """
                {"title":"C","contextIds":["%s"],"nextAction":true}""".formatted(work));

        assertThat(ids(read(getJson(s, "/api/v1/tasks?subMissionId=" + career)))).isEqualTo("A,B,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?noSubMission=true")))).isEqualTo("C,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?contextId=" + work)))).isEqualTo("A,C,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?status=IN_PROGRESS,COMPLETED")))).isEqualTo("A,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?quadrant=Q1_URGENT_IMPORTANT")))).isEqualTo("");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?dueFrom=" + inDays(1) + "&dueTo=" + inDays(10)))))
                .isEqualTo("A,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?nextAction=true")))).isEqualTo("C,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?subMissionId=" + career + "&contextId=" + work))))
                .isEqualTo("A,");
    }

    @Test
    void sortByDueDateQuadrantOrCreation() throws Exception {   // FR-23
        Session s = signUpWithMission();
        task(s, """
                {"title":"later","dueAt":"%s"}""".formatted(inDays(30)));
        task(s, """
                {"title":"undated"}""");
        task(s, """
                {"title":"urgent","dueAt":"%s"}""".formatted(inDays(1)));
        task(s, """
                {"title":"trivial","quadrant":"Q4_NOT_URGENT_NOT_IMPORTANT"}""");

        assertThat(ids(read(getJson(s, "/api/v1/tasks")))).isEqualTo("urgent,later,undated,trivial,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?sort=quadrant"))))
                .isEqualTo("urgent,later,undated,trivial,");
        assertThat(ids(read(getJson(s, "/api/v1/tasks?sort=createdAt&direction=desc"))))
                .isEqualTo("trivial,urgent,undated,later,");
        getJson(s, "/api/v1/tasks?sort=title")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.sort").exists());
        getJson(s, "/api/v1/tasks?direction=up").andExpect(status().isBadRequest());
        getJson(s, "/api/v1/tasks?status=DONE").andExpect(status().isBadRequest());
    }

    @Test
    void matrixGroupsOpenTasksIntoAllFourQuadrants() throws Exception {   // FR-24
        Session s = signUpWithMission();
        UUID parent = task(s, """
                {"title":"Exam","estimatedEffortMinutes":60,"dueAt":"%s"}""".formatted(inDays(1)));
        task(s, """
                {"title":"Revise notes","estimatedEffortMinutes":60,"parentId":"%s","dueAt":"%s"}""".formatted(parent, inDays(1)));
        task(s, """
                {"title":"Read","estimatedEffortMinutes":60,"dueAt":"%s"}""".formatted(inDays(10)));
        task(s, """
                {"title":"Done already","status":"COMPLETED"}""");
        UUID archived = task(s, """
                {"title":"Old","quadrant":"Q4_NOT_URGENT_NOT_IMPORTANT"}""");
        postJson(s, "/api/v1/tasks/" + archived + "/archive", "").andExpect(status().isOk());

        JsonNode q = read(getJson(s, "/api/v1/tasks/matrix").andExpect(status().isOk())).get("quadrants");
        assertThat(ids(q.get("Q1_URGENT_IMPORTANT"))).isEqualTo("Exam,Revise notes,");   // subtasks too
        assertThat(ids(q.get("Q2_NOT_URGENT_IMPORTANT"))).isEqualTo("Read,");
        assertThat(q.get("Q3_URGENT_NOT_IMPORTANT")).isEmpty();
        assertThat(q.get("Q4_NOT_URGENT_NOT_IMPORTANT")).isEmpty();
    }

    @Test
    void nextActionsAreGroupedByContext() throws Exception {   // FR-32
        Session s = signUpWithMission();
        UUID work = createContextId(s, "work");
        UUID home = createContextId(s, "home");
        task(s, """
                {"title":"Email boss","nextAction":true,"contextIds":["%s"]}""".formatted(work));
        task(s, """
                {"title":"Call plumber","nextAction":true,"contextIds":["%s","%s"],"dueAt":"%s"}"""
                .formatted(home, work, inDays(2)));
        task(s, """
                {"title":"Think","nextAction":true}""");
        task(s, """
                {"title":"Not next","contextIds":["%s"]}""".formatted(work));
        task(s, """
                {"title":"Finished","nextAction":true,"status":"COMPLETED","contextIds":["%s"]}""".formatted(work));

        JsonNode groups = read(getJson(s, "/api/v1/next-actions").andExpect(status().isOk()));
        assertThat(groups).hasSize(3);
        assertThat(groups.get(0).at("/context/name").asText()).isEqualTo("@home");
        assertThat(ids(groups.get(0).get("tasks"))).isEqualTo("Call plumber,");
        assertThat(groups.get(1).at("/context/name").asText()).isEqualTo("@work");
        assertThat(ids(groups.get(1).get("tasks"))).isEqualTo("Call plumber,Email boss,");
        assertThat(groups.get(2).has("context")).isFalse();
        assertThat(ids(groups.get(2).get("tasks"))).isEqualTo("Think,");

        JsonNode onlyHome = read(getJson(s, "/api/v1/next-actions?contextId=" + home));
        assertThat(onlyHome).hasSize(1);
        assertThat(onlyHome.get(0).at("/context/id").asText()).isEqualTo(home.toString());
    }
}
