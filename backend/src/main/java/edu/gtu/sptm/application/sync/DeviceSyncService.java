package edu.gtu.sptm.application.sync;

import edu.gtu.sptm.application.sync.SyncDtos.PullResponse;
import edu.gtu.sptm.application.sync.SyncDtos.PushRequest;
import edu.gtu.sptm.application.sync.SyncDtos.PushResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/** Synchronization between the User's devices (UC-20; FR-50, FR-51, NFR-7, NFR-10). */
@Service
public class DeviceSyncService {

    private final ChangeApplier applier;
    private final ChangeFeedQuery feed;

    DeviceSyncService(ChangeApplier applier, ChangeFeedQuery feed) {
        this.applier = applier;
        this.feed = feed;
    }

    /** Not one transaction: every change is saved or refused on its own. */
    public PushResponse pushChanges(UUID userId, PushRequest request) {
        return new PushResponse(request.changes().stream().map(c -> applier.apply(userId, c)).toList());
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PullResponse pullChanges(UUID userId, long cursor, int limit) {
        return feed.changedSince(userId, cursor, limit);
    }
}
