package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.Quadrant;
import edu.gtu.sptm.domain.enums.TaskStatus;
import jakarta.persistence.CascadeType;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * An actionable item linked to the Mission Statement or a Sub-mission (FR-12, FR-13).
 * Central class of the domain model (RAD Figure 4).
 */
@Entity
@Table(name = "tasks")
@Getter
@Setter
@NoArgsConstructor
public class Task extends SyncableEntity {

    /** Always set: a Task without a mission link is rejected (FR-13). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "mission_id", nullable = false)
    private MissionStatement mission;

    /** At most one Sub-mission. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sub_mission_id")
    private SubMission subMission;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_id")
    private Task parent;

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "parent")
    private List<Task> subtasks = new ArrayList<>();

    /** Appointment this Task was created from as a follow-up (FR-40). */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "follow_up_of_id")
    private Appointment followUpOf;

    @Column(nullable = false)
    @Convert(converter = EncryptedString.class)
    private String title;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String description;

    @Column(name = "due_at")
    private Instant dueAt;

    @Column(columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String location;

    @Column(name = "estimated_effort_min")
    private Integer estimatedEffortMinutes;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private boolean important = true;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private boolean urgent;

    /** Read-only copy computed by the database; used for sorting (FR-23). */
    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(name = "quadrant", insertable = false, updatable = false, length = 30)
    private Quadrant quadrant;

    /** True once the User chose a Quadrant himself; suggestions no longer apply (FR-26). */
    @Setter(AccessLevel.NONE)
    @Column(name = "quadrant_overridden", nullable = false)
    private boolean quadrantOverridden;

    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 12)
    private TaskStatus status = TaskStatus.NOT_STARTED;

    @Column(name = "next_action", nullable = false)
    private boolean nextAction;

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private boolean archived;

    @Setter(AccessLevel.NONE)
    @Column(name = "archived_at")
    private Instant archivedAt;

    @Setter(AccessLevel.NONE)
    @Column(name = "completed_at")
    private Instant completedAt;

    @ManyToMany
    @JoinTable(name = "task_contexts",
            joinColumns = @JoinColumn(name = "task_id"),
            inverseJoinColumns = @JoinColumn(name = "context_id"))
    private Set<Context> contexts = new LinkedHashSet<>();

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "task", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    private List<ChecklistItem> checklist = new ArrayList<>();

    @Setter(AccessLevel.NONE)
    @OneToMany(mappedBy = "task", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Reminder> reminders = new ArrayList<>();

    public Task(User user, MissionStatement mission, String title) {
        setUser(user);
        this.mission = mission;
        this.title = title;
    }

    // ---- Prioritization (FR-24 .. FR-27) -----------------------------------

    /** Always exactly one Quadrant, derived from importance and urgency (FR-24). */
    public Quadrant getQuadrant() {
        return Quadrant.of(important, urgent);
    }

    /** Applies a system suggestion unless the User has overridden the Quadrant (FR-25). */
    public void applySuggestedQuadrant(Quadrant suggested) {
        if (!quadrantOverridden) {
            this.important = suggested.isImportant();
            this.urgent = suggested.isUrgent();
        }
    }

    /** The User picks or drags the Task into a Quadrant (FR-26, FR-27). */
    public void overrideQuadrant(Quadrant chosen) {
        this.important = chosen.isImportant();
        this.urgent = chosen.isUrgent();
        this.quadrantOverridden = true;
    }

    // ---- Status (FR-42, RAD Figure 8) --------------------------------------

    /** @return true if the Task has just become Completed (an Achievement must be logged, FR-45) */
    public boolean changeStatus(TaskStatus newStatus) {
        if (newStatus == status) {
            return false;
        }
        boolean justCompleted = newStatus == TaskStatus.COMPLETED;
        this.status = newStatus;
        this.completedAt = justCompleted ? Instant.now() : null;
        return justCompleted;
    }

    // ---- Archive (FR-18) ---------------------------------------------------

    public void archive() {
        if (!archived) {
            archived = true;
            archivedAt = Instant.now();
            nextAction = false;
        }
    }

    public void unarchive() {
        archived = false;
        archivedAt = null;
    }

    // ---- Hierarchy (FR-15) -------------------------------------------------

    /**
     * Places this Task under {@code newParent}, or at the top level when it is null (FR-15).
     * A Task can never end up below itself or one of its own subtasks.
     */
    public void moveUnder(Task newParent) {
        if (newParent != null && newParent.isSelfOrAncestor(this)) {
            throw new IllegalArgumentException("A Task cannot be placed under itself or one of its subtasks");
        }
        this.parent = newParent;
    }

    /** True if {@code candidate} is this Task or one of its ancestors; used to forbid cycles. */
    public boolean isSelfOrAncestor(Task candidate) {
        for (Task t = this; t != null; t = t.getParent()) {
            if (t.equals(candidate)) {
                return true;
            }
        }
        return false;
    }

    /** 1 for a top-level Task, 2 for its subtask, and so on. */
    public int depth() {
        int depth = 0;
        for (Task t = this; t != null; t = t.getParent()) {
            depth++;
        }
        return depth;
    }

    // ---- Checklist (FR-17) -------------------------------------------------

    public ChecklistItem addChecklistItem(String text) {
        ChecklistItem item = new ChecklistItem(this, text, checklist.size());
        checklist.add(item);
        return item;
    }

    /** Direct subtasks that count for this Task's progress: neither removed nor archived (FR-43). */
    public List<Task> activeSubtasks() {
        return subtasks.stream().filter(s -> !s.isDeleted() && !s.isArchived()).toList();
    }

    public void addReminder(Reminder reminder) {
        reminders.add(reminder);
    }
}
