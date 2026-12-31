package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.gtu.sptm.IntegrationTestBase;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.persistence.ContextRepository;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** HTTP helpers for endpoint tests: a fresh User per test, JSON requests with a bearer token. */
@AutoConfigureMockMvc
abstract class ApiIntegrationTestBase extends IntegrationTestBase {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired UserRepository userRepository;
    @Autowired MissionStatementRepository missionRepository;
    @Autowired SubMissionRepository subMissionRepository;
    @Autowired ContextRepository contextRepository;
    @Autowired TaskRepository taskRepository;

    /** A signed-in User. */
    record Session(UUID userId, String bearer) {
    }

    static String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    Session signUp() throws Exception {
        String body = """
                {"name":"Ayse","email":"%s","password":"secret123!","acceptPrivacyPolicy":true}
                """.formatted(uniqueEmail());
        JsonNode auth = read(mvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated()));
        return new Session(UUID.fromString(auth.at("/user/id").asText()),
                "Bearer " + auth.get("accessToken").asText());
    }

    /** Signs up and defines a Mission Statement, the precondition of most use cases. */
    Session signUpWithMission() throws Exception {
        Session s = signUp();
        putJson(s, "/api/v1/mission", """
                {"text":"To live with integrity"}""").andExpect(status().isCreated());
        return s;
    }

    ResultActions getJson(Session s, String url) throws Exception {
        return mvc.perform(get(url).header("Authorization", s.bearer()));
    }

    ResultActions postJson(Session s, String url, String body) throws Exception {
        return mvc.perform(post(url).header("Authorization", s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions putJson(Session s, String url, String body) throws Exception {
        return mvc.perform(put(url).header("Authorization", s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions patchJson(Session s, String url, String body) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(url)
                .header("Authorization", s.bearer())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    ResultActions deleteJson(Session s, String url) throws Exception {
        return mvc.perform(delete(url).header("Authorization", s.bearer()));
    }

    JsonNode read(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    UUID createSubMission(Session s, String title, UUID parentId) throws Exception {
        String parent = parentId == null ? "null" : "\"" + parentId + "\"";
        JsonNode body = read(postJson(s, "/api/v1/sub-missions", """
                {"title":"%s","parentId":%s}""".formatted(title, parent))
                .andExpect(status().isCreated()));
        return UUID.fromString(body.get("id").asText());
    }

    /** Creates a Task over HTTP from a JSON body and returns the response. */
    JsonNode createTask(Session s, String body) throws Exception {
        return read(postJson(s, "/api/v1/tasks", body).andExpect(status().isCreated()));
    }

    UUID createTaskId(Session s, String title) throws Exception {
        return UUID.fromString(createTask(s, """
                {"title":"%s"}""".formatted(title)).get("id").asText());
    }

    UUID createContextId(Session s, String name) throws Exception {
        JsonNode body = read(postJson(s, "/api/v1/contexts", """
                {"name":"%s"}""".formatted(name)).andExpect(status().isCreated()));
        return UUID.fromString(body.get("id").asText());
    }

    /**
     * Inserts a Task directly, bypassing the API; handy to set up many states at once.
     *
     * @param subMissionId null links the Task to the Mission Statement only
     */
    UUID insertTask(Session s, UUID subMissionId, TaskStatus status, boolean archived, UUID... contextIds) {
        return tx.execute(st -> {
            Task task = new Task(userRepository.getReferenceById(s.userId()),
                    missionRepository.findByUserIdAndDeletedAtIsNull(s.userId()).orElseThrow(), "task");
            if (subMissionId != null) {
                task.setSubMission(subMissionRepository.getReferenceById(subMissionId));
            }
            task.changeStatus(status);
            if (archived) {
                task.archive();
            }
            for (UUID contextId : contextIds) {
                task.getContexts().add(contextRepository.getReferenceById(contextId));
            }
            return taskRepository.save(task).getId();
        });
    }
}
