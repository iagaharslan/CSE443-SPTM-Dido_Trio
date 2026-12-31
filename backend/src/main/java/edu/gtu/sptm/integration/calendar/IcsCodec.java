package edu.gtu.sptm.integration.calendar;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads and writes the VEVENTs of an iCalendar file (RFC 5545, NFR-21). */
public final class IcsCodec {

    private static final DateTimeFormatter DATE = DateTimeFormatter.BASIC_ISO_DATE;
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss", Locale.ROOT);
    private static final int MAX_LINE_BYTES = 75;

    private IcsCodec() {
    }

    /** @param recurring the event repeats; only its first occurrence is read */
    public record IcsEvent(String uid, String title, String description, String location, Instant startAt,
                           Instant endAt, boolean allDay, boolean recurring) {
    }

    /** @param skipped events that were cancelled or had no usable start time */
    public record IcsFile(List<IcsEvent> events, int skipped) {
    }

    // ---- Reading ----------------------------------------------------------------

    /**
     * @param zone for times without a time zone, and for all-day events
     * @throws IllegalArgumentException if the text is not an iCalendar file
     */
    public static IcsFile read(String text, ZoneId zone) {
        List<String> lines = unfold(text);
        if (lines.isEmpty() || !lines.getFirst().trim().equalsIgnoreCase("BEGIN:VCALENDAR")) {
            throw new IllegalArgumentException("The file is not an iCalendar (.ics) file");
        }
        List<IcsEvent> events = new ArrayList<>();
        int skipped = 0;
        Map<String, Property> event = null;
        int nested = 0;   // inside a VALARM of the event
        for (String line : lines) {
            Property p = Property.parse(line);
            if (p == null) {
                continue;
            }
            if (p.name.equals("BEGIN")) {
                if (event != null) {
                    nested++;
                } else if (p.value.equalsIgnoreCase("VEVENT")) {
                    event = new HashMap<>();
                }
            } else if (p.name.equals("END") && event != null) {
                if (nested > 0) {
                    nested--;
                    continue;
                }
                IcsEvent read = toEvent(event, zone);
                if (read == null) {
                    skipped++;
                } else {
                    events.add(read);
                }
                event = null;
            } else if (event != null && nested == 0) {
                event.putIfAbsent(p.name, p);
            }
        }
        return new IcsFile(events, skipped);
    }

    private static IcsEvent toEvent(Map<String, Property> e, ZoneId zone) {
        Property start = e.get("DTSTART");
        if (start == null || "CANCELLED".equalsIgnoreCase(value(e, "STATUS"))) {
            return null;
        }
        try {
            boolean allDay = start.value.length() == 8;
            Instant startAt = time(start, zone);
            Instant endAt;
            if (e.containsKey("DTEND")) {
                endAt = time(e.get("DTEND"), zone);
            } else if (e.containsKey("DURATION")) {
                endAt = plus(startAt, e.get("DURATION").value, zone);
            } else {
                endAt = allDay ? startAt.atZone(zone).plusDays(1).toInstant() : startAt;
            }
            if (endAt.isBefore(startAt)) {
                return null;
            }
            String uid = value(e, "UID");
            if (uid != null && e.containsKey("RECURRENCE-ID")) {
                uid += "#" + value(e, "RECURRENCE-ID");   // a moved occurrence is an event of its own
            }
            return new IcsEvent(uid, unescape(value(e, "SUMMARY")), unescape(value(e, "DESCRIPTION")),
                    unescape(value(e, "LOCATION")), startAt, endAt, allDay, e.containsKey("RRULE"));
        } catch (DateTimeException ex) {
            return null;
        }
    }

    private static Instant time(Property p, ZoneId fallback) {
        String v = p.value;
        if (v.length() == 8) {
            return LocalDate.parse(v, DATE).atStartOfDay(fallback).toInstant();
        }
        if (v.endsWith("Z")) {
            return LocalDateTime.parse(v.substring(0, v.length() - 1), DATE_TIME).toInstant(ZoneOffset.UTC);
        }
        ZoneId zone = fallback;
        String tzid = p.params.get("TZID");
        if (tzid != null) {
            try {
                zone = ZoneId.of(tzid);
            } catch (DateTimeException ignored) {
                // Not an IANA name, e.g. "Turkey Standard Time": the User's zone is the best guess.
            }
        }
        return LocalDateTime.parse(v, DATE_TIME).atZone(zone).toInstant();
    }

