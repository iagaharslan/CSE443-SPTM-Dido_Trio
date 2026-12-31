package edu.gtu.sptm.application.sync;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import edu.gtu.sptm.application.sync.SyncDtos.EntityType;
import edu.gtu.sptm.application.sync.SyncDtos.Operation;
import edu.gtu.sptm.application.sync.SyncDtos.PushResult;
import edu.gtu.sptm.application.sync.SyncDtos.PushedChange;
import edu.gtu.sptm.application.sync.SyncDtos.Status;
import edu.gtu.sptm.application.sync.SyncHandler.State;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.persistence.UserChangeLock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Applies one change of a device in a transaction of its own, so a refused change does not hold back the
 * others. Applying the same change twice has no further effect (NFR-7).
 */
@Component
class ChangeApplier {

    private final Map<EntityType, SyncHandler> handlers = new EnumMap<>(EntityType.class);
    private final UserChangeLock lock;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    ChangeApplier(List<SyncHandler> all, UserChangeLock lock, TransactionTemplate tx, ObjectMapper json) {
        all.forEach(h -> handlers.put(h.type(), h));
        this.lock = lock;
        this.tx = tx;
        this.json = json;
    }

    PushResult apply(UUID userId, PushedChange change) {
        SyncHandler handler = handlers.get(change.type());
        if (handler == null) {
            return PushResult.rejected(change, ErrorCode.BUSINESS_RULE, change.type() + " is written by the server only",
                    Map.of());
        }
        try {
            return tx.execute(status -> {
                lock.acquire(userId);   // nobody else changes this User's data until the decision is saved
                return change.op() == Operation.DELETE ? delete(handler, userId, change) : upsert(handler, userId, change);
            });
        } catch (ApiException e) {
            return PushResult.rejected(change, e.code(), e.getMessage(), e.fieldErrors());
        } catch (IllegalArgumentException | IllegalStateException e) {   // rules of the domain classes
            return PushResult.rejected(change, ErrorCode.BUSINESS_RULE, e.getMessage(), Map.of());
        } catch (DataIntegrityViolationException e) {
            return PushResult.rejected(change, ErrorCode.CONFLICT, "The change violates a data rule", Map.of());
        }
    }

    private PushResult upsert(SyncHandler handler, UUID userId, PushedChange change) {
        ObjectNode data = change.data() == null ? json.createObjectNode() : change.data();
        State server = handler.find(userId, change.id()).orElse(null);
        if (server == null) {
            handler.save(userId, change.id(), data.deepCopy());
            return saved(handler, userId, change, Status.APPLIED);
        }
        if (server.deleted()) {
            return PushResult.conflict(change, server.version(), null, null);
        }
        ObjectNode comparable = data.deepCopy();
        comparable.remove("cascade");   // an instruction, not a field
        FieldMerger.Result result = FieldMerger.merge(change.base(), comparable, server.data());
        if (result.merged().equals(server.data())) {
            return PushResult.saved(change, Status.APPLIED, server.version());   // a repeated or empty change
        }
        // Without a base version the device believes the object is new: version 0.
        boolean upToDate = server.version() == (change.baseVersion() == null ? 0 : change.baseVersion());
        if (!upToDate && !result.conflicts().isEmpty()) {
            return PushResult.conflict(change, server.version(), server.data(), result.conflicts());
        }
        if (data.has("cascade")) {
            result.merged().set("cascade", data.get("cascade"));
        }
        handler.save(userId, change.id(), result.merged());
        return saved(handler, userId, change, upToDate ? Status.APPLIED : Status.MERGED);
    }

    /** A change that another device made after the User decided to delete is not thrown away silently. */
    private PushResult delete(SyncHandler handler, UUID userId, PushedChange change) {
        State server = handler.find(userId, change.id()).orElse(null);
        if (server == null || server.deleted()) {
            return PushResult.saved(change, Status.APPLIED, server == null ? null : server.version());
        }
        if (change.baseVersion() != null && change.baseVersion() != server.version()) {
            return PushResult.conflict(change, server.version(), server.data(), Set.of());
        }
        handler.delete(userId, change.id(), change.data());
        return saved(handler, userId, change, Status.APPLIED);
    }

    private static PushResult saved(SyncHandler handler, UUID userId, PushedChange change, Status status) {
        return PushResult.saved(change, status, handler.find(userId, change.id()).map(State::version).orElse(null));
    }
}
