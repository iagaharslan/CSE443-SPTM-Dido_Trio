package edu.gtu.sptm.domain.event;

import java.util.UUID;

/** A background job changed data of the User; other devices get a hint to pull it (NFR-10). */
public record UserDataChangedEvent(UUID userId) {
}
