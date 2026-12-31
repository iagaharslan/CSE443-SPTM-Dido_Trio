package edu.gtu.sptm.api;

import edu.gtu.sptm.demo.DemoData;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The example data must keep working with the business rules, and must never appear without its profile. */
class DemoDataIntegrationTest extends ApiIntegrationTestBase {

    @Autowired AutowireCapableBeanFactory beans;
    @Autowired org.springframework.context.ApplicationContext context;

    @Test
    void demoDataIsCreatedOnceAndOnlyOnRequest() throws Exception {
        assertThat(context.getBeansOfType(DemoData.class)).isEmpty();
        // Without SPTM_DEMO_PASSWORD nothing is created.
        DemoData withoutPassword = beans.createBean(DemoData.class);
        assertThatThrownBy(() -> run(withoutPassword)).hasMessageContaining("SPTM_DEMO_PASSWORD");

        String password = "demo-" + java.util.UUID.randomUUID();
        DemoData demo = beans.createBean(DemoData.class);
        org.springframework.test.util.ReflectionTestUtils.setField(demo, "password", password);
        run(demo);
        run(demo);

        String login = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(DemoData.EMAIL, password);
        String token = read(mvc.perform(post("/api/v1/auth/login").contentType("application/json").content(login)).andExpect(status().isOk())).get("accessToken").asText();
        mvc.perform(get("/api/v1/dashboard")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inboxCount").value(2))
                .andExpect(jsonPath("$.todaysAppointments.length()").value(1));
    }

    private void run(DemoData demo) {
        tx.executeWithoutResult(s -> demo.run(null));
    }
}
