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

/** Device synchronization and export over HTTP: FR-50 .. FR-52, NFR-7. */
class DeviceSyncIntegrationTest extends ApiIntegrationTestBase {

    private JsonNode push(Session s, String... changes) throws Exception {
        return read(postJson(s, "/api/v1/sync", "{\"changes\":[" + String.join(",", changes) + "]}").andExpect(status().isOk())).get("results");
    }

    private JsonNode pull(Session s, long since) throws Exception {
        return read(getJson(s, "/api/v1/sync?since=" + since).andExpect(status().isOk()));
    }

    private static String upsert(String type, Object id, Integer baseVersion, String data, String base) {
        return "{\"type\":\"%s\",\"id\":\"%s\",\"op\":\"UPSERT\",\"baseVersion\":%s,\"data\":%s,\"base\":%s}".formatted(type, id, baseVersion, data, base);
    }

    private static String delete(String type, Object id, Integer baseVersion) {
        return "{\"type\":\"%s\",\"id\":\"%s\",\"op\":\"DELETE\",\"baseVersion\":%s}".formatted(type, id, baseVersion);
    }

    private static String statuses(JsonNode results) {
        // Only the results themselves: "server" may contain a status of its own.
        return java.util.stream.StreamSupport.stream(results.spliterator(), false).map(r -> r.get("status").asText())
                .collect(java.util.stream.Collectors.joining(","));
    }

    @Test
    void anOutboxWithEveryTypeIsAppliedOnceAndPulledByTheOtherDevice() throws Exception {   // FR-50, FR-51, NFR-7
        Session s = signUp();
        UUID sub = UUID.randomUUID(), ctx = UUID.randomUUID(), task = UUID.randomUUID(), child = UUID.randomUUID();
        UUID item = UUID.randomUUID(), rem = UUID.randomUUID(), time = UUID.randomUUID(), app = UUID.randomUUID();
        String[] outbox = {
                upsert("MISSION", UUID.randomUUID(), null, "{\"text\":\"Offline mission\"}", null),
                upsert("SUB_MISSION", sub, null, "{\"title\":\"Health\"}", null),
                upsert("CONTEXT", ctx, null, "{\"name\":\"home\"}", null),
                upsert("TASK", task, null, """
                        {"title":"Run","subMissionId":"%s","contextIds":["%s"],"status":"COMPLETED","checklist":[{"id":"%s","text":"shoes","done":true}]}"""
                        .formatted(sub, ctx, UUID.randomUUID()), null),
                upsert("TASK", child, null, "{\"title\":\"old\",\"parentId\":\"%s\",\"archived\":true}".formatted(task), null),
                upsert("INBOX_ITEM", item, null, "{\"content\":\"Run\",\"outcome\":\"TASK\",\"resultingTaskId\":\"%s\"}".formatted(task), null),
                upsert("REMINDER", rem, null, "{\"taskId\":\"%s\",\"remindAt\":\"2099-01-01T00:00:00Z\"}".formatted(task), null),
                upsert("TIME_ENTRY", time, null, "{\"taskId\":\"%s\",\"startedAt\":\"2026-01-01T10:00:00Z\",\"minutes\":30}".formatted(task), null),
                upsert("APPOINTMENT", app, null, "{\"title\":\"Dentist\",\"startAt\":\"2026-05-01T10:00:00Z\",\"endAt\":\"2026-05-01T11:00:00Z\"}", null)};
        assertThat(statuses(push(s, outbox))).isEqualTo("APPLIED,".repeat(8) + "APPLIED");
        long cursor = pull(s, 0).get("cursor").asLong();
        assertThat(statuses(push(s, outbox))).as("sent again after a lost answer").isEqualTo("APPLIED,".repeat(8) + "APPLIED");
        assertThat(pull(s, cursor).get("changes")).as("the repetition changed nothing").isEmpty();

        JsonNode all = pull(s, 0);
        assertThat(all.get("changes").findValuesAsText("type")).contains("MISSION", "SUB_MISSION", "CONTEXT", "TASK",
                "REMINDER", "INBOX_ITEM", "TIME_ENTRY", "APPOINTMENT", "ACHIEVEMENT");   // FR-45 also for offline completion
        getJson(s, "/api/v1/tasks/" + task).andExpect(jsonPath("$.checklist[0].text").value("shoes")).andExpect(jsonPath("$.contexts[0].name").value("@home"));
        getJson(s, "/api/v1/tasks/" + child).andExpect(jsonPath("$.archived").value(true));
        getJson(s, "/api/v1/dashboard").andExpect(jsonPath("$.inboxCount").value(0));
        assertThat(pull(signUp(), 0).get("changes")).isEmpty();   // NFR-27
    }

    @Test
    void differentFieldsAreMergedAndTheSameFieldIsAConflict() throws Exception {   // SDD 3.6.3
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "title");
        patchJson(s, "/api/v1/tasks/" + task, "{\"location\":\"Library\"}").andExpect(jsonPath("$.version").value(1));   // the laptop

