package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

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

    /**
     * FR-43: Task counts per Sub-mission in one query. Archived Tasks count only when they
     * were completed: archiving an unfinished Task takes it out of the plan.
     */
    @Query("""
            select new edu.gtu.sptm.persistence.TaskProgressRow(s.id, count(t),
                   sum(case when t.status = edu.gtu.sptm.domain.enums.TaskStatus.COMPLETED then 1L else 0L end))
            from Task t left join t.subMission s
            where t.user.id = :userId and t.deletedAt is null
              and (t.archived = false or t.status = edu.gtu.sptm.domain.enums.TaskStatus.COMPLETED)
            group by s.id
            """)
    List<TaskProgressRow> countProgress(UUID userId);
}
