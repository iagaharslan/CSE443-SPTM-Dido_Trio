package edu.gtu.sptm;

import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Checks that the JPA mapping matches the Flyway schema, and encryption at rest (NFR-26). */
@Transactional
class SchemaIntegrationTest extends IntegrationTestBase {

    @Autowired UserRepository users;
    @Autowired MissionStatementRepository missions;
    @Autowired TaskRepository tasks;
    @Autowired JdbcTemplate jdbc;

    @Test
    void taskRoundTripThroughDatabase() {
        User user = users.save(new User("Ayse", "ayse-" + UUID.randomUUID() + "@example.com", "hash"));
        MissionStatement mission = missions.save(new MissionStatement(user, "To live with integrity"));
        Task task = new Task(user, mission, "Prepare CSE443 RAD");
        task.overrideQuadrant(Quadrant.Q1_URGENT_IMPORTANT);
        tasks.saveAndFlush(task);

        Task loaded = tasks.findByIdAndUserIdAndDeletedAtIsNull(task.getId(), user.getId()).orElseThrow();
        assertThat(loaded.getQuadrant()).isEqualTo(Quadrant.Q1_URGENT_IMPORTANT);
        assertThat(users.findByEmail(user.getEmail().toUpperCase())).isPresent();

        // The database computed the same Quadrant (FR-24)
        String dbQuadrant = jdbc.queryForObject("select quadrant from tasks where id = ?", String.class, task.getId());
        assertThat(dbQuadrant).isEqualTo("Q1_URGENT_IMPORTANT");
    }

    @Test
    void personalTextIsEncryptedAtRest() {   // NFR-26
        User user = users.save(new User("Mehmet", "mehmet-" + UUID.randomUUID() + "@example.com", "hash"));
        MissionStatement mission = missions.saveAndFlush(new MissionStatement(user, "Keep learning"));
        Task task = tasks.saveAndFlush(new Task(user, mission, "renew passport"));

        String rawMission = jdbc.queryForObject("select text from mission_statements where id = ?", String.class, mission.getId());
        String rawTitle = jdbc.queryForObject("select title from tasks where id = ?", String.class, task.getId());
        assertThat(rawMission).startsWith("enc:v1:").doesNotContain("Keep learning");
        assertThat(rawTitle).startsWith("enc:v1:").doesNotContain("passport");

        missions.flush();
        tasks.findById(task.getId()).ifPresent(t -> assertThat(t.getTitle()).isEqualTo("renew passport"));
    }
}
