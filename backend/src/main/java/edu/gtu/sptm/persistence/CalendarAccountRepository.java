package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.enums.CalendarProvider;
import edu.gtu.sptm.domain.model.CalendarAccount;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CalendarAccountRepository extends JpaRepository<CalendarAccount, UUID> {

    List<CalendarAccount> findByUserId(UUID userId);

    Optional<CalendarAccount> findByUserIdAndProviderAndAccountEmail(UUID userId, CalendarProvider provider, String email);

    Optional<CalendarAccount> findByIdAndUserId(UUID id, UUID userId);

    /** Periodic synchronization (UC-13, initiated by the System Clock). */
    List<CalendarAccount> findBySyncEnabledTrue();
}
