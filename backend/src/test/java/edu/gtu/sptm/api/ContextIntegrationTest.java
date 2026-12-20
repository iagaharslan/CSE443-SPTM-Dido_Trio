package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import edu.gtu.sptm.domain.enums.TaskStatus;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Contexts over HTTP: FR-28, NFR-7, NFR-27. */
class ContextIntegrationTest extends ApiIntegrationTestBase {

    private UUID createContext(Session s, String name) throws Exception {
        JsonNode body = read(postJson(s, "/api/v1/contexts", """
                {"name":"%s"}""".formatted(name)).andExpect(status().isCreated()));
        return UUID.fromString(body.get("id").asText());
    }

    @Test
    void namesGetAnAtSignAndAreListedAlphabetically() throws Exception {
        Session s = signUp();   // Contexts do not need a Mission Statement
        postJson(s, "/api/v1/contexts", """
                {"name":"  work "}""")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("@work"));
        createContext(s, "@home");
        createContext(s, "phone");

        JsonNode list = read(getJson(s, "/api/v1/contexts").andExpect(status().isOk()));
        assertThat(list).extracting(n -> n.get("name").asText()).containsExactly("@home", "@phone", "@work");
    }

    @Test
    void duplicateNamesAreRejectedIgnoringCase() throws Exception {
        Session s = signUp();
        UUID home = createContext(s, "home");
        UUID work = createContext(s, "work");

        postJson(s, "/api/v1/contexts", """
                {"name":"@HOME"}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.fieldErrors.name").exists());
        putJson(s, "/api/v1/contexts/" + work, """
                {"name":"Home"}""").andExpect(status().isConflict());
        // Changing only the case of its own name is fine.
        putJson(s, "/api/v1/contexts/" + home, """
                {"name":"Home"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("@Home"));
    }

    @Test
    void emptyOrTooLongNamesAreRejected() throws Exception {
        Session s = signUp();
        postJson(s, "/api/v1/contexts", """
                {"name":"@"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists());
        postJson(s, "/api/v1/contexts", """
                {"name":"@ x"}""").andExpect(status().isBadRequest());
        postJson(s, "/api/v1/contexts", """
                {"name":"%s"}""".formatted("x".repeat(50)))   // 51 characters with the "@"
                .andExpect(status().isBadRequest());
        postJson(s, "/api/v1/contexts", """
                {"name":"%s"}""".formatted("x".repeat(49))).andExpect(status().isCreated());
    }

    @Test
    void removingAContextUntagsTasksButKeepsThem() throws Exception {   // FR-28
        Session s = signUpWithMission();
        UUID home = createContext(s, "home");
        UUID task = insertTask(s, null, TaskStatus.NOT_STARTED, false, home);
        assertThat(jdbc.queryForObject("select count(*) from task_contexts where task_id = ?", Long.class, task))
                .isEqualTo(1);

        deleteJson(s, "/api/v1/contexts/" + home).andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("select count(*) from task_contexts where task_id = ?", Long.class, task))
                .isZero();
        assertThat(jdbc.queryForObject("select deleted_at is null from tasks where id = ?", Boolean.class, task))
                .isTrue();
        getJson(s, "/api/v1/contexts/" + home).andExpect(status().isNotFound());
        assertThat(read(getJson(s, "/api/v1/contexts"))).isEmpty();
        // The name is free again after removal.
        createContext(s, "home");
    }

    @Test
    void resendingTheSameClientIdUpdatesInsteadOfDuplicating() throws Exception {   // NFR-7
        Session s = signUp();
        UUID id = UUID.randomUUID();
        postJson(s, "/api/v1/contexts", """
                {"id":"%s","name":"errands"}""".formatted(id)).andExpect(status().isCreated());
        postJson(s, "/api/v1/contexts", """
                {"id":"%s","name":"errands"}""".formatted(id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id.toString()));
        assertThat(read(getJson(s, "/api/v1/contexts"))).hasSize(1);
    }

    @Test
    void anotherUsersContextsAreInvisible() throws Exception {   // NFR-27
        Session owner = signUp();
        Session other = signUp();
        UUID home = createContext(owner, "home");

        getJson(other, "/api/v1/contexts/" + home).andExpect(status().isNotFound());
        putJson(other, "/api/v1/contexts/" + home, """
                {"name":"mine"}""").andExpect(status().isNotFound());
        deleteJson(other, "/api/v1/contexts/" + home).andExpect(status().isNotFound());
        // Same name for a different User is allowed.
        createContext(other, "home");
        assertThat(read(getJson(owner, "/api/v1/contexts"))).hasSize(1);
    }

    @Test
    void endpointsRequireSignIn() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/contexts"))
                .andExpect(status().isUnauthorized());
    }
}
