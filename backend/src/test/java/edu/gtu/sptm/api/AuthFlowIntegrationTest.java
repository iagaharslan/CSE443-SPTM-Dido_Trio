package edu.gtu.sptm.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.gtu.sptm.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** UC-1 end to end over HTTP: FR-1, FR-2, FR-3, FR-4, NFR-25, NFR-27. */
@AutoConfigureMockMvc
class AuthFlowIntegrationTest extends IntegrationTestBase {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    private String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    private ResultActions postJson(String url, String body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private JsonNode register(String email, String password) throws Exception {
        String body = """
                {"name":"Ayse","email":"%s","password":"%s","acceptPrivacyPolicy":true,"language":"tr"}
                """.formatted(email, password);
        String response = postJson("/api/v1/auth/register", body)
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(response);
    }

    private static String bearer(JsonNode auth) {
        return "Bearer " + auth.get("accessToken").asText();
    }

    @Test
    void registerReturnsTokensAndFirstTimeFlag() throws Exception {   // FR-1, FR-5 routing
        JsonNode auth = register(uniqueEmail(), "secret123!");
        assertThat(auth.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(auth.get("refreshToken").asText()).isNotBlank();
        assertThat(auth.at("/user/hasMissionStatement").asBoolean()).isFalse();
    }

    @Test
    void duplicateEmailIsRejectedCaseInsensitively() throws Exception {
        String email = uniqueEmail();
        register(email, "secret123!");
        postJson("/api/v1/auth/register", """
                {"name":"X","email":"%s","password":"secret123!","acceptPrivacyPolicy":true}
                """.formatted(email.toUpperCase()))
                .andExpect(status().isConflict());
    }

    @Test
    void registrationNeedsConsentAndValidFields() throws Exception {   // NFR-25, FR-13 style field errors
        postJson("/api/v1/auth/register", """
                {"name":"","email":"not-an-email","password":"123","acceptPrivacyPolicy":false}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.fieldErrors.acceptPrivacyPolicy").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.fieldErrors.password").exists())
                .andExpect(jsonPath("$.fieldErrors.name").exists());
    }

    @Test
    void loginErrorDoesNotRevealWhichCredentialWasWrong() throws Exception {   // FR-3
        String email = uniqueEmail();
        register(email, "secret123!");

        String wrongPassword = postJson("/api/v1/auth/login", """
                {"email":"%s","password":"wrong-pass"}""".formatted(email))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();
        String unknownEmail = postJson("/api/v1/auth/login", """
                {"email":"%s","password":"secret123!"}""".formatted(uniqueEmail()))
                .andExpect(status().isUnauthorized())
                .andReturn().getResponse().getContentAsString();

        assertThat(json.readTree(wrongPassword).get("message"))
                .isEqualTo(json.readTree(unknownEmail).get("message"));
    }

    @Test
    void loginWithCorrectCredentialsOpensProtectedApi() throws Exception {   // FR-2
        String email = uniqueEmail();
        register(email, "secret123!");
        JsonNode auth = json.readTree(postJson("/api/v1/auth/login", """
                {"email":"%s","password":"secret123!"}""".formatted(email.toUpperCase()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());

        mvc.perform(get("/api/v1/me").header("Authorization", bearer(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void protectedApiRejectsMissingOrForgedToken() throws Exception {
        mvc.perform(get("/api/v1/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer eyJhbGciOiJIUzI1NiJ9.e30.forged"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshTokenIsRotatedAndReuseRevokesTheLogin() throws Exception {
        JsonNode first = register(uniqueEmail(), "secret123!");
        String oldRefresh = first.get("refreshToken").asText();

        JsonNode second = json.readTree(postJson("/api/v1/auth/refresh",
                "{\"refreshToken\":\"" + oldRefresh + "\"}")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        String newRefresh = second.get("refreshToken").asText();
        assertThat(newRefresh).isNotEqualTo(oldRefresh);

        // Someone replays the old token: rejected, and the new one dies too.
        postJson("/api/v1/auth/refresh", "{\"refreshToken\":\"" + oldRefresh + "\"}")
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", "{\"refreshToken\":\"" + newRefresh + "\"}")
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logoutInvalidatesRefreshToken() throws Exception {
        JsonNode auth = register(uniqueEmail(), "secret123!");
        String refresh = "{\"refreshToken\":\"" + auth.get("refreshToken").asText() + "\"}";
        postJson("/api/v1/auth/logout", refresh).andExpect(status().isNoContent());
        postJson("/api/v1/auth/refresh", refresh).andExpect(status().isUnauthorized());
    }

    @Test
    void preferencesHaveDefaultsAndCanBeUpdated() throws Exception {   // FR-4
        JsonNode auth = register(uniqueEmail(), "secret123!");

        mvc.perform(get("/api/v1/me/preferences").header("Authorization", bearer(auth)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.language").value("tr"))
                .andExpect(jsonPath("$.weeklyReviewDay").value("SUNDAY"))
                .andExpect(jsonPath("$.weeklyReviewTime").value("20:00"));

        String update = """
                {"language":"en","theme":"DARK","defaultView":"MATRIX","weeklyReviewDay":"FRIDAY",
                 "weeklyReviewTime":"18:30","notificationsEnabled":false}""";
        mvc.perform(put("/api/v1/me/preferences").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON).content(update))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.theme").value("DARK"))
                .andExpect(jsonPath("$.weeklyReviewTime").value("18:30"));

        mvc.perform(put("/api/v1/me/preferences").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON).content(update.replace("\"en\"", "\"de\"")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.language").exists());
    }

    @Test
    void invalidTimeZoneIsRejected() throws Exception {
        JsonNode auth = register(uniqueEmail(), "secret123!");
        mvc.perform(put("/api/v1/me").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ayse\",\"timeZone\":\"Mars/Olympus\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.timeZone").exists());
    }

    @Test
    void changingPasswordSignsOutOtherDevices() throws Exception {
        String email = uniqueEmail();
        JsonNode auth = register(email, "secret123!");
        mvc.perform(post("/api/v1/me/password").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"secret123!\",\"newPassword\":\"newsecret456!\"}"))
                .andExpect(status().isNoContent());

        postJson("/api/v1/auth/refresh", "{\"refreshToken\":\"" + auth.get("refreshToken").asText() + "\"}")
                .andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"newsecret456!\"}".formatted(email))
                .andExpect(status().isOk());
    }

    @Test
    void deletingAccountErasesItAndNeedsPassword() throws Exception {   // NFR-25
        String email = uniqueEmail();
        JsonNode auth = register(email, "secret123!");

        mvc.perform(delete("/api/v1/me").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"wrong\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/v1/me").header("Authorization", bearer(auth))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"secret123!\"}"))
                .andExpect(status().isNoContent());

        postJson("/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"secret123!\"}".formatted(email))
                .andExpect(status().isUnauthorized());
        // The still-unexpired access token no longer works for the deleted account.
        mvc.perform(get("/api/v1/me").header("Authorization", bearer(auth)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unknownUrlGives404NotServerError() throws Exception {
        JsonNode auth = register(uniqueEmail(), "secret123!");
        mvc.perform(get("/api/v1/does-not-exist").header("Authorization", bearer(auth)))
                .andExpect(status().isNotFound());
    }

    @Test
    void passwordNeedsADigitAndASymbol() throws Exception {   // SDD 3.5.2
        for (String weak : new String[]{"longenough", "longenough1", "longenough!"}) {
            postJson("/api/v1/auth/register", """
                    {"name":"X","email":"%s","password":"%s","acceptPrivacyPolicy":true}""".formatted(uniqueEmail(), weak))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.fieldErrors.password").exists());
        }
    }

    @Test
    void tooManyFailedLoginsAreRefusedEvenWithTheRightPassword() throws Exception {   // SDD 3.5.2
        String email = uniqueEmail();
        register(email, "secret123!");
        String wrong = "{\"email\":\"%s\",\"password\":\"nope\"}".formatted(email);
        for (int i = 0; i < 5; i++) {
            postJson("/api/v1/auth/login", wrong).andExpect(status().isUnauthorized());
        }
        postJson("/api/v1/auth/login", "{\"email\":\"%s\",\"password\":\"secret123!\"}".formatted(email))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.code").value("TOO_MANY_REQUESTS"));
    }
}
