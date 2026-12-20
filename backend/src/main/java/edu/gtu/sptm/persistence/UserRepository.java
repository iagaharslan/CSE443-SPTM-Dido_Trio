package edu.gtu.sptm.persistence;

import edu.gtu.sptm.domain.model.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    @Query("select u from User u where lower(u.email) = lower(:email)")
    Optional<User> findByEmail(String email);

    @Query("select count(u) > 0 from User u where lower(u.email) = lower(:email)")
    boolean existsByEmail(String email);

    /**
     * KVKK / GDPR erasure (NFR-25): a single SQL delete; the database removes all
     * owned rows through ON DELETE CASCADE.
     */
    @Modifying(clearAutomatically = true)
    @Query("delete from User u where u.id = :id")
    int hardDelete(UUID id);
}
