package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.Preferences;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Primary key is the User id. */
public interface PreferencesRepository extends JpaRepository<Preferences, UUID> {
}
