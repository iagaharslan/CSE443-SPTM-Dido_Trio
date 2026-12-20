package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.ChecklistItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ChecklistItemRepository extends JpaRepository<ChecklistItem, UUID> {

    Optional<ChecklistItem> findByIdAndTaskUserId(UUID id, UUID userId);
}
