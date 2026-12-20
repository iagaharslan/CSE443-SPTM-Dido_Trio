package edu.gtu.sptm.application.task;

import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.TaskStatus;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Filters and sort order of the Task list (FR-20, FR-22, FR-23); bound from query parameters.
 * All filters are optional and combine with AND.
 *
 * @param subMissionId    only Tasks of this Sub-mission
 * @param noSubMission    true: only Tasks linked to the Mission Statement alone
 * @param contextId       only Tasks tagged with this Context
 * @param parentId        only the direct subtasks of this Task
 * @param includeSubtasks false (default): top-level Tasks only; true: subtasks too (FR-20)
 * @param status          one or more Task Statuses
 * @param quadrant        one or more Quadrants
 * @param dueFrom         due at or after (inclusive)
 * @param dueTo           due before (exclusive)
 * @param archived        false (default): active Tasks; true: the archive (FR-18)
 * @param nextAction      only Tasks marked (true) or not marked (false) as Next Action
 * @param sort            dueAt (default) | quadrant | createdAt
 * @param direction       asc (default) | desc
 */
public record TaskQuery(UUID subMissionId, Boolean noSubMission, UUID contextId, UUID parentId,
                        Boolean includeSubtasks, List<TaskStatus> status, List<Quadrant> quadrant,
                        Instant dueFrom, Instant dueTo, Boolean archived, Boolean nextAction,
                        String sort, String direction) {
}
