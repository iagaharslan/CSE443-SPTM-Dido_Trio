package edu.gtu.sptm.application.progress;

import edu.gtu.sptm.application.progress.ProgressDtos.AchievementResponse;
import edu.gtu.sptm.application.progress.ProgressDtos.CompletedTask;
import edu.gtu.sptm.application.progress.ProgressDtos.Period;
import edu.gtu.sptm.application.progress.ProgressDtos.ProgressReport;
import edu.gtu.sptm.application.progress.ProgressDtos.TimeShare;
import edu.gtu.sptm.application.progress.ProgressDtos.TrendPoint;
import edu.gtu.sptm.application.user.UserService;
import edu.gtu.sptm.common.error.ApiException;
import edu.gtu.sptm.domain.model.Achievement;
import edu.gtu.sptm.domain.model.Context;
import edu.gtu.sptm.domain.model.SubMission;
import edu.gtu.sptm.domain.model.Task;
import edu.gtu.sptm.persistence.AchievementRepository;
import edu.gtu.sptm.persistence.ContextRepository;
import edu.gtu.sptm.persistence.ReportQueries;
import edu.gtu.sptm.persistence.ReportQueries.TimeRow;
import edu.gtu.sptm.persistence.SubMissionRepository;
import edu.gtu.sptm.persistence.TaskRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Control object of UC-16 View Progress Report (RAD Table 6: ReportControl; FR-45, FR-46). */
@Service
@Transactional(readOnly = true)
public class ReportService {

    private final TaskRepository tasks;
    private final SubMissionRepository subMissions;
    private final ContextRepository contexts;
    private final AchievementRepository achievements;
    private final ReportQueries queries;
    private final UserService users;
    private final Clock clock;

    public ReportService(TaskRepository tasks, SubMissionRepository subMissions, ContextRepository contexts,
                         AchievementRepository achievements, ReportQueries queries, UserService users, Clock clock) {
        this.tasks = tasks;
        this.subMissions = subMissions;
        this.contexts = contexts;
        this.achievements = achievements;
        this.queries = queries;
        this.users = users;
        this.clock = clock;
    }

    /** @param date any day of the wanted period; null means today in the User's time zone */
    public ProgressReport generate(UUID userId, Period period, LocalDate date) {
        ZoneId zone = users.zoneOf(userId);
        LocalDate day = date == null ? LocalDate.now(clock.withZone(zone)) : date;
        return switch (period) {
            case DAY -> build(userId, zone, day, day.plusDays(1), day.minusDays(1));
            case WEEK -> {
                LocalDate monday = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                yield build(userId, zone, monday, monday.plusWeeks(1), monday.minusWeeks(1));
            }
            case MONTH -> {
                LocalDate first = day.withDayOfMonth(1);
                yield build(userId, zone, first, first.plusMonths(1), first.minusMonths(1));
            }
        };
    }

    /** The last 7 days including today, for the Weekly Review (UC-12 step 5). */
    public ProgressReport lastSevenDays(UUID userId) {
        ZoneId zone = users.zoneOf(userId);
        LocalDate tomorrow = LocalDate.now(clock.withZone(zone)).plusDays(1);
        return build(userId, zone, tomorrow.minusDays(7), tomorrow, tomorrow.minusDays(14));
    }

    /** FR-45: the achievement log, newest first; both borders are optional. */
    public List<AchievementResponse> achievements(UUID userId, Instant from, Instant to) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw ApiException.validation(Map.of("to", "must be after from"));
        }
        return achievements.findByUserIdOrderByAchievedAtDesc(userId).stream()
                .filter(a -> from == null || !a.getAchievedAt().isBefore(from))
                .filter(a -> to == null || a.getAchievedAt().isBefore(to))
                .map(ReportService::toResponse)
                .toList();
    }

    private ProgressReport build(UUID userId, ZoneId zone, LocalDate from, LocalDate toExclusive,
                                 LocalDate previousFrom) {
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = toExclusive.atStartOfDay(zone).toInstant();
        Instant now = clock.instant();

        List<Task> completed = tasks.findCompletedBetween(userId, start, end);
        List<TimeRow> perSubMission = queries.secondsPerSubMission(userId, start, end, now);
        List<TimeRow> perContext = queries.secondsPerContext(userId, start, end, now);
        long trackedSeconds = perSubMission.stream().mapToLong(TimeRow::seconds).sum();

        Map<UUID, String> subMissionNames = subMissions.findAllById(ids(perSubMission)).stream()
                .collect(Collectors.toMap(SubMission::getId, SubMission::getTitle));
        Map<UUID, String> contextNames = contexts.findAllById(ids(perContext)).stream()
                .collect(Collectors.toMap(Context::getId, Context::getName));

        return new ProgressReport(from, toExclusive.minusDays(1), zone.getId(), completed.size(),
                tasks.countCompletedBetween(userId, previousFrom.atStartOfDay(zone).toInstant(), start),
                completed.stream().map(t -> new CompletedTask(t.getId(), t.getTitle(),
                        t.getSubMission() == null ? null : t.getSubMission().getId(), t.getCompletedAt())).toList(),
                trend(completed, zone, from, toExclusive),
                Math.round(trackedSeconds / 60.0),
                shares(perSubMission, trackedSeconds, subMissionNames::get),
                shares(perContext, trackedSeconds, contextNames::get));
    }

    /** Every hour or day of the period is present, also with 0, so the chart needs no gap filling. */
    private static List<TrendPoint> trend(List<Task> completed, ZoneId zone, LocalDate from, LocalDate toExclusive) {
        TreeMap<Instant, Long> buckets = new TreeMap<>();
        if (from.plusDays(1).equals(toExclusive)) {
            Instant end = toExclusive.atStartOfDay(zone).toInstant();
            for (Instant t = from.atStartOfDay(zone).toInstant(); t.isBefore(end); t = t.plus(1, ChronoUnit.HOURS)) {
                buckets.put(t, 0L);
            }
        } else {
            for (LocalDate d = from; d.isBefore(toExclusive); d = d.plusDays(1)) {
                buckets.put(d.atStartOfDay(zone).toInstant(), 0L);
            }
        }
        for (Task t : completed) {
            buckets.merge(buckets.floorKey(t.getCompletedAt()), 1L, Long::sum);
        }
        List<TrendPoint> points = new ArrayList<>();
        buckets.forEach((start, count) -> points.add(new TrendPoint(start, count)));
        return points;
    }

    private static List<TimeShare> shares(List<TimeRow> rows, long totalSeconds, Function<UUID, String> name) {
        return rows.stream()
                .filter(r -> r.seconds() > 0)
                .sorted(Comparator.comparingLong(TimeRow::seconds).reversed())
                .map(r -> new TimeShare(r.groupId(), r.groupId() == null ? null : name.apply(r.groupId()),
                        Math.round(r.seconds() / 60.0), (int) Math.round(100.0 * r.seconds() / totalSeconds)))
                .toList();
    }

    /** Ids come from rows that were already filtered by the owner (NFR-27). */
    private static List<UUID> ids(List<TimeRow> rows) {
        return rows.stream().map(TimeRow::groupId).filter(java.util.Objects::nonNull).toList();
    }

    public static AchievementResponse toResponse(Achievement a) {
        return new AchievementResponse(a.getId(), a.getTask() == null ? null : a.getTask().getId(),
                a.getSubMission() == null ? null : a.getSubMission().getId(), a.getTitle(), a.getAchievedAt(),
                a.getNote());
    }
}
