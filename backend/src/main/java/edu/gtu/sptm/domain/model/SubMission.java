package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.TaskStatus;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

/** A focus area or sub-goal under the Mission Statement; may be nested (FR-9). */
@Entity
@Table(name = "sub_missions")
@Getter
@Setter
@NoArgsConstructor
public class SubMission extends SyncableEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mission_id", nullable = false)
    private MissionStatement mission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private SubMission parent;

    @OneToMany(mappedBy = "parent")
    @OrderBy("position ASC")
    private List<SubMission> children = new ArrayList<>();

    @Column(nullable = false)
    @Convert(converter = EncryptedString.class)
    private String title;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private TaskStatus status = TaskStatus.NOT_STARTED;

    @Column(nullable = false)
    private int position;

    /**
     * Moves this Sub-mission under {@code newParent}, or to the top level when it is null (FR-9).
     * A Sub-mission can never end up below itself or one of its own descendants.
     */
    public void moveUnder(SubMission newParent) {
        if (newParent != null && newParent.isSelfOrAncestor(this)) {
            throw new IllegalArgumentException("A Sub-mission cannot be placed under itself or one of its descendants");
        }
        this.parent = newParent;
    }

    /** True if {@code candidate} is this Sub-mission or one of its ancestors (cycle check). */
    public boolean isSelfOrAncestor(SubMission candidate) {
        for (SubMission s = this; s != null; s = s.getParent()) {
            if (s.equals(candidate)) {
                return true;
            }
        }
        return false;
    }
}
