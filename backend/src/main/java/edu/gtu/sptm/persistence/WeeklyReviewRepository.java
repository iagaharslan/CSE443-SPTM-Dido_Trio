package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.WeeklyReview;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WeeklyReviewRepository extends JpaRepository<WeeklyReview, UUID> {

    /** The unfinished review that the User can resume. */
    Optional<WeeklyReview> findByUserIdAndCompletedAtIsNull(UUID userId);

    Optional<WeeklyReview> findByIdAndUserId(UUID id, UUID userId);

    List<WeeklyReview> findByUserIdOrderByStartedAtDesc(UUID userId);
}
