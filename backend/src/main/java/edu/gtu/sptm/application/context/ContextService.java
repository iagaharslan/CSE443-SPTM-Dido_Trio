package edu.gtu.sptm.application.context;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.context.ContextDtos.ContextRequest;
import edu.gtu.sptm.application.context.ContextDtos.ContextResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.model.Context;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.ContextRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Control object for the User's GTD Contexts such as @home, @work, @phone (FR-28). */
@Service
@Transactional
public class ContextService {

    private static final int MAX_NAME_LENGTH = 50;

    private final ContextRepository contexts;
    private final UserRepository users;

    public ContextService(ContextRepository contexts, UserRepository users) {
        this.contexts = contexts;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public List<ContextResponse> list(UUID userId) {
        return contexts.findByUserIdAndDeletedAtIsNullOrderByNameAsc(userId).stream()
                .map(ContextService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public ContextResponse get(UUID userId, UUID id) {
        return toResponse(require(userId, id));
    }

    /** Creates a Context; a re-sent client id updates the existing row instead (NFR-7). */
    public Upserted<ContextResponse> create(UUID userId, ContextRequest request) {
        if (request.id() != null) {
            Context existing = contexts.findByIdAndUserId(request.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This Context was removed on another device");
                }
                return new Upserted<>(rename(userId, existing, request.name()), false);
            }
            if (contexts.existsById(request.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        String name = validName(request.name());
        ensureUnique(userId, name, null);
        User user = users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
        Context context = new Context(user, name);
        if (request.id() != null) {
            context.setId(request.id());
        }
        return new Upserted<>(toResponse(contexts.saveAndFlush(context)), true);
    }

    public ContextResponse update(UUID userId, UUID id, ContextRequest request) {
        return rename(userId, require(userId, id), request.name());
    }

    /**
     * Removes the Context (tombstone for sync, FR-51) and its tags on Tasks.
     * The Tasks themselves stay.
     */
    public void delete(UUID userId, UUID id) {
        require(userId, id);
        contexts.touchTaggedTasks(id);
        contexts.unlinkFromTasks(id);
        require(userId, id).markDeleted();   // reloaded: the bulk update cleared the persistence context
    }

    private ContextResponse rename(UUID userId, Context context, String rawName) {
        String name = validName(rawName);
        ensureUnique(userId, name, context.getId());
        context.rename(name);
        contexts.flush();
        return toResponse(context);
    }

    /** "@Work" and "@work" are the same Context for one User. */
    private void ensureUnique(UUID userId, String name, UUID self) {
        contexts.findByUserIdAndNameIgnoreCaseAndDeletedAtIsNull(userId, name)
                .filter(other -> !other.getId().equals(self))
                .ifPresent(other -> {
                    throw new ApiException(ErrorCode.CONFLICT, "A Context with this name already exists",
                            Map.of("name", "already exists"));
                });
    }

    private static String validName(String raw) {
        String name;
        try {
            name = Context.normalize(raw);
        } catch (IllegalArgumentException e) {
            throw ApiException.validation(Map.of("name", "must not be blank"));
        }
        if (name.length() > MAX_NAME_LENGTH) {
            throw ApiException.validation(Map.of("name", "size must be between 1 and " + MAX_NAME_LENGTH));
        }
        return name;
    }

    private Context require(UUID userId, UUID id) {
        return contexts.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.notFound("Context"));
    }

    public static ContextResponse toResponse(Context c) {
        return new ContextResponse(c.getId(), c.getName(), c.getVersion(), c.getCreatedAt(), c.getUpdatedAt());
    }
}
