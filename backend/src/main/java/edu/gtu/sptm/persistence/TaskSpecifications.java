package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.model.Task;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.Collection;
import java.util.UUID;

/**
 * Building blocks for Task list filters (FR-22). Every query starts from {@link #ownedBy},
 * so a filter can never reach another User's Tasks (NFR-27).
 * Titles and descriptions are encrypted (NFR-26) and therefore cannot be filtered here.
 */
public final class TaskSpecifications {

    private TaskSpecifications() {
    }

    /** Live Tasks of one User: tombstones are never listed. */
    public static Specification<Task> ownedBy(UUID userId) {
        return (t, q, cb) -> cb.and(cb.equal(t.get("user").get("id"), userId), cb.isNull(t.get("deletedAt")));
    }

    public static Specification<Task> archived(boolean archived) {
        return (t, q, cb) -> cb.equal(t.get("archived"), archived);
    }

    public static Specification<Task> topLevel() {
        return (t, q, cb) -> cb.isNull(t.get("parent"));
    }

    public static Specification<Task> childOf(UUID parentId) {
        return (t, q, cb) -> cb.equal(t.get("parent").get("id"), parentId);
    }

    public static Specification<Task> inSubMission(UUID subMissionId) {
        return (t, q, cb) -> cb.equal(t.get("subMission").get("id"), subMissionId);
    }

    /** Tasks linked to the Mission Statement only, without a Sub-mission. */
    public static Specification<Task> withoutSubMission() {
        return (t, q, cb) -> cb.isNull(t.get("subMission"));
    }

    /** Tagged with the Context; a subquery keeps one row per Task. */
    public static Specification<Task> taggedWith(UUID contextId) {
        return (t, q, cb) -> {
            Subquery<UUID> sub = q.subquery(UUID.class);
            Root<Task> t2 = sub.from(Task.class);
            Join<Object, Object> c = t2.join("contexts");
            sub.select(t2.get("id")).where(cb.equal(t2, t), cb.equal(c.get("id"), contextId));
            return cb.exists(sub);
        };
    }

    public static Specification<Task> statusIn(Collection<TaskStatus> statuses) {
        return (t, q, cb) -> t.get("status").in(statuses);
    }

    public static Specification<Task> statusNot(TaskStatus status) {
        return (t, q, cb) -> cb.notEqual(t.get("status"), status);
    }

    /** Uses the database-generated quadrant column (FR-24). */
    public static Specification<Task> quadrantIn(Collection<Quadrant> quadrants) {
        return (t, q, cb) -> t.get("quadrant").in(quadrants);
    }

    public static Specification<Task> dueFrom(Instant from) {
        return (t, q, cb) -> cb.greaterThanOrEqualTo(t.get("dueAt"), from);
    }

    public static Specification<Task> dueBefore(Instant to) {
        return (t, q, cb) -> cb.lessThan(t.get("dueAt"), to);
    }

    public static Specification<Task> nextAction(boolean value) {
        return (t, q, cb) -> cb.equal(t.get("nextAction"), value);
    }
}
