package edu.gtu.sptm.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/**
 * Aggregations for Progress Reports (FR-46, NFR-11), computed by the database.
 * An entry that crosses the border of the period counts only with its part inside the period,
 * and a running timer counts up to now.
 */
@Repository
public class ReportQueries {

    /** @param groupId Sub-mission or Context; null for Tasks without one */
    public record TimeRow(UUID groupId, long seconds) {
    }

    private static final String SECONDS = """
            sum(extract(epoch from least(coalesce(e.ended_at, :now), :to) - greatest(e.started_at, :from)))::bigint
            """;
    private static final String IN_PERIOD = """
            where e.user_id = :userId and e.deleted_at is null
              and e.started_at < :to and coalesce(e.ended_at, :now) > :from
            """;

    private final JdbcClient jdbc;

    public ReportQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<TimeRow> secondsPerSubMission(UUID userId, Instant from, Instant to, Instant now) {
        return query("select t.sub_mission_id as group_id, " + SECONDS + " as seconds "
                + "from time_entries e join tasks t on t.id = e.task_id " + IN_PERIOD
                + " group by t.sub_mission_id", userId, from, to, now);
    }

    /** The time of a Task with two Contexts counts for both. */
    public List<TimeRow> secondsPerContext(UUID userId, Instant from, Instant to, Instant now) {
        return query("select c.context_id as group_id, " + SECONDS + " as seconds "
                + "from time_entries e left join task_contexts c on c.task_id = e.task_id " + IN_PERIOD
                + " group by c.context_id", userId, from, to, now);
    }

    private List<TimeRow> query(String sql, UUID userId, Instant from, Instant to, Instant now) {
        return jdbc.sql(sql)
                .param("userId", userId)
                .param("from", utc(from))
                .param("to", utc(to))
                .param("now", utc(now))
                .query((rs, i) -> new TimeRow(rs.getObject("group_id", UUID.class), rs.getLong("seconds")))
                .list();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
