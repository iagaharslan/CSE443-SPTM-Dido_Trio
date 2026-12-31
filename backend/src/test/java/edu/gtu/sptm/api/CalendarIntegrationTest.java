package edu.gtu.sptm.api;

import edu.gtu.sptm.CalendarStub;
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

/** UC-13 and UC-14 against a local server that behaves like the providers: FR-36 .. FR-40, NFR-7, NFR-21, NFR-26. */
class CalendarIntegrationTest extends ApiIntegrationTestBase {

    private static final Instant START = Instant.now().plus(2, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS);

    @Autowired edu.gtu.sptm.application.calendar.CalendarSyncService service;

    private String account;

    private CalendarStub.Calendar connect(Session s, String provider) throws Exception {
        String code = "code-" + UUID.randomUUID();
        CalendarStub.Calendar calendar = CalendarStub.open(code);
        account = read(postJson(s, "/api/v1/calendar/accounts", """
                {"provider":"%s","authCode":"%s","codeVerifier":"v","redirectUri":"http://localhost/cb"}"""
                .formatted(provider, code)).andExpect(status().isCreated())).get("id").asText();
        return calendar;
    }

    private JsonNode sync(Session s) throws Exception {
        return read(postJson(s, "/api/v1/calendar/accounts/" + account + "/sync", "").andExpect(status().isOk()));
    }

    private JsonNode appointments(Session s) throws Exception {
        return read(getJson(s, "/api/v1/appointments?from=%s&to=%s".formatted(START.minus(5, ChronoUnit.DAYS),
                START.plus(20, ChronoUnit.DAYS))).andExpect(status().isOk()));
    }

    private static String google(String title, Instant start) {
        return """
                {"status":"confirmed","summary":"%s","start":{"dateTime":"%s"},"end":{"dateTime":"%s"}}"""
                .formatted(title, start, start.plusSeconds(3600));
    }

    private static String body(String title, Instant start, String more) {
        return "{\"title\":\"%s\",\"startAt\":\"%s\",\"endAt\":\"%s\"%s}".formatted(title, start, start.plusSeconds(3600), more);
    }

    @Test
    void connectingStoresEncryptedTokensAndNeverShowsThem() throws Exception {   // FR-36, NFR-26, NFR-28
        Session s = signUp();
        connect(s, "GOOGLE");
        String list = getJson(s, "/api/v1/calendar/accounts").andExpect(jsonPath("$[0].accountEmail").value(org.hamcrest.Matchers.endsWith("@gmail.com")))
                .andReturn().getResponse().getContentAsString();
        assertThat(list).doesNotContain("oken");
        assertThat(jdbc.queryForObject("select refresh_token_enc from calendar_accounts where id = ?::uuid", String.class, account)).startsWith("enc:v1:");
        getJson(s, "/api/v1/calendar/providers").andExpect(jsonPath("$[0].available").value(true))
                .andExpect(jsonPath("$[0].scopes.length()").value(1)).andExpect(jsonPath("$[2].available").value(false));
        String request = "{\"provider\":\"%s\",\"authCode\":\"bad\",\"codeVerifier\":\"v\",\"redirectUri\":\"http://localhost/cb\"}";
        postJson(s, "/api/v1/calendar/accounts", request.formatted("GOOGLE")).andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.authCode").exists());
        postJson(s, "/api/v1/calendar/accounts", request.formatted("APPLE")).andExpect(status().isUnprocessableEntity());
        postJson(signUp(), "/api/v1/calendar/accounts/" + account + "/sync", "").andExpect(status().isNotFound());   // NFR-27
    }

