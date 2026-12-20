package edu.gtu.sptm.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** GTD Context tag such as @home, @work, @phone (FR-28). */
@Entity
@Table(name = "contexts")
@Getter
@Setter
@NoArgsConstructor
public class Context extends SyncableEntity {

    @Column(nullable = false, length = 50)
    private String name;

    public Context(User user, String name) {
        setUser(user);
        this.name = normalize(name);
    }

    public void rename(String newName) {
        this.name = normalize(newName);
    }

    /** "work" and "@work" are the same Context. */
    public static String normalize(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        String withAt = trimmed.startsWith("@") ? trimmed : "@" + trimmed;
        if (withAt.length() < 2 || Character.isWhitespace(withAt.charAt(1))) {
            throw new IllegalArgumentException("Context name must not be empty");
        }
        return withAt;
    }
}
