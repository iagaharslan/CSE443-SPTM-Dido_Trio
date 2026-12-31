package edu.gtu.sptm.domain.model;

import edu.gtu.sptm.domain.enums.InboxOutcome;
import edu.gtu.sptm.domain.enums.InboxSource;
import edu.gtu.sptm.common.crypto.EncryptedString;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A raw captured idea that has not yet been processed (FR-29, FR-31). */
@Entity
@Table(name = "inbox_items")
@Getter
@Setter
@NoArgsConstructor
public class InboxItem extends SyncableEntity {

    @Column(nullable = false, columnDefinition = "text")
    @Convert(converter = EncryptedString.class)
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private InboxSource source = InboxSource.TEXT;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt = Instant.now();

    @Setter(AccessLevel.NONE)
    @Column(nullable = false)
    private boolean processed;

    @Setter(AccessLevel.NONE)
    @Column(name = "processed_at")
    private Instant processedAt;

    @Setter(AccessLevel.NONE)
    @Enumerated(EnumType.STRING)
    @Column(length = 8)
    private InboxOutcome outcome;

    @Setter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "resulting_task_id")
    private Task resultingTask;

    public InboxItem(User user, String content, InboxSource source) {
        if (content == null || content.isBlank()) {
            throw new IllegalArgumentException("Inbox Item must not be empty");
        }
        setUser(user);
        this.content = content.trim();
        this.source = source;
    }

    /** Corrects the captured text; a processed item is history and stays as it is. */
    public void edit(String newContent) {
        if (processed) {
            throw new IllegalStateException("Inbox Item is already processed");
        }
        if (newContent == null || newContent.isBlank()) {
            throw new IllegalArgumentException("Inbox Item must not be empty");
        }
        this.content = newContent.trim();
    }

    /** UC-11 step 4-5: records the decision and marks the item processed. */
    public void process(InboxOutcome decision, Task createdTask) {
        if (processed) {
            throw new IllegalStateException("Inbox Item is already processed");
        }
        if (decision != InboxOutcome.TRASH && createdTask == null) {
            throw new IllegalArgumentException(decision + " requires the created Task");
        }
        this.outcome = decision;
        this.resultingTask = createdTask;
        this.processed = true;
        this.processedAt = Instant.now();
    }
}
