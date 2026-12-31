package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Achievement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AchievementRepository extends JpaRepository<Achievement, UUID> {

    /** FR-45: the entry of a Task that is completed again. */
    Optional<Achievement> findByTaskId(UUID taskId);

    Optional<Achievement> findBySubMissionId(UUID subMissionId);

    List<Achievement> findByUserIdOrderByAchievedAtDesc(UUID userId);

    List<Achievement> findByUserIdAndAchievedAtBetweenOrderByAchievedAtDesc(UUID userId, Instant from, Instant to);
}
