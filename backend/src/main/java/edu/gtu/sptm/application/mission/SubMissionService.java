package edu.gtu.sptm.application.mission;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionNode;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionResponse;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.domain.event.SubMissionCompletedEvent;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.SubMission;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static edu.gtu.sptm.application.mission.MissionService.blankToNull;
import static edu.gtu.sptm.application.mission.MissionService.parentId;

/** Control object for managing Sub-missions under the Mission Statement (FR-9 .. FR-11). */
@Service
@Transactional
public class SubMissionService {

    private final SubMissionRepository subMissions;
    private final MissionStatementRepository missions;
    private final TaskRepository tasks;
    private final ApplicationEventPublisher events;

    public SubMissionService(SubMissionRepository subMissions, MissionStatementRepository missions,
                             TaskRepository tasks, ApplicationEventPublisher events) {
        this.subMissions = subMissions;
        this.missions = missions;
        this.tasks = tasks;
        this.events = events;
    }

    /** FR-9: all Sub-missions as a tree; siblings ordered by position. */
    @Transactional(readOnly = true)
    public List<SubMissionNode> tree(UUID userId) {
        List<SubMission> all = subMissions.findByUserIdAndDeletedAtIsNullOrderByPositionAsc(userId);
        Map<UUID, SubMission> byId = new LinkedHashMap<>();
        all.forEach(s -> byId.put(s.getId(), s));
        Map<UUID, List<SubMission>> childrenOf = new HashMap<>();
        List<SubMission> roots = new ArrayList<>();
        for (SubMission s : all) {
            UUID parentId = parentId(s);
            if (parentId == null || !byId.containsKey(parentId)) {
                roots.add(s);
            } else {
                childrenOf.computeIfAbsent(parentId, k -> new ArrayList<>()).add(s);
            }
        }
        return roots.stream().map(s -> node(s, childrenOf)).toList();
    }

    @Transactional(readOnly = true)
    public SubMissionResponse get(UUID userId, UUID id) {
        return toResponse(require(userId, id));
    }

    /**
     * FR-9. A client-generated id that already exists for this User updates that row,
     * so a re-sent offline change never creates a duplicate (NFR-7).
     */
    public Upserted<SubMissionResponse> create(UUID userId, SubMissionRequest request) {
        if (request.id() != null) {
            SubMission existing = subMissions.findByIdAndUserId(request.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This Sub-mission was removed on another device");
                }
                publishIf(apply(userId, existing, request, false), existing);
                subMissions.flush();
                return new Upserted<>(toResponse(existing), false);
            }
            if (subMissions.existsById(request.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        MissionStatement mission = missions.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> ApiException.businessRule(
                        "Define your Mission Statement before adding Sub-missions"));
        SubMission sub = new SubMission();
        if (request.id() != null) {
            sub.setId(request.id());
        }
        sub.setUser(mission.getUser());
        sub.setMission(mission);
        boolean completed = apply(userId, sub, request, true);
        sub = subMissions.saveAndFlush(sub);
        publishIf(completed, sub);
        return new Upserted<>(toResponse(sub), true);
    }

    public SubMissionResponse update(UUID userId, UUID id, SubMissionRequest request) {
        SubMission sub = require(userId, id);
        publishIf(apply(userId, sub, request, false), sub);
        subMissions.flush();
        return toResponse(sub);
    }

    /**
     * FR-11: a Sub-mission that still has active Tasks or child Sub-missions cannot be
     * removed (422); the User first moves or archives them. Removal leaves a tombstone (FR-51).
     */
    public void delete(UUID userId, UUID id) {
        SubMission sub = require(userId, id);
        long activeTasks = tasks.countBySubMissionIdAndArchivedFalseAndDeletedAtIsNull(id);
        if (activeTasks > 0) {
            throw ApiException.businessRule(
                    "Sub-mission has " + activeTasks + " active task(s); move or archive them first");
        }
        if (subMissions.existsByParentIdAndDeletedAtIsNull(id)) {
            throw ApiException.businessRule("Sub-mission has child Sub-missions; move or remove them first");
        }
        sub.markDeleted();
    }

    private void publishIf(boolean completed, SubMission sub) {
        if (completed) {
            events.publishEvent(new SubMissionCompletedEvent(sub));   // FR-45
        }
    }

    /** @return true if the Sub-mission has just been completed */
    private boolean apply(UUID userId, SubMission sub, SubMissionRequest request, boolean creating) {
        sub.setTitle(request.title().trim());
        sub.setDescription(blankToNull(request.description()));

        SubMission parent = null;
        if (request.parentId() != null) {
            parent = subMissions.findByIdAndUserIdAndDeletedAtIsNull(request.parentId(), userId)
                    .orElseThrow(() -> ApiException.validation(Map.of("parentId", "does not exist")));
        }
        boolean parentChanged = !Objects.equals(parentId(sub), request.parentId());
        sub.moveUnder(parent);   // FR-9: rejects cycles with 422
        TaskStatus before = sub.getStatus();

        if (request.status() != null) {
            sub.setStatus(request.status());
        } else if (creating) {
            sub.setStatus(TaskStatus.NOT_STARTED);
        }
        if (request.position() != null) {
            sub.setPosition(request.position());
        } else if (creating || parentChanged) {
            sub.setPosition(nextPosition(userId, request.parentId(), sub.getId()));
        }
        return sub.getStatus() == TaskStatus.COMPLETED && before != TaskStatus.COMPLETED;
    }

    /** Appends at the end of the new sibling list. */
    private int nextPosition(UUID userId, UUID parentId, UUID self) {
        return subMissions.findByUserIdAndDeletedAtIsNullOrderByPositionAsc(userId).stream()
                .filter(s -> !s.getId().equals(self) && Objects.equals(parentId(s), parentId))
                .mapToInt(s -> s.getPosition() + 1)
                .max()
                .orElse(0);
    }

    private SubMission require(UUID userId, UUID id) {
        return subMissions.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.notFound("Sub-mission"));
    }

    private static SubMissionNode node(SubMission s, Map<UUID, List<SubMission>> childrenOf) {
        List<SubMissionNode> children = childrenOf.getOrDefault(s.getId(), List.of()).stream()
                .map(c -> node(c, childrenOf))
                .toList();
        return new SubMissionNode(s.getId(), parentId(s), s.getTitle(), s.getDescription(), s.getStatus(),
                s.getPosition(), s.getVersion(), children);
    }

    public static SubMissionResponse toResponse(SubMission s) {
        return new SubMissionResponse(s.getId(), parentId(s), s.getTitle(), s.getDescription(), s.getStatus(),
                s.getPosition(), s.getVersion(), s.getCreatedAt(), s.getUpdatedAt());
    }
}
