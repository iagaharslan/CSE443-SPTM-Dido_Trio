package edu.gtu.sptm.application.calendar;

import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.ExternalEvent;
import org.springframework.stereotype.Component;

import java.util.Objects;

/** Compares an Appointment with the provider's version of it (FR-37, FR-39). */
@Component
class ConflictDetector {

    enum Decision {
        /** The provider reports the version that is already known, e.g. a change that SPTM sent itself. */
        KNOWN,
        /** Only the provider changed: take its version. */
        TAKE_REMOTE,
        /** Both sides changed to the same content. */
        SAME,
        /** Both sides changed: the User chooses. */
        CONFLICT
    }

    private final EventMapper mapper;

    ConflictDetector(EventMapper mapper) {
        this.mapper = mapper;
    }

    Decision detect(Appointment local, ExternalEvent remote) {
        if (local.isDeleted()) {
            // A removal in SPTM that is still to be sent wins; otherwise the event came back.
            return local.isLocallyModified() || remote.removed() ? Decision.KNOWN : Decision.TAKE_REMOTE;
        }
        if (!remote.removed() && remote.etag() != null && Objects.equals(remote.etag(), local.getExternalEtag())) {
            return Decision.KNOWN;
        }
        if (!local.isLocallyModified()) {
            return Decision.TAKE_REMOTE;
        }
        return !remote.removed() && mapper.sameContent(local, remote) ? Decision.SAME : Decision.CONFLICT;
    }
}
