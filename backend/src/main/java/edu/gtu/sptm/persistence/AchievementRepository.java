package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Achievement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface AchievementRepository extends JpaRepository<Achievement, UUID> {

    List<Achievement> findByUserIdAndAchievedAtBetweenOrderByAchievedAtDesc(UUID userId, Instant from, Instant to);
}
