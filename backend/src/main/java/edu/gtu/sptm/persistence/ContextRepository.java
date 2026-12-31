package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Context;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ContextRepository extends JpaRepository<Context, UUID> {

    Optional<Context> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);

    /** Includes tombstones: used to tell an idempotent re-send (NFR-7) from a new row. */
    Optional<Context> findByIdAndUserId(UUID id, UUID userId);

    List<Context> findByUserIdAndDeletedAtIsNullOrderByNameAsc(UUID userId);

    List<Context> findByIdInAndUserIdAndDeletedAtIsNull(Collection<UUID> ids, UUID userId);

    boolean existsByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID userId, String name);

    Optional<Context> findByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(UUID userId, String name);

    /** Tasks that lose a tag must reach the other devices, so their version and sync_seq move (FR-51). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(value = """
            update tasks set version = version + 1
            where id in (select task_id from task_contexts where context_id = :contextId)
            """, nativeQuery = true)
    int touchTaggedTasks(UUID contextId);

    /** A removed Context no longer tags any Task (FR-28). */
    @Modifying
    @Query(value = "delete from task_contexts where context_id = :contextId", nativeQuery = true)
    int unlinkFromTasks(UUID contextId);
}
