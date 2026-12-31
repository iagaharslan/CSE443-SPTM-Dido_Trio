package edu.gtu.sptm.application.calendar;

import edu.gtu.sptm.application.Upserted;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.AppointmentResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.ConflictResponse;
import edu.gtu.sptm.application.calendar.CalendarDtos.FollowUpRequest;
import edu.gtu.sptm.application.calendar.CalendarDtos.IcsImportResult;
import edu.gtu.sptm.application.calendar.CalendarDtos.RemoteVersion;
import edu.gtu.sptm.application.calendar.CalendarDtos.Side;
import edu.gtu.sptm.application.task.TaskDtos.TaskRequest;
import edu.gtu.sptm.application.task.TaskDtos.TaskResponse;
import edu.gtu.sptm.application.task.TaskService;
import edu.gtu.sptm.application.user.UserService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.common.error.ErrorCode;
import edu.gtu.sptm.domain.model.Appointment;
import edu.gtu.sptm.domain.model.User;
import edu.gtu.sptm.integration.calendar.CalendarProviderAdapter.ExternalEvent;
import edu.gtu.sptm.integration.calendar.IcsCodec;
import edu.gtu.sptm.integration.calendar.IcsCodec.IcsEvent;
import edu.gtu.sptm.integration.calendar.IcsCodec.IcsFile;
import edu.gtu.sptm.persistence.AppointmentRepository;
import edu.gtu.sptm.persistence.CalendarAccountRepository;
import edu.gtu.sptm.persistence.UserChangeLock;
import edu.gtu.sptm.persistence.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Appointments, conflict resolution, follow-up Tasks and iCalendar files (FR-37, FR-39 .. FR-41, NFR-21). */
@Service
@Transactional
public class AppointmentService {

    private static final Duration MAX_RANGE = Duration.ofDays(400);
    private static final int MAX_IMPORT = 5000;
    private static final int MAX_TASK_TITLE = 300;
    private static final String OWN_UID_SUFFIX = "@sptm";

    private final AppointmentRepository appointments;
    private final CalendarAccountRepository accounts;
    private final UserRepository users;
    private final UserService userService;
    private final TaskService tasks;
    private final EventMapper mapper;
    private final UserChangeLock lock;
    private final Clock clock;

    AppointmentService(AppointmentRepository appointments, CalendarAccountRepository accounts, UserRepository users,
                       UserService userService, TaskService tasks, EventMapper mapper, UserChangeLock lock,
                       Clock clock) {
        this.appointments = appointments;
        this.accounts = accounts;
        this.users = users;
        this.userService = userService;
        this.tasks = tasks;
        this.mapper = mapper;
        this.lock = lock;
        this.clock = clock;
    }

    /** Appointments that touch [from, to). */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> list(UUID userId, Instant from, Instant to) {
        if (!from.isBefore(to) || Duration.between(from, to).compareTo(MAX_RANGE) > 0) {
            throw ApiException.validation(Map.of("to", "must be after from, at most 400 days"));
        }
        return appointments.findInRange(userId, from, to).stream().map(AppointmentService::toResponse).toList();
    }

    /** FR-41. */
    @Transactional(readOnly = true)
    public List<AppointmentResponse> today(UUID userId) {
        ZoneId zone = userService.zoneOf(userId);
        LocalDate today = LocalDate.now(clock.withZone(zone));
        return list(userId, today.atStartOfDay(zone).toInstant(), today.plusDays(1).atStartOfDay(zone).toInstant());
    }

    @Transactional(readOnly = true)
    public AppointmentResponse get(UUID userId, UUID id) {
        return toResponse(require(userId, id));
    }

    public Upserted<AppointmentResponse> create(UUID userId, AppointmentRequest r) {
        if (r.id() != null) {
            Appointment existing = appointments.findByIdAndUserId(r.id(), userId).orElse(null);
            if (existing != null) {
                if (existing.isDeleted()) {
                    throw ApiException.conflict("This Appointment was removed on another device");
                }
                return new Upserted<>(apply(userId, existing, r), false);
            }
            if (appointments.existsById(r.id())) {
                throw ApiException.conflict("Id is already in use");
            }
        }
        Appointment a = new Appointment(requireUser(userId));
        if (r.id() != null) {
            a.setId(r.id());
        }
        return new Upserted<>(apply(userId, a, r), true);
    }

