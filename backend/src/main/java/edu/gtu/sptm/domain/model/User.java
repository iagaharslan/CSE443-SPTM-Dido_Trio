package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A person who uses SPTM; owns all other data (RAD Table 6, FR-1). */
@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
public class User extends VersionedEntity {

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 254)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "time_zone", nullable = false, length = 64)
    private String timeZone = "Europe/Istanbul";

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private UserRole role = UserRole.USER;

    @Column(name = "consent_at")
    private Instant consentAt;

    public User(String name, String email, String passwordHash) {
        this.name = name;
        this.email = email.trim().toLowerCase();
        this.passwordHash = passwordHash;
    }
}
