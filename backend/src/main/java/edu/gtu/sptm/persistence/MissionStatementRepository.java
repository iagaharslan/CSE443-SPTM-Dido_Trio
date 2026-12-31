package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.MissionStatement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MissionStatementRepository extends JpaRepository<MissionStatement, UUID> {

    Optional<MissionStatement> findByUserIdAndDeletedAtIsNull(UUID userId);

    Optional<MissionStatement> findByIdAndUserId(UUID id, UUID userId);

    boolean existsByUserIdAndDeletedAtIsNull(UUID userId);
}