    public AppointmentResponse update(UUID userId, UUID id, AppointmentRequest r) {
        return apply(userId, require(userId, id), r);
    }

    /** The event in the connected calendar is removed at the next synchronization (FR-37). */
    public void delete(UUID userId, UUID id) {
        Appointment a = require(userId, id);
        a.setConflictRemote(null);
        a.changedLocally();
        a.markDeleted();
    }

    // ---- Conflicts (FR-39) ------------------------------------------------------

    @Transactional(readOnly = true)
    public List<ConflictResponse> conflicts(UUID userId) {
        return appointments.findByUserIdAndConflictRemoteIsNotNullAndDeletedAtIsNullOrderByStartAtAsc(userId).stream()
                .map(a -> {
                    ExternalEvent e = mapper.fromJson(a.getConflictRemote());
                    return new ConflictResponse(toResponse(a), new RemoteVersion(e.title(), e.description(),
                            e.location(), e.startAt(), e.endAt(), e.allDay(), e.removed()));
                })
                .toList();
    }

    /**
     * Keeps the version the User chose. LOCAL is sent to the calendar at the next synchronization;
     * REMOTE is taken over at once, which removes the Appointment if it was deleted there.
     *
     * @return the kept Appointment; empty if keeping REMOTE removed it
     */
    public Optional<AppointmentResponse> resolve(UUID userId, UUID id, Side keep) {
        Appointment a = require(userId, id);
        if (!a.hasConflict()) {
            throw ApiException.conflict("This Appointment has no conflict");
        }
        ExternalEvent remote = mapper.fromJson(a.getConflictRemote());
        if (keep == Side.REMOTE) {
            if (remote.removed()) {
                a.setConflictRemote(null);
                a.setLocallyModified(false);
                a.markDeleted();
                return Optional.empty();
            }
            mapper.apply(remote, a);
        } else {
            a.setConflictRemote(null);
            a.setExternalEtag(remote.etag());
            if (remote.removed()) {   // it has to be created again, as a new event
                a.setExternalId(null);
                a.setExternalEtag(null);
                a.setPushKey(null);
            }
            a.changedLocally();
        }
        appointments.flush();
        return Optional.of(toResponse(a));
    }

    // ---- Follow-up Task (FR-40) -------------------------------------------------

    public TaskResponse createFollowUp(UUID userId, UUID id, FollowUpRequest r) {
        Appointment a = require(userId, id);
        String title = r.title() == null || r.title().isBlank() ? "Follow-up: " + a.getTitle() : r.title().trim();
        if (title.length() > MAX_TASK_TITLE) {
            title = title.substring(0, MAX_TASK_TITLE - 1) + "…";
        }
        return tasks.createFollowUp(userId, new TaskRequest(null, title, null, r.subMissionId(), null,
                r.dueAt() == null ? a.getEndAt() : r.dueAt(), null, null, null, null, r.nextAction(),
                r.contextIds(), null, null), a);
    }

    // ---- iCalendar files (NFR-21) -----------------------------------------------

    /** Importing the same file again updates the Appointments of the first import (matched by UID). */
    public IcsImportResult importIcs(UUID userId, byte[] file) {
        IcsFile ics;
        try {
            ics = IcsCodec.read(new String(file, StandardCharsets.UTF_8), userService.zoneOf(userId));
        } catch (IllegalArgumentException e) {
            throw ApiException.validation(Map.of("file", e.getMessage()));
        }
        if (ics.events().size() > MAX_IMPORT) {
            throw ApiException.validation(Map.of("file", "contains more than " + MAX_IMPORT + " events"));
        }
        lock.acquire(userId);
        User user = requireUser(userId);
        int created = 0;
        int updated = 0;
        int recurring = 0;
        for (IcsEvent e : ics.events()) {
            recurring += e.recurring() ? 1 : 0;
            Appointment a = findImported(userId, e);
            if (a == null) {
                a = new Appointment(user);
                a.setExternalId(importKey(e));
                created++;
            } else {
                updated++;
            }
            a.setDeletedAt(null);
            a.setTitle(e.title() == null ? "(No title)" : e.title());
            a.setDescription(e.description());
            a.setLocation(e.location());
            a.schedule(e.startAt(), e.endAt());
            a.setAllDay(e.allDay());
            a.changedLocally();
            appointments.saveAndFlush(a);   // flushed: the next event may have the same UID
        }
        return new IcsImportResult(created, updated, ics.skipped(), recurring);
    }

