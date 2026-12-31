package edu.gtu.sptm.application.sync;

import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.gtu.sptm.application.sync.SyncDtos.EntityType;

import java.util.Optional;
import java.util.UUID;

/**
 * Connects one entity type to the device synchronization. Changes go through the same services as the
 * object's own endpoints, so the same rules apply to changes made offline.
 */
interface SyncHandler {

    EntityType type();

    /** Empty if the User has no object with this id. */
    Optional<State> find(UUID userId, UUID id);

    /** Creates or replaces the object with the complete state {@code data}. */
    void save(UUID userId, UUID id, ObjectNode data);

    /** @param options data sent with the DELETE, may be null */
    void delete(UUID userId, UUID id, ObjectNode options);

    /**
     * @param data the editable fields of the object, with the names that a device uses
     */
    record State(long version, boolean deleted, ObjectNode data) {
    }
}
