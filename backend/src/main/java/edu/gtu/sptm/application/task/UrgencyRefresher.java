package edu.gtu.sptm.application.task;

import edu.gtu.sptm.domain.event.UserDataChangedEvent;
import edu.gtu.sptm.domain.policy.QuadrantSuggestionPolicy;
import edu.gtu.sptm.persistence.TaskRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;

/**
 * A suggested urgency (FR-25) is calculated when a Task is saved, but time goes on: this job marks Tasks
 * urgent when their due date enters the urgency window. Quadrants chosen by the User stay (FR-26).
 */
@Service
public class UrgencyRefresher {

    private final TaskRepository tasks;
    private final TransactionTemplate tx;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public UrgencyRefresher(TaskRepository tasks, TransactionTemplate tx, ApplicationEventPublisher events,
                            Clock clock) {
        this.tasks = tasks;
        this.tx = tx;
        this.events = events;
        this.clock = clock;
    }

    /** One transaction per User, because every write takes that User's change lock. */
    public void refreshAll() {
        Instant limit = clock.instant().plus(QuadrantSuggestionPolicy.URGENCY_WINDOW);
        tasks.findUsersWithNewlyUrgentTasks(limit).forEach(userId -> tx.executeWithoutResult(status -> {
            tasks.markUrgent(userId, limit);
            events.publishEvent(new UserDataChangedEvent(userId));
        }));
    }
}
