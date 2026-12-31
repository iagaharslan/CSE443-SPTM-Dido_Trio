package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Filtering and sorting of task lists (FR-22, FR-23) use JPA Specifications. */
public interface TaskRepository extends JpaRepository<Task, UUID>, JpaSpecificationExecutor<Task> {

    Optional<Task> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<Task> findByIdAndUserId(UUID id, UUID userId);

    /** FR-11: a Sub-mission with linked active Tasks cannot be removed. */
    long countBySubMissionIdAndArchivedFalseAndDeletedAtIsNull(UUID subMissionId);

    /** FR-32 / FR-41: Next Actions for the Dashboard and the Next Actions list. */
    @Query("""
            select distinct t from Task t left join fetch t.contexts
            where t.user.id = :userId and t.nextAction = true
              and t.archived = false and t.deletedAt is null
              and t.status <> edu.gtu.sptm.domain.enums.TaskStatus.COMPLETED
            """)
    List<Task> findNextActions(UUID userId);

    /** FR-46: archived Tasks stay in the report of the period in which they were completed. */
    @Query("""
            select t from Task t
            where t.user.id = :userId and t.deletedAt is null and t.completedAt >= :from and t.completedAt < :to
            order by t.completedAt
            """)
    List<Task> findCompletedBetween(UUID userId, Instant from, Instant to);

    @Query("""
            select count(t) from Task t
            where t.user.id = :userId and t.deletedAt is null and t.completedAt >= :from and t.completedAt < :to
            """)
    long countCompletedBetween(UUID userId, Instant from, Instant to);

    List<Task> findByUserIdAndDeletedAtIsNullOrderByCreatedAtAsc(UUID userId);

    @Query(value = """
            select distinct user_id from tasks
            where due_at <= :limit and urgent = false and quadrant_overridden = false
              and archived = false and deleted_at is null and status <> 'COMPLETED'
            """, nativeQuery = true)
    List<UUID> findUsersWithNewlyUrgentTasks(Instant limit);

    /**
     * FR-25. The version stays as it is: this is not an edit, so it must not cause conflicts with changes that
     * a device made meanwhile. The trigger still moves sync_seq, so devices receive the new Quadrant.
     */
    @Modifying
    @Query(value = """
            update tasks set urgent = true
            where user_id = :userId and due_at <= :limit and urgent = false and quadrant_overridden = false
              and archived = false and deleted_at is null and status <> 'COMPLETED'
            """, nativeQuery = true)
    int markUrgent(UUID userId, Instant limit);

    /**
     * FR-43: Task counts per Sub-mission in one query. Archived Tasks do not count.
     */
    @Query("""
            select new edu.gtu.sptm.persistence.TaskProgressRow(s.id, count(t),
                   sum(case when t.status = edu.gtu.sptm.domain.enums.TaskStatus.COMPLETED then 1L else 0L end))
            from Task t left join t.subMission s
            where t.user.id = :userId and t.deletedAt is null and t.archived = false
            group by s.id
            """)
    List<TaskProgressRow> countProgress(UUID userId);
}
