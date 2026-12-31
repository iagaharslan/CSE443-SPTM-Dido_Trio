package edu.gtu.sptm.application.mission;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.mission.MissionDtos.MissionProgress;
import edu.gtu.sptm.application.mission.MissionDtos.MissionRequest;
import edu.gtu.sptm.application.mission.MissionDtos.MissionResponse;
import edu.gtu.sptm.application.mission.MissionDtos.MissionVersionResponse;
import edu.gtu.sptm.application.mission.MissionDtos.SubMissionProgress;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.model.MissionStatement;
import edu.gtu.sptm.domain.model.MissionVersion;
import edu.gtu.sptm.domain.model.SubMission;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.persistence.MissionStatementRepository;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskProgressRow;
import edu.gtu.sptm.persistence.TaskRepository;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Control object of UC-2 Define Mission Statement (FR-5 .. FR-8) and the progress view (FR-43). */
@Service
@Transactional
public class MissionService {

    private final MissionStatementRepository missions;
    private final SubMissionRepository subMissions;
    private final TaskRepository tasks;
    private final UserRepository users;

    public MissionService(MissionStatementRepository missions, SubMissionRepository subMissions,
                          TaskRepository tasks, UserRepository users) {
        this.missions = missions;
        this.subMissions = subMissions;
        this.tasks = tasks;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public MissionResponse get(UUID userId) {
        return toResponse(require(userId));
    }

    /** For screens that also work before a Mission Statement is defined. */
    @Transactional(readOnly = true)
    public Optional<MissionResponse> find(UUID userId) {
        return missions.findByUserIdAndDeletedAtIsNull(userId).map(MissionService::toResponse);
    }

    /**
     * FR-5/FR-6: the first call creates the Mission Statement; later calls revise it.
     * Every changed text keeps the previous one as an immutable Mission Version (FR-7).
     */
    public Upserted<MissionResponse> save(UUID userId, MissionRequest request) {
        MissionStatement mission = missions.findByUserIdAndDeletedAtIsNull(userId).orElse(null);
        boolean created = mission == null;
        if (created) {
            User user = users.findById(userId)
                    .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
            mission = new MissionStatement(user, request.text());
        } else {
            mission.revise(request.text());
        }
        mission.setValuesAnswer(blankToNull(request.valuesAnswer()));
        mission.setRolesAnswer(blankToNull(request.rolesAnswer()));
        mission.setVisionAnswer(blankToNull(request.visionAnswer()));
        mission = missions.saveAndFlush(mission);   // flush: response carries the new version and timestamps
        return new Upserted<>(toResponse(mission), created);
    }

    /**
     * FR-8: every text the Mission Statement has had, oldest first, the current one last.
     * The domain keeps each replaced text with the time it was replaced; here that becomes
     * a validity interval per text.
     */
    @Transactional(readOnly = true)
    public List<MissionVersionResponse> versions(UUID userId) {
        MissionStatement mission = require(userId);
        List<MissionVersion> history = mission.getHistory();
        List<MissionVersionResponse> result = new ArrayList<>(history.size() + 1);
        Instant from = mission.getCreatedAt();
        for (MissionVersion v : history) {
            result.add(new MissionVersionResponse(v.getVersionNo(), v.getText(), from, v.getSavedAt(), false));
            from = v.getSavedAt();
        }
        result.add(new MissionVersionResponse(history.size() + 1, mission.getText(), from, null, true));
        return result;
    }

    /** Makes an earlier text the current one again; the text it replaces joins the history (FR-7, FR-8). */
    public MissionResponse restoreVersion(UUID userId, int versionNo) {
        MissionStatement mission = require(userId);
        if (versionNo != mission.getHistory().size() + 1) {   // restoring the current text changes nothing
            MissionVersion version = mission.getHistory().stream()
                    .filter(v -> v.getVersionNo() == versionNo)
                    .findFirst()
                    .orElseThrow(() -> ApiException.notFound("Mission Version"));
            mission.revise(version.getText());
        }
        mission = missions.saveAndFlush(mission);
        return toResponse(mission);
    }

    /**
     * FR-43: share of completed Tasks for the Mission Statement and for every Sub-mission.
     * A Sub-mission's numbers include the Tasks of all Sub-missions nested below it.
     */
    @Transactional(readOnly = true)
    public MissionProgress progress(UUID userId) {
        require(userId);
        Map<UUID, TaskProgressRow> counts = new HashMap<>();
        long total = 0;
        long completed = 0;
        for (TaskProgressRow row : tasks.countProgress(userId)) {
            total += row.total();
            completed += row.completed();
            if (row.subMissionId() != null) {
                counts.put(row.subMissionId(), row);
            }
        }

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
        List<SubMissionProgress> tree = roots.stream()
                .map(s -> progressOf(s, childrenOf, counts))
                .toList();
        return new MissionProgress(total, completed, MissionDtos.percent(completed, total), tree);
    }

    private SubMissionProgress progressOf(SubMission s, Map<UUID, List<SubMission>> childrenOf,
                                          Map<UUID, TaskProgressRow> counts) {
        List<SubMissionProgress> children = childrenOf.getOrDefault(s.getId(), List.of()).stream()
                .map(c -> progressOf(c, childrenOf, counts))
                .toList();
        TaskProgressRow own = counts.get(s.getId());
        long total = own == null ? 0 : own.total();
        long completed = own == null ? 0 : own.completed();
        for (SubMissionProgress c : children) {
            total += c.totalTasks();
            completed += c.completedTasks();
        }
        return new SubMissionProgress(s.getId(), parentId(s), s.getTitle(), s.getStatus(),
                total, completed, MissionDtos.percent(completed, total), children);
    }

    /** The parent id comes from the proxy without loading the parent row. */
    static UUID parentId(SubMission s) {
        return s.getParent() == null ? null : s.getParent().getId();
    }

    private MissionStatement require(UUID userId) {
        return missions.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> ApiException.notFound("Mission Statement"));
    }

    public static MissionResponse toResponse(MissionStatement m) {
        return new MissionResponse(m.getId(), m.getText(), m.getValuesAnswer(), m.getRolesAnswer(),
                m.getVisionAnswer(), m.getHistory().size() + 1, m.getVersion(),
                m.getCreatedAt(), m.getUpdatedAt());
    }

    static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