    /** "P1DT2H", "PT45M" or "P2W". */
    private static Instant plus(Instant start, String duration, ZoneId zone) {
        int t = duration.indexOf('T');
        String date = t < 0 ? duration : duration.substring(0, t);
        Instant end = start;
        if (date.length() > 1) {
            end = end.atZone(zone).plus(Period.parse(date)).toInstant();
        }
        return t < 0 ? end : end.plus(Duration.parse("P" + duration.substring(t)));
    }

    private static List<String> unfold(String text) {
        List<String> lines = new ArrayList<>();
        String withoutBom = text.startsWith("\uFEFF") ? text.substring(1) : text;
        for (String raw : withoutBom.split("\r\n|\n|\r")) {
            if (!lines.isEmpty() && (raw.startsWith(" ") || raw.startsWith("\t"))) {
                lines.set(lines.size() - 1, lines.getLast() + raw.substring(1));
            } else if (!raw.isBlank()) {
                lines.add(raw);
            }
        }
        return lines;
    }

    private static String value(Map<String, Property> event, String name) {
        Property p = event.get(name);
        return p == null || p.value.isBlank() ? null : p.value.trim();
    }

    private static String unescape(String s) {
        if (s == null) {
            return null;
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\\' && i + 1 < s.length()) {
                char next = s.charAt(++i);
                out.append(next == 'n' || next == 'N' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    /** One content line: NAME;PARAM=VALUE;PARAM="VALUE":value */
    private record Property(String name, Map<String, String> params, String value) {

        static Property parse(String line) {
            int colon = -1;
            boolean quoted = false;
            List<Integer> semicolons = new ArrayList<>();
            for (int i = 0; i < line.length() && colon < 0; i++) {
                char c = line.charAt(i);
                if (c == '"') {
                    quoted = !quoted;
                } else if (!quoted && c == ';') {
                    semicolons.add(i);
                } else if (!quoted && c == ':') {
                    colon = i;
                }
            }
            if (colon < 0) {
                return null;
            }
            Map<String, String> params = new HashMap<>();
            for (int i = 0; i < semicolons.size(); i++) {
                int end = i + 1 < semicolons.size() ? semicolons.get(i + 1) : colon;
                String[] pair = line.substring(semicolons.get(i) + 1, end).split("=", 2);
                if (pair.length == 2) {
                    params.put(pair[0].toUpperCase(Locale.ROOT), pair[1].replace("\"", ""));
                }
            }
            String name = line.substring(0, semicolons.isEmpty() ? colon : semicolons.getFirst());
            return new Property(name.trim().toUpperCase(Locale.ROOT), params, line.substring(colon + 1).trim());
        }
    }

    // ---- Writing ----------------------------------------------------------------

    public static String write(List<IcsEvent> events, Instant now, ZoneId zone) {
        StringBuilder out = new StringBuilder();
        line(out, "BEGIN:VCALENDAR");
        line(out, "VERSION:2.0");
        line(out, "PRODID:-//Dido Trio//SPTM//EN");
        for (IcsEvent e : events) {
            line(out, "BEGIN:VEVENT");
            line(out, "UID:" + e.uid());
            line(out, "DTSTAMP:" + utc(now));
            if (e.allDay()) {
                line(out, "DTSTART;VALUE=DATE:" + DATE.format(e.startAt().atZone(zone).toLocalDate()));
                line(out, "DTEND;VALUE=DATE:" + DATE.format(e.endAt().atZone(zone).toLocalDate()));
            } else {
                line(out, "DTSTART:" + utc(e.startAt()));
                line(out, "DTEND:" + utc(e.endAt()));
            }
            text(out, "SUMMARY", e.title());
            text(out, "DESCRIPTION", e.description());
            text(out, "LOCATION", e.location());
            line(out, "END:VEVENT");
        }
        line(out, "END:VCALENDAR");
        return out.toString();
    }

    private static String utc(Instant t) {
        return DATE_TIME.format(t.atOffset(ZoneOffset.UTC)) + "Z";
    }

    private static void text(StringBuilder out, String name, String value) {
        if (value != null) {
            line(out, name + ":" + value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                    .replace("\r\n", "\\n").replace("\n", "\\n").replace("\r", "\\n"));
        }
    }

    /** Lines longer than 75 bytes are folded; a character is never split. */
    private static void line(StringBuilder out, String line) {
        int bytes = 0;
        for (int i = 0; i < line.length(); ) {
            int cp = line.codePointAt(i);
            String ch = Character.toString(cp);
            int size = ch.getBytes(StandardCharsets.UTF_8).length;
            if (bytes + size > MAX_LINE_BYTES) {
                out.append("\r\n ");
                bytes = 1;
            }
            out.append(ch);
            bytes += size;
            i += Character.charCount(cp);
        }
        out.append("\r\n");
    }
}
