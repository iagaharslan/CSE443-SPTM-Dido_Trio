package edu.gtu.sptm.application.progress;

import edu.gtu.sptm.domain.event.SubMissionCompletedEvent;
import edu.gtu.sptm.domain.event.TaskCompletedEvent;
import edu.gtu.sptm.domain.model.Achievement;
import edu.gtu.sptm.persistence.AchievementRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Writes the achievement log (FR-45). Runs in the transaction that completed the Task, so either both
 * are saved or neither. A Task that is reopened and completed again keeps one entry with the latest date.
 */
@Component
public class AchievementRecorder {

    private final AchievementRepository achievements;

    public AchievementRecorder(AchievementRepository achievements) {
        this.achievements = achievements;
    }

    @EventListener
    public void onCompleted(TaskCompletedEvent event) {
        save(achievements.findByTaskId(event.task().getId()).orElse(null), Achievement.forTask(event.task()));
    }

    @EventListener
    public void onCompleted(SubMissionCompletedEvent event) {
        save(achievements.findBySubMissionId(event.subMission().getId()).orElse(null),
                Achievement.forSubMission(event.subMission()));
    }

    private void save(Achievement logged, Achievement current) {
        if (logged == null) {
            achievements.save(current);
        } else {
            logged.setTitle(current.getTitle());
            logged.setAchievedAt(current.getAchievedAt());
        }
    }
}