    @Test
    void changesTravelInBothDirectionsWithoutDuplicates() throws Exception {   // FR-37, NFR-7
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        for (String id : new String[]{"a", "b", "c"}) {   // more than one page
            calendar.put(id, google("Meeting " + id, START));
        }
        calendar.put("d", "{\"summary\":\"Holiday\",\"start\":{\"date\":\"%s\"},\"end\":{\"date\":\"%s\"}}".formatted(
                LocalDate.now().plusDays(3), LocalDate.now().plusDays(4)));
        assertThat(sync(s).get("created").asInt()).isEqualTo(4);
        assertThat(sync(s).get("created").asInt()).isZero();
        assertThat(appointments(s)).hasSize(4);

        String created = read(postJson(s, "/api/v1/appointments", body("From SPTM", START, ",\"calendarAccountId\":\"" + account + "\""))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.pendingSync").value(true))).get("id").asText();
        assertThat(sync(s).get("pushed").asInt()).isEqualTo(1);
        assertThat(calendar.events).hasSize(5);
        JsonNode again = sync(s);   // our own change comes back and is recognized
        assertThat(again.get("updated").asInt() + again.get("created").asInt() + again.get("pushed").asInt()).isZero();

        putJson(s, "/api/v1/appointments/" + created, body("Renamed", START, "")).andExpect(status().isOk());
        sync(s);
        String externalId = created(calendar, "Renamed");
        deleteJson(s, "/api/v1/appointments/" + created).andExpect(status().isNoContent());
        sync(s);
        assertThat(calendar.events.get(externalId).get("status").asText()).isEqualTo("cancelled");

        calendar.put("a", google("Moved", START.plusSeconds(7200)));
        calendar.put("b", "{\"status\":\"cancelled\"}");
        JsonNode result = sync(s);
        assertThat(result.get("updated").asInt()).isEqualTo(1);
        assertThat(result.get("removed").asInt()).isEqualTo(1);
        assertThat(appointments(s).findValuesAsText("title")).containsExactlyInAnyOrder("Meeting c", "Moved", "Holiday");
    }

    private static String created(CalendarStub.Calendar calendar, String title) {
        return calendar.events.values().stream().filter(e -> e.path("summary").asText().equals(title))
                .findFirst().orElseThrow().get("id").asText();
    }

    @Test
    void aLostAnswerDoesNotCreateASecondEvent() throws Exception {   // NFR-7
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        postJson(s, "/api/v1/appointments", body("Once", START, ",\"calendarAccountId\":\"" + account + "\"")).andExpect(status().isCreated());
        calendar.loseNextCreateAnswer = true;
        postJson(s, "/api/v1/calendar/accounts/" + account + "/sync", "").andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"));
        getJson(s, "/api/v1/calendar/accounts").andExpect(jsonPath("$[0].lastError").value("UNAVAILABLE"));
        sync(s);
        sync(s);
        assertThat(calendar.events).hasSize(1);
        assertThat(appointments(s)).hasSize(1);
        assertThat(appointments(s).at("/0/pendingSync").asBoolean()).isFalse();
        getJson(s, "/api/v1/calendar/accounts").andExpect(jsonPath("$[0].lastError").doesNotExist());
    }

    @Test
    void theUserChoosesWhenBothSidesChanged() throws Exception {   // FR-39
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        for (String id : new String[]{"keep-remote", "keep-local", "gone"}) {
            calendar.put(id, google(id, START));
        }
        sync(s);
        for (JsonNode a : appointments(s)) {
            putJson(s, "/api/v1/appointments/" + a.get("id").asText(), body(a.get("title").asText(), START.plusSeconds(1800), ""))
                    .andExpect(status().isOk());
        }
        calendar.put("keep-remote", google("keep-remote", START.plusSeconds(5400)));
        calendar.put("keep-local", google("keep-local", START.plusSeconds(5400)));
        calendar.put("gone", "{\"status\":\"cancelled\"}");
        JsonNode result = sync(s);
        assertThat(result.get("conflicts").asInt()).isEqualTo(3);
        assertThat(result.get("pushed").asInt()).isZero();   // nothing is overwritten
        assertThat(jdbc.queryForList("select conflict_remote from appointments where user_id = ?", String.class, s.userId()))
                .allMatch(c -> c.startsWith("enc:v1:"));   // NFR-26

        JsonNode conflicts = read(getJson(s, "/api/v1/appointments/conflicts"));
        assertThat(conflicts).hasSize(3);
        for (JsonNode c : conflicts) {
            String id = c.at("/local/id").asText();
            String title = c.at("/local/title").asText();
            putJson(s, "/api/v1/appointments/" + id, body("x", START, "")).andExpect(status().isConflict());
            if (title.equals("keep-remote")) {
                assertThat(Instant.parse(c.at("/remote/startAt").asText())).isEqualTo(START.plusSeconds(5400));
                postJson(s, "/api/v1/appointments/" + id + "/resolve", "{\"keep\":\"REMOTE\"}").andExpect(status().isOk())
                        .andExpect(jsonPath("$.startAt").value(START.plusSeconds(5400).toString()));
                postJson(s, "/api/v1/appointments/" + id + "/resolve", "{\"keep\":\"REMOTE\"}").andExpect(status().isConflict());
            } else {   // also the one that was deleted in Google: it is created again
                assertThat(c.at("/remote/removed").asBoolean()).isEqualTo(title.equals("gone"));
                postJson(s, "/api/v1/appointments/" + id + "/resolve", "{\"keep\":\"LOCAL\"}").andExpect(status().isOk());
            }
        }
        assertThat(sync(s).get("pushed").asInt()).isEqualTo(2);
        assertThat(calendar.events.get("keep-local").at("/start/dateTime").asText()).isEqualTo(START.plusSeconds(1800).toString());
        assertThat(calendar.events).hasSize(4);
        assertThat(sync(s).get("conflicts").asInt()).isZero();
        assertThat(appointments(s)).hasSize(3);
    }

    @Test
    void anExpiredCursorLeadsToAFullComparison() throws Exception {
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        calendar.put("a", google("stays", START));
        calendar.put("b", google("goes", START));
        sync(s);
        calendar.put("b", "{\"status\":\"cancelled\"}");
        calendar.expireCursors = true;   // the deletion is never reported as a change
        JsonNode result = sync(s);
        assertThat(result.get("removed").asInt()).isEqualTo(1);
        assertThat(result.get("created").asInt()).isZero();
        assertThat(appointments(s).findValuesAsText("title")).containsExactly("stays");
    }

    @Test
    void tokensAreRenewedAndARevokedAccountIsSwitchedOff() throws Exception {
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        jdbc.update("update calendar_accounts set token_expires_at = now() where id = ?::uuid", account);
        sync(s);
        assertThat(calendar.refreshes).isEqualTo(1);

        calendar.failWith = 401;
        calendar.refuseRefresh = true;
        postJson(s, "/api/v1/calendar/accounts/" + account + "/sync", "").andExpect(status().isUnprocessableEntity());
        getJson(s, "/api/v1/calendar/accounts").andExpect(jsonPath("$[0].lastError").value("AUTH_REVOKED"))
                .andExpect(jsonPath("$[0].syncEnabled").value(false));
        patchJson(s, "/api/v1/calendar/accounts/" + account, "{\"syncEnabled\":true}").andExpect(status().isUnprocessableEntity());
        service.synchronizeAll();   // must not fail because of one account
    }

    @Test
    void dueDatesAreExportedUpdatedAndRemoved() throws Exception {   // FR-38
        Session s = signUpWithMission();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        UUID task = UUID.fromString(createTask(s, "{\"title\":\"Submit RAD\",\"dueAt\":\"%s\"}".formatted(START)).get("id").asText());
        createTaskId(s, "no date");
        assertThat(sync(s).get("deadlines").asInt()).isZero();   // off by default
        patchJson(s, "/api/v1/calendar/accounts/" + account, "{\"deadlineExportEnabled\":true}").andExpect(status().isOk());
        assertThat(sync(s).get("deadlines").asInt()).isEqualTo(1);
        assertThat(sync(s).get("deadlines").asInt()).isZero();
        assertThat(calendar.events.values().iterator().next().at("/end/dateTime").asText()).isEqualTo(START.toString());
        assertThat(appointments(s)).isEmpty();   // not imported back as an Appointment

        patchJson(s, "/api/v1/tasks/" + task, "{\"title\":\"Submit SDD\"}").andExpect(status().isOk());
        sync(s);
        String id = created(calendar, "Submit SDD");
        for (String[] step : new String[][]{{"COMPLETED", "cancelled"}, {"IN_PROGRESS", "confirmed"}}) {
            patchJson(s, "/api/v1/tasks/" + task, "{\"status\":\"%s\"}".formatted(step[0])).andExpect(status().isOk());
            sync(s);
            assertThat(calendar.events.get(id).get("status").asText()).isEqualTo(step[1]);
        }
        patchJson(s, "/api/v1/calendar/accounts/" + account, "{\"deadlineExportEnabled\":false}").andExpect(status().isOk());
        sync(s);
        assertThat(calendar.events.get(id).get("status").asText()).isEqualTo("cancelled");
        assertThat(calendar.events).hasSize(1);
    }

    @Test
    void outlookSpeaksItsOwnFormat() throws Exception {   // FR-36, FR-37, NFR-12
        Session s = signUpWithMission();
        CalendarStub.Calendar calendar = connect(s, "OUTLOOK");
        String utc = START.toString().replace("Z", ".0000000");
        String end = START.plusSeconds(3600).toString().replace("Z", ".0000000");
        String times = "\"start\":{\"dateTime\":\"%s\",\"timeZone\":\"UTC\"},\"end\":{\"dateTime\":\"%s\",\"timeZone\":\"UTC\"}".formatted(utc, end);
        calendar.put("master", "{\"type\":\"seriesMaster\",\"subject\":\"Weekly\",\"body\":{\"content\":\"Room 5\"}," + times + "}");
        calendar.put("occurrence", "{\"type\":\"occurrence\",\"seriesMasterId\":\"master\"," + times + "}");
        assertThat(sync(s).get("created").asInt()).isEqualTo(1);
        JsonNode a = appointments(s).get(0);
        assertThat(a.get("title").asText()).isEqualTo("Weekly");
        assertThat(a.get("description").asText()).isEqualTo("Room 5");
        assertThat(Instant.parse(a.get("startAt").asText())).isEqualTo(START);

        String id = read(postJson(s, "/api/v1/appointments", body("Mine", START, ",\"calendarAccountId\":\"" + account + "\""))).get("id").asText();
        patchJson(s, "/api/v1/calendar/accounts/" + account, "{\"deadlineExportEnabled\":true}").andExpect(status().isOk());
        createTask(s, "{\"title\":\"Deadline\",\"dueAt\":\"%s\"}".formatted(START));
        JsonNode result = sync(s);
        assertThat(result.get("pushed").asInt()).isEqualTo(1);
        assertThat(result.get("deadlines").asInt()).isEqualTo(1);
        assertThat(sync(s).get("created").asInt()).isZero();
        putJson(s, "/api/v1/appointments/" + id, body("Mine 2", START, ",\"description\":\"new\"")).andExpect(status().isOk());
        sync(s);
        assertThat(calendar.events.values().stream().filter(e -> e.path("subject").asText().equals("Mine 2")
                && e.at("/body/content").asText().equals("new"))).hasSize(1);
        deleteJson(s, "/api/v1/appointments/" + id).andExpect(status().isNoContent());
        sync(s);
        assertThat(appointments(s)).hasSize(1);
    }

    @Test
    void disconnectingRemovesImportedAppointmentsOnly() throws Exception {
        Session s = signUp();
        CalendarStub.Calendar calendar = connect(s, "GOOGLE");
        calendar.put("a", google("imported", START));
        sync(s);
        postJson(s, "/api/v1/appointments", body("never sent", START, ",\"calendarAccountId\":\"" + account + "\"")).andExpect(status().isCreated());
        deleteJson(s, "/api/v1/calendar/accounts/" + account).andExpect(status().isNoContent());
        assertThat(appointments(s).findValuesAsText("title")).containsExactly("never sent");
        assertThat(read(getJson(s, "/api/v1/calendar/accounts"))).isEmpty();
        assertThat(calendar.events.get("a").get("status").asText()).isEqualTo("confirmed");
    }

    @Test
    void followUpTaskKeepsTheLink() throws Exception {   // FR-40
        Session s = signUpWithMission();
        String id = read(postJson(s, "/api/v1/appointments", body("RAD review", START, ""))).get("id").asText();
        postJson(s, "/api/v1/appointments/" + id + "/follow-up-task", "").andExpect(status().isCreated())
                .andExpect(jsonPath("$.title").value("Follow-up: RAD review"))
                .andExpect(jsonPath("$.dueAt").value(START.plusSeconds(3600).toString()))
                .andExpect(jsonPath("$.followUpOfId").value(id));
        postJson(s, "/api/v1/appointments/" + id + "/follow-up-task", "{\"title\":\"Fix diagram\"}")
                .andExpect(jsonPath("$.title").value("Fix diagram"));
        postJson(signUpWithMission(), "/api/v1/appointments/" + id + "/follow-up-task", "").andExpect(status().isNotFound());
    }

    @Test
    void appointmentRules() throws Exception {
        Session s = signUp();
        String id = UUID.randomUUID().toString();
        String withId = body("A", START, ",\"id\":\"" + id + "\"");
        postJson(s, "/api/v1/appointments", withId).andExpect(status().isCreated());
        postJson(s, "/api/v1/appointments", withId).andExpect(status().isOk());   // NFR-7
        getJson(s, "/api/v1/appointments/" + id).andExpect(jsonPath("$.title").value("A"));
        getJson(signUp(), "/api/v1/appointments/" + id).andExpect(status().isNotFound());
        putJson(s, "/api/v1/appointments/" + id, body("A", START, ",\"version\":77")).andExpect(status().isConflict());
        postJson(s, "/api/v1/appointments", "{\"title\":\"x\",\"startAt\":\"%s\",\"endAt\":\"%s\"}".formatted(START, START.minusSeconds(1)))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.fieldErrors.endAt").exists());
        getJson(s, "/api/v1/appointments?from=2026-01-02T00:00:00Z&to=2026-01-01T00:00:00Z").andExpect(status().isBadRequest());
        getJson(s, "/api/v1/appointments?from=2026-01-02T00:00:00Z").andExpect(status().isBadRequest());
        deleteJson(s, "/api/v1/appointments/" + id).andExpect(status().isNoContent());
        postJson(s, "/api/v1/appointments", withId).andExpect(status().isConflict());
    }

    @Test
    void icsFilesAreImportedOnceAndExported() throws Exception {   // NFR-21
        Session s = signUp();
        String ics = "BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\nUID:1@x\r\nSUMMARY:Öğle yemeği\r\nDTSTART:20260310T090000Z\r\n"
                + "DTEND:20260310T100000Z\r\nRRULE:FREQ=WEEKLY\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n";
        for (int[] expected : new int[][]{{1, 0}, {0, 1}}) {
            mvc.perform(post("/api/v1/import/ics").header("Authorization", s.bearer()).contentType("text/calendar").content(ics.getBytes("UTF-8")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(expected[0]))
                    .andExpect(jsonPath("$.updated").value(expected[1])).andExpect(jsonPath("$.recurring").value(1));
        }
        mvc.perform(post("/api/v1/import/ics").header("Authorization", s.bearer()).contentType("text/calendar").content("hello"))
                .andExpect(status().isBadRequest());
        byte[] exported = getJson(s, "/api/v1/export?format=ics").andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(new String(exported, "UTF-8")).contains("SUMMARY:Öğle yemeği", "DTSTART:20260310T090000Z");
        // Our own export finds its Appointments again.
        mvc.perform(post("/api/v1/import/ics").header("Authorization", s.bearer()).contentType("text/calendar").content(exported))
                .andExpect(jsonPath("$.created").value(0)).andExpect(jsonPath("$.updated").value(1));
    }
}
