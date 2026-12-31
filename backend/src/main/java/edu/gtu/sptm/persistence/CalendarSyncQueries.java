package edu.gtu.sptm.persistence;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

/** Leases of calendar accounts and the links between Tasks and their exported deadline events (FR-38). */
@Repository
public class CalendarSyncQueries {

    /** A Task whose due date belongs into the calendar. */
    private static final String ACTIVE = """
            t.due_at is not null and t.deleted_at is null and t.archived = false and t.status <> 'COMPLETED'
            """;

    /** @param externalId null when the Task was not exported yet */
    public record DeadlineRow(UUID taskId, String externalId, Instant taskUpdatedAt) {
    }

    private final JdbcClient jdbc;

    public CalendarSyncQueries(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return false while another run holds the account; a lease of a crashed server ends by itself */
    public boolean acquireLease(UUID accountId, Instant now, Instant until) {
        return jdbc.sql("""
                        update calendar_accounts set sync_lease_until = :until
                        where id = :id and (sync_lease_until is null or sync_lease_until < :now)
                        """)
                .param("id", accountId).param("now", utc(now)).param("until", utc(until)).update() == 1;
    }

    public void releaseLease(UUID accountId) {
        jdbc.sql("update calendar_accounts set sync_lease_until = null where id = :id").param("id", accountId).update();
    }

    /** New Tasks with a due date and Tasks that changed since their export. */
    public List<DeadlineRow> deadlinesToExport(UUID userId, UUID accountId, int limit) {
        return rows("""
                select t.id, e.external_id, t.updated_at from tasks t
                left join task_calendar_events e on e.task_id = t.id and e.calendar_account_id = :accountId
                where t.user_id = :userId and (e.task_id is null or t.updated_at > e.exported_at) and
                """ + ACTIVE + " order by t.due_at limit " + limit, userId, accountId);
    }

    /** Exported Tasks that were completed, archived, removed or lost their due date. */
    public List<DeadlineRow> deadlinesToRemove(UUID userId, UUID accountId, boolean all) {
        return rows("""
                select t.id, e.external_id, t.updated_at from tasks t
                join task_calendar_events e on e.task_id = t.id and e.calendar_account_id = :accountId
                where t.user_id = :userId
                """ + (all ? "" : " and not (" + ACTIVE + ")"), userId, accountId);
    }

    public void saveDeadline(UUID accountId, DeadlineRow row, String externalId) {
        jdbc.sql("""
                        insert into task_calendar_events (task_id, calendar_account_id, external_id, exported_at)
                        values (:taskId, :accountId, :externalId, :exportedAt)
                        on conflict (task_id, calendar_account_id)
                        do update set external_id = excluded.external_id, exported_at = excluded.exported_at
                        """)
                .param("taskId", row.taskId()).param("accountId", accountId).param("externalId", externalId)
                .param("exportedAt", utc(row.taskUpdatedAt())).update();
    }

    public void removeDeadline(UUID accountId, UUID taskId) {
        jdbc.sql("delete from task_calendar_events where task_id = :taskId and calendar_account_id = :accountId")
                .param("taskId", taskId).param("accountId", accountId).update();
    }

    private List<DeadlineRow> rows(String sql, UUID userId, UUID accountId) {
        return jdbc.sql(sql).param("userId", userId).param("accountId", accountId)
                .query((rs, i) -> new DeadlineRow(rs.getObject("id", UUID.class), rs.getString("external_id"),
                        rs.getObject("updated_at", OffsetDateTime.class).toInstant()))
                .list();
    }

    private static OffsetDateTime utc(Instant instant) {
        return instant.atOffset(ZoneOffset.UTC);
    }
}