        JsonNode merged = push(s, upsert("TASK", task, 0, "{\"title\":\"new title\"}", "{\"title\":\"title\"}")).get(0);
        assertThat(merged.get("status").asText()).isEqualTo("MERGED");
        assertThat(merged.get("version").asInt()).isEqualTo(2);
        getJson(s, "/api/v1/tasks/" + task).andExpect(jsonPath("$.title").value("new title")).andExpect(jsonPath("$.location").value("Library"));

        JsonNode conflict = push(s, upsert("TASK", task, 0, "{\"location\":\"Home\"}", "{\"location\":null}")).get(0);
        assertThat(conflict.get("status").asText()).isEqualTo("CONFLICT");
        assertThat(conflict.at("/conflictingFields/0").asText()).isEqualTo("location");
        assertThat(conflict.at("/server/location").asText()).isEqualTo("Library");
        // Without the base values a newer version cannot be merged.
        assertThat(statuses(push(s, upsert("TASK", task, 0, "{\"title\":\"other\"}", null)))).isEqualTo("CONFLICT");
        // The User keeps the device's version: sent again on top of the server's version.
        assertThat(statuses(push(s, upsert("TASK", task, 2, "{\"location\":\"Home\"}", null)))).isEqualTo("APPLIED");
        assertThat(statuses(push(s, upsert("TASK", task, 3, "{\"location\":null}", null)))).isEqualTo("APPLIED");
        getJson(s, "/api/v1/tasks/" + task).andExpect(jsonPath("$.location").doesNotExist()).andExpect(jsonPath("$.quadrantOverridden").value(false));
    }

    @Test
    void removalsReachOtherDevicesAndRespectNewerEdits() throws Exception {   // FR-51
        Session s = signUpWithMission();
        UUID task = createTaskId(s, "a");
        UUID kept = createTaskId(s, "b");
        patchJson(s, "/api/v1/tasks/" + kept, "{\"title\":\"b2\"}").andExpect(status().isOk());
        long cursor = pull(s, 0).get("cursor").asLong();
        assertThat(statuses(push(s, delete("TASK", task, 0), delete("TASK", task, 0), delete("TASK", UUID.randomUUID(), null), delete("TASK", kept, 0))))
                .isEqualTo("APPLIED,APPLIED,APPLIED,CONFLICT");
        JsonNode changes = pull(s, cursor).get("changes");
        assertThat(changes).hasSize(1);
        assertThat(changes.at("/0/deleted").asBoolean()).isTrue();
        assertThat(changes.get(0).has("data")).isFalse();
        JsonNode edited = push(s, upsert("TASK", task, 0, "{\"title\":\"zombie\"}", null)).get(0);
        assertThat(edited.get("status").asText()).isEqualTo("CONFLICT");
        assertThat(edited.get("serverDeleted").asBoolean()).isTrue();
    }

    @Test
    void aRefusedChangeDoesNotStopTheOthers() throws Exception {
        Session s = signUpWithMission();
        UUID foreign = createTaskId(signUpWithMission(), "foreign");
        JsonNode r = push(s,
                upsert("TASK", UUID.randomUUID(), null, "{\"title\":\" \"}", null),
                upsert("TASK", UUID.randomUUID(), null, "{\"title\":\"x\",\"dueAt\":\"tomorrow\"}", null),
                upsert("TASK", foreign, null, "{\"title\":\"mine now\"}", null),
                upsert("ACHIEVEMENT", UUID.randomUUID(), null, "{}", null),
                delete("MISSION", UUID.randomUUID(), null),
                upsert("REMINDER", UUID.randomUUID(), null, "{}", null),
                upsert("INBOX_ITEM", UUID.randomUUID(), null, "{\"content\":\"x\",\"outcome\":\"LATER\"}", null),
                upsert("CONTEXT", UUID.randomUUID(), null, "{\"name\":\"work\"}", null));
        assertThat(statuses(r)).isEqualTo("REJECTED,".repeat(7) + "APPLIED");
        assertThat(r.at("/0/fieldErrors/title").asText()).isNotBlank();
        assertThat(r.at("/2/code").asText()).isEqualTo("CONFLICT");
        assertThat(read(getJson(s, "/api/v1/tasks"))).isEmpty();
        postJson(s, "/api/v1/sync", "{\"changes\":[{\"type\":\"TASK\"}]}").andExpect(status().isBadRequest());
    }

    @Test
    void checklistAndContextChangesTouchTheTask() throws Exception {   // SDD 3.6.3
        Session s = signUpWithMission();
        UUID context = createContextId(s, "work");
        UUID task = UUID.fromString(createTask(s, "{\"title\":\"t\",\"contextIds\":[\"%s\"]}".formatted(context)).get("id").asText());
        long cursor = pull(s, 0).get("cursor").asLong();
        postJson(s, "/api/v1/tasks/" + task + "/checklist", "{\"text\":\"step\"}").andExpect(status().isCreated());
        JsonNode first = pull(s, cursor);
        assertThat(first.at("/changes/0/data/checklist/0/text").asText()).isEqualTo("step");
        assertThat(first.at("/changes/0/data/version").asInt()).isEqualTo(1);
        deleteJson(s, "/api/v1/contexts/" + context).andExpect(status().isNoContent());
        assertThat(pull(s, first.get("cursor").asLong()).get("changes").findValuesAsText("type")).containsExactlyInAnyOrder("TASK", "CONTEXT");
    }

    @Test
    void theFeedIsPaged() throws Exception {
        Session s = signUpWithMission();
        for (int i = 0; i < 5; i++) {
            createTaskId(s, "t" + i);
        }
        long cursor = 0;
        int seen = 0;
        boolean more = true;
        while (more) {
            JsonNode page = read(getJson(s, "/api/v1/sync?limit=2&since=" + cursor).andExpect(status().isOk()));
            seen += page.get("changes").size();
            cursor = page.get("cursor").asLong();
            more = page.get("hasMore").asBoolean();
        }
        assertThat(seen).isEqualTo(6);
        getJson(s, "/api/v1/sync?limit=0").andExpect(status().isBadRequest());
        getJson(s, "/api/v1/sync?since=-1").andExpect(status().isBadRequest());
    }

    @Test
    void aSlowTransactionIsNeverSkippedByTheCursor() throws Exception {   // SDD 3.6.3, migration V3
        Session s = signUpWithMission();
        UUID slow = createTaskId(s, "slow");
        UUID fast = createTaskId(s, "fast");
        var locked = new java.util.concurrent.CountDownLatch(1);
        var mayCommit = new java.util.concurrent.CountDownLatch(1);
        Thread first = Thread.startVirtualThread(() -> tx.executeWithoutResult(st -> {
            jdbc.update("update tasks set next_action = true where id = ?", slow);
            locked.countDown();
            try {
                mayCommit.await();
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }));
        locked.await();
        Thread second = Thread.startVirtualThread(() -> jdbc.update("update tasks set next_action = true where id = ?", fast));
        second.join(java.time.Duration.ofMillis(500));
        assertThat(second.isAlive()).as("the second write waits for the first commit").isTrue();
        mayCommit.countDown();
        first.join();
        second.join();
        assertThat(jdbc.queryForObject("select (select sync_seq from tasks where id = ?) < (select sync_seq from tasks where id = ?)",
                Boolean.class, slow, fast)).isTrue();
    }

    @Test
    void parallelRetriesOfOneChangeCreateOneTask() throws Exception {   // NFR-7
        Session s = signUpWithMission();
        String change = upsert("TASK", UUID.randomUUID(), null, "{\"title\":\"once\"}", null);
        var results = new java.util.concurrent.ConcurrentLinkedQueue<String>();
        Thread[] threads = new Thread[6];
        for (int i = 0; i < threads.length; i++) {
            threads[i] = new Thread(() -> {
                try {
                    results.add(statuses(push(s, change)));
                } catch (Exception e) {
                    results.add(e.toString());
                }
            });
            threads[i].start();
        }
        for (Thread t : threads) {
            t.join();
        }
        assertThat(results).hasSize(6).allMatch("APPLIED"::equals);
        assertThat(read(getJson(s, "/api/v1/tasks"))).hasSize(1);
    }

    @Test
    void theEventStreamOpensForSignedInUsersOnly() throws Exception {
        mvc.perform(get("/api/v1/sync/events")).andExpect(status().isUnauthorized());
        getJson(signUp(), "/api/v1/sync/events").andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.request().asyncStarted());
    }

    @Test
    void exportContainsTheUsersData() throws Exception {   // FR-52
        Session s = signUpWithMission();
        putJson(s, "/api/v1/mission", "{\"text\":\"Second\"}").andExpect(status().isOk());
        createTask(s, "{\"title\":\"=SUM(1), \\\"quoted\\\"\",\"status\":\"COMPLETED\"}");
        JsonNode doc = read(getJson(s, "/api/v1/export").andExpect(status().isOk()));
        assertThat(doc.get("missionVersions")).hasSize(2);
        assertThat(doc.get("tasks")).hasSize(1);
        assertThat(doc.get("achievements")).hasSize(1);

        byte[] zip = getJson(s, "/api/v1/export?format=csv").andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        var files = new java.util.HashMap<String, String>();
        try (var in = new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(zip))) {
            for (var e = in.getNextEntry(); e != null; e = in.getNextEntry()) {
                files.put(e.getName(), new String(in.readAllBytes(), "UTF-8"));
            }
        }
        assertThat(files).containsOnlyKeys("tasks.csv", "mission-versions.csv", "achievements.csv");
        assertThat(files.get("tasks.csv")).contains("\"'=SUM(1), \"\"quoted\"\"\"");
        assertThat(files.get("mission-versions.csv").lines()).hasSize(3);
        getJson(s, "/api/v1/export?format=xml").andExpect(status().isBadRequest());
        getJson(signUp(), "/api/v1/export?format=csv").andExpect(status().isOk());
    }
}
