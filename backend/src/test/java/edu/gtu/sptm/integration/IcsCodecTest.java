package edu.gtu.sptm.integration;

import edu.gtu.sptm.integration.calendar.IcsCodec;
import edu.gtu.sptm.integration.calendar.IcsCodec.IcsEvent;
import edu.gtu.sptm.integration.calendar.IcsCodec.IcsFile;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** NFR-21: iCalendar files of other applications. */
class IcsCodecTest {

    private static final ZoneId ISTANBUL = ZoneId.of("Europe/Istanbul");

    private static IcsFile read(String... lines) {
        return IcsCodec.read("BEGIN:VCALENDAR\r\nBEGIN:VEVENT\r\n" + String.join("\r\n", lines)
                + "\r\nEND:VEVENT\r\nEND:VCALENDAR\r\n", ISTANBUL);
    }

    private static IcsEvent one(String... lines) {
        return read(lines).events().getFirst();
    }

    @Test
    void readsAllTimeForms() {
        assertThat(one("DTSTART:20260310T090000Z", "DTEND:20260310T100000Z").startAt()).isEqualTo("2026-03-10T09:00:00Z");
        assertThat(one("DTSTART:20260310T090000").startAt()).isEqualTo("2026-03-10T06:00:00Z");
        assertThat(one("DTSTART;TZID=Europe/Berlin:20260310T090000").startAt()).isEqualTo("2026-03-10T08:00:00Z");
        assertThat(one("DTSTART;TZID=\"Turkey Standard Time\":20260310T090000").startAt()).isEqualTo("2026-03-10T06:00:00Z");
        IcsEvent day = one("DTSTART;VALUE=DATE:20260310");
        assertThat(day.allDay()).isTrue();
        assertThat(day.endAt()).isEqualTo("2026-03-10T21:00:00Z");
        assertThat(one("DTSTART:20260310T090000Z", "DURATION:P1DT2H30M").endAt()).isEqualTo("2026-03-11T11:30:00Z");
        assertThat(one("DTSTART:20260310T090000Z", "DURATION:PT45M").endAt()).isEqualTo("2026-03-10T09:45:00Z");
    }

    @Test
    void unfoldsUnescapesAndIgnoresAlarms() {
        IcsEvent e = one("DTSTART:20260310T090000Z", "SUMMARY:Lunch\\, then", "  coffee\\nBring cake", "BEGIN:VALARM",
                "SUMMARY:alarm", "DESCRIPTION:alarm", "END:VALARM", "LOCATION;ALTREP=\"http://x:1/;y\":Room 5");
        assertThat(e.title()).isEqualTo("Lunch, then coffee\nBring cake");
        assertThat(e.description()).isNull();
        assertThat(e.location()).isEqualTo("Room 5");
    }

    @Test
    void skipsUnusableEvents() {
        assertThat(read("SUMMARY:no start").skipped()).isEqualTo(1);
        assertThat(read("DTSTART:someday").skipped()).isEqualTo(1);
        assertThat(read("DTSTART:20260310T090000Z", "STATUS:CANCELLED").skipped()).isEqualTo(1);
        assertThat(read("DTSTART:20260310T090000Z", "DTEND:20260310T080000Z").skipped()).isEqualTo(1);
        assertThatThrownBy(() -> IcsCodec.read("<html>", ISTANBUL)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void writtenFilesAreFoldedAndReadBack() {
        String title = "Çok uzun; bir, başlık \\ ".repeat(12).trim();
        IcsEvent event = new IcsEvent("1@sptm", title, "a\nb", null, Instant.parse("2026-03-09T21:00:00Z"),
                Instant.parse("2026-03-10T21:00:00Z"), true, false);
        String text = IcsCodec.write(List.of(event), Instant.parse("2026-01-01T00:00:00Z"), ISTANBUL);
        assertThat(text).contains("DTSTART;VALUE=DATE:20260310");
        assertThat(text.split("\r\n")).allMatch(l -> l.getBytes(StandardCharsets.UTF_8).length <= 75);
        assertThat(IcsCodec.read(text, ISTANBUL).events()).containsExactly(event);
    }
}
