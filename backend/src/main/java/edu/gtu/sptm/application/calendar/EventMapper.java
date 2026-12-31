package edu.gtu.sptm.application.calendar;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.ExternalEvent;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Objects;

/** Translates between Appointments, Task deadlines and provider events. */
@Component
class EventMapper {

    private static final String UNTITLED = "(No title)";
    private static final Duration DEADLINE_LENGTH = Duration.ofMinutes(30);

    private final ObjectMapper json;

    EventMapper(ObjectMapper json) {
        this.json = json;
    }

    /** Takes over the provider's version, including its etag; nothing is left to push. */
    void apply(ExternalEvent e, Appointment a) {
        a.setTitle(titleOf(e));
        a.setDescription(e.description());
        a.setLocation(e.location());
        a.schedule(e.startAt(), e.endAt().isBefore(e.startAt()) ? e.startAt() : e.endAt());
        a.setAllDay(e.allDay());
        a.setExternalEtag(e.etag());
        a.setLocallyModified(false);
        a.setConflictRemote(null);
    }

    ExternalEvent toExternal(Appointment a) {
        return new ExternalEvent(a.getExternalId(), a.getExternalEtag(), a.getTitle(), a.getDescription(),
                a.getLocation(), a.getStartAt(), a.getEndAt(), a.isAllDay(), false, null, false);
    }

    /** FR-38: half an hour that ends at the due date. */
    ExternalEvent deadlineEvent(Task t) {
        return new ExternalEvent(null, null, t.getTitle(), null, t.getLocation(),
                t.getDueAt().minus(DEADLINE_LENGTH), t.getDueAt(), false, false, null, true);
    }

    boolean sameContent(Appointment a, ExternalEvent e) {
        return Objects.equals(a.getTitle(), titleOf(e)) && Objects.equals(a.getDescription(), e.description())
                && Objects.equals(a.getLocation(), e.location()) && a.getStartAt().equals(e.startAt())
                && a.getEndAt().equals(e.endAt()) && a.isAllDay() == e.allDay();
    }

    String toJson(ExternalEvent e) {
        try {
            return json.writeValueAsString(e);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Event cannot be stored", ex);
        }
    }

    ExternalEvent fromJson(String stored) {
        try {
            return json.readValue(stored, ExternalEvent.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored event cannot be read", ex);
        }
    }

    private static String titleOf(ExternalEvent e) {
        return e.title() == null || e.title().isBlank() ? UNTITLED : e.title();
    }
}
