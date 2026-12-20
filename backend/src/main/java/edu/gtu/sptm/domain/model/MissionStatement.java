package edu.gtu.sptm.domain.model;

import jakarta.persistence.CascadeType;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** The User's personal mission text (FR-5 .. FR-8). Exactly one per User. */
@Entity
@Table(name = "mission_statements")
@Getter
@Setter
@NoArgsConstructor
public class MissionStatement extends SyncableEntity {

    @Setter(AccessLevel.NONE)
    @Column(nullable = false, columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String text;

    /** Answers to the guided reflection questions (FR-5). */
    @Column(name = "values_answer", columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String valuesAnswer;

    @Column(name = "roles_answer", columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String rolesAnswer;

    @Column(name = "vision_answer", columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String visionAnswer;

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "mission", cascade = CascadeType.ALL)
    @OrderBy("versionNo ASC")
    private List<MissionVersion> history = new ArrayList<>();

    public MissionStatement(User user, String text) {
        setUser(user);
        this.text = requireText(text);
    }

    /**
     * Saves a new mission text. The previous text is kept as an immutable
     * Mission Version with the next version number (FR-7, UC-2 step 4).
     *
     * @return the created Mission Version, or {@code null} if the text did not change
     */
    public MissionVersion revise(String newText) {
        String cleaned = requireText(newText);
        if (cleaned.equals(text)) {
            return null;
        }
        MissionVersion previous = new MissionVersion(this, history.size() + 1, text);
        history.add(previous);
        this.text = cleaned;
        return previous;
    }

    private static String requireText(String value) {
        if (value == null || value.isBlank()) {
            // UC-2 alternative flow 3a
            throw new IllegalArgumentException("Mission Statement must contain at least one sentence");
        }
        return value.trim();
    }
}
