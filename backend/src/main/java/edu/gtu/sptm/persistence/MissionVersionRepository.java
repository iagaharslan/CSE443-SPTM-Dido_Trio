package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.MissionVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MissionVersionRepository extends JpaRepository<MissionVersion, UUID> {

    /** FR-8: chronological order. */
    List<MissionVersion> findByMissionIdOrderByVersionNoAsc(UUID missionId);
}