    @Transactional(readOnly = true)
    public String exportIcs(UUID userId) {
        List<IcsEvent> events = appointments.findByUserIdAndDeletedAtIsNullOrderByStartAtAsc(userId).stream()
                .map(a -> new IcsEvent(a.getId() + OWN_UID_SUFFIX, a.getTitle(), a.getDescription(), a.getLocation(),
                        a.getStartAt(), a.getEndAt(), a.isAllDay(), false))
                .toList();
        return IcsCodec.write(events, clock.instant(), userService.zoneOf(userId));
    }

    /** An event that SPTM exported itself carries the Appointment's id. */
    private Appointment findImported(UUID userId, IcsEvent e) {
        if (e.uid() != null && e.uid().endsWith(OWN_UID_SUFFIX)) {
            try {
                UUID id = UUID.fromString(e.uid().substring(0, e.uid().length() - OWN_UID_SUFFIX.length()));
                Optional<Appointment> own = appointments.findByIdAndUserId(id, userId);
                if (own.isPresent()) {
                    return own.get();
                }
            } catch (IllegalArgumentException ignored) {
                // A foreign UID that only looks like one of ours.
            }
        }
        return appointments.findByUserIdAndExternalIdAndCalendarAccountIsNull(userId, importKey(e)).orElse(null);
    }

    /** Hashed, because a UID can be long and may contain personal text. */
    private static String importKey(IcsEvent e) {
        String identity = e.uid() != null ? e.uid() : e.title() + "|" + e.startAt() + "|" + e.endAt();
        try {
            return "ics:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(identity.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    // ---- Helpers ----------------------------------------------------------------

    private AppointmentResponse apply(UUID userId, Appointment a, AppointmentRequest r) {
        if (r.version() != null && !a.isNew() && r.version() != a.getVersion()) {
            throw ApiException.conflict("The Appointment was changed on another device; reload and try again");
        }
        if (a.hasConflict()) {
            throw ApiException.conflict("Choose the version to keep before editing this Appointment");
        }
        if (r.endAt().isBefore(r.startAt())) {
            throw ApiException.validation(Map.of("endAt", "must not be before startAt"));
        }
        if (r.calendarAccountId() != null) {
            if (a.getCalendarAccount() == null) {
                a.setCalendarAccount(accounts.findByIdAndUserId(r.calendarAccountId(), userId)
                        .orElseThrow(() -> ApiException.validation(Map.of("calendarAccountId", "does not exist"))));
                a.setExternalId(null);   // the key of an .ics import has no meaning at the provider
            } else if (!a.getCalendarAccount().getId().equals(r.calendarAccountId())) {
                throw ApiException.validation(Map.of("calendarAccountId", "cannot be changed"));
            }
        }
        a.setTitle(r.title().trim());
        a.setDescription(blankToNull(r.description()));
        a.setLocation(blankToNull(r.location()));
        a.schedule(r.startAt(), r.endAt());
        a.setAllDay(Boolean.TRUE.equals(r.allDay()));
        a.changedLocally();
        return toResponse(appointments.saveAndFlush(a));
    }

    private Appointment require(UUID userId, UUID id) {
        return appointments.findByIdAndUserIdAndDeletedAtIsNull(id, userId)
                .orElseThrow(() -> ApiException.notFound("Appointment"));
    }

    private User requireUser(UUID userId) {
        return users.findById(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.UNAUTHENTICATED, "Account no longer exists"));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    public static AppointmentResponse toResponse(Appointment a) {
        return new AppointmentResponse(a.getId(),
                a.getCalendarAccount() == null ? null : a.getCalendarAccount().getId(), a.getTitle(),
                a.getDescription(), a.getLocation(), a.getStartAt(), a.getEndAt(), a.isAllDay(),
                a.isLocallyModified(), a.hasConflict(), a.getVersion());
    }
}
