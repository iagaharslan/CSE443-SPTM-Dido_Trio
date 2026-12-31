import { useMemo, useState } from "react";
import Icon from "./Icon";
import { isoDate, Task } from "./TaskDrawer";

type CalendarTab = "Day" | "Week" | "Month";

type CalendarEvent = {
  id: string;
  title: string;
  time: string;
  duration: string;
  provider: "Google" | "Apple" | "Outlook";
  type: "meeting" | "focus" | "personal" | "work";
  dayIndex: number; // 0 = Mon, 1 = Tue, etc.
};

const initialEvents: CalendarEvent[] = [
  { id: "e1", title: "Weekly planning", time: "09:00", duration: "45m", provider: "Google", type: "work", dayIndex: 0 },
  { id: "e2", title: "Design critique", time: "11:00", duration: "45m", provider: "Google", type: "meeting", dayIndex: 1 },
  { id: "e3", title: "Product narrative", time: "14:00", duration: "60m", provider: "Google", type: "focus", dayIndex: 1 },
  { id: "e4", title: "Health check", time: "13:00", duration: "30m", provider: "Apple", type: "personal", dayIndex: 2 },
  { id: "e5", title: "Research playback", time: "11:30", duration: "45m", provider: "Outlook", type: "meeting", dayIndex: 3 },
  { id: "e6", title: "Weekly review", time: "09:00", duration: "30m", provider: "Google", type: "focus", dayIndex: 4 },
];

type Props = {
  tasks: Task[];
  openTask: (draft?: Partial<Task>) => void;
  onFollowUp: (eventTitle: string, provider: string) => void;
  showToast: (toast: { title: string; message: string }) => void;
  onOpenSettings?: () => void;
  language?: "en" | "tr";
};

function parseMinutes(timeStr: string): number {
  const [h, m] = timeStr.split(":").map(Number);
  if (Number.isNaN(h)) return 9 * 60;
  return h * 60 + (Number.isNaN(m) ? 0 : m);
}

function parseDurationMinutes(dur: string): number {
  const match = dur.match(/(\d+)/);
  return match ? Math.max(30, parseInt(match[1], 10)) : 45;
}

function toIso(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

export default function CalendarView({ tasks, openTask, onFollowUp, showToast, onOpenSettings, language = "en" }: Props) {
  const [tab, setTab] = useState<CalendarTab>("Week");
  const [providerSync, setProviderSync] = useState<"Google" | "Apple" | "Outlook">("Google");
  const [syncing, setSyncing] = useState(false);

  const locale = language === "tr" ? "tr-TR" : "en-US";
  const now = useMemo(() => new Date(), []);
  const todayIso = isoDate(0);

  const tzLabel = useMemo(() => {
    const offsetHours = -Math.round(now.getTimezoneOffset() / 60);
    return `GMT${offsetHours >= 0 ? `+${offsetHours}` : offsetHours}`;
  }, [now]);

  const todayFormatted = useMemo(() => {
    return now.toLocaleDateString(locale, { weekday: "long", day: "numeric", month: "long" });
  }, [now, locale]);

  const monthTitle = useMemo(() => {
    return now.toLocaleDateString(locale, { month: "long", year: "numeric" });
  }, [now, locale]);

  const weekDays = useMemo(() => {
    const dayOfWeek = now.getDay(); // 0=Sun..6=Sat
    const diffToMon = dayOfWeek === 0 ? -6 : 1 - dayOfWeek;
    return Array.from({ length: 5 }, (_, i) => {
      const d = new Date(now);
      d.setDate(now.getDate() + diffToMon + i);
      const iso = toIso(d);
      return {
        day: d.toLocaleDateString(locale, { weekday: "short" }),
        date: String(d.getDate()),
        iso,
        isToday: iso === todayIso,
      };
    });
  }, [now, locale, todayIso]);

  const todayWeekdayIndex = useMemo(() => {
    const idx = weekDays.findIndex((d) => d.isToday);
    return idx >= 0 ? idx : 0;
  }, [weekDays]);

  const monthDays = useMemo(() => {
    const year = now.getFullYear();
    const month = now.getMonth();
    const firstDay = new Date(year, month, 1);
    const totalDays = new Date(year, month + 1, 0).getDate();
    const leadingBlanks = (firstDay.getDay() + 6) % 7; // Monday = 0
    const cells: { dayNum: number | null; iso: string; isToday: boolean }[] = [];
    for (let i = 0; i < leadingBlanks; i++) {
      cells.push({ dayNum: null, iso: `blank-${i}`, isToday: false });
    }
    for (let d = 1; d <= totalDays; d++) {
      const iso = `${year}-${String(month + 1).padStart(2, "0")}-${String(d).padStart(2, "0")}`;
      cells.push({ dayNum: d, iso, isToday: iso === todayIso });
    }
    return cells;
  }, [now, todayIso]);

  // Scheduled tasks from the unified tasks list that have due date & time
  const scheduledTasks = useMemo(() => {
    return tasks.filter((t) => !t.archived && t.dueTime);
  }, [tasks]);

  const handleSync = () => {
    setSyncing(true);
    setTimeout(() => {
      setSyncing(false);
      showToast({
        title: `${providerSync} Calendar synced`,
        message: "Bidirectional sync complete · all appointments are up to date.",
      });
    }, 900);
  };

  return (
    <div className="workspace-view">
      <section className="page-intro">
        <div>
          <span className="eyebrow">Calendar + agenda</span>
          <h1>Time, made intentional.</h1>
          <p>Appointments and next actions share one trusted timeline.</p>
        </div>
        <div className="calendar-actions">
          <button
            type="button"
            className={`sync-badge ${syncing ? "is-syncing" : ""}`}
            onClick={handleSync}
            title="Click to sync calendar now"
          >
            <i />
            <span>{syncing ? "Syncing..." : `${providerSync} synced`}</span>
          </button>
          <button
            type="button"
            className="primary-button"
            onClick={() => openTask({ dueDate: todayIso, dueTime: "10:00", kind: "meeting" })}
          >
            <Icon name="plus" /> New event
          </button>
        </div>
      </section>

      <div className="view-toolbar">
        <div className="segmented compact-tabs" role="tablist" aria-label="Calendar view options">
          {(["Day", "Week", "Month"] as CalendarTab[]).map((t) => (
            <button
              type="button"
              role="tab"
              aria-selected={tab === t}
              key={t}
              className={tab === t ? "active" : ""}
              onClick={() => setTab(t)}
            >
              {t}
            </button>
          ))}
        </div>

        <div className="filter-row">
          <button
            type="button"
            className="calendar-today-btn"
            onClick={() => showToast({ title: "Navigated to Today", message: "Viewing today's schedule." })}
          >
            Today
          </button>
          <div className="calendar-provider-select">
            <label htmlFor="calendar-provider-input" className="sr-only">Calendar Provider</label>
            <select
              id="calendar-provider-input"
              value={providerSync}
              onChange={(e) => setProviderSync(e.target.value as "Google" | "Apple" | "Outlook")}
              aria-label="Calendar Provider"
            >
              <option value="Google">Google Calendar</option>
              <option value="Apple">Apple Calendar</option>
              <option value="Outlook">Microsoft Outlook</option>
            </select>
          </div>
          {onOpenSettings && (
            <button
              type="button"
              className="icon-button"
              onClick={onOpenSettings}
              title="Manage connected calendars in Settings"
              aria-label="Manage connected calendars in Settings"
            >
              <Icon name="settings" size={15} />
            </button>
          )}
        </div>
      </div>

      {/* Week View */}
      {tab === "Week" && (
        <section className="panel calendar-board" aria-label="Weekly Calendar Board">
          <div className="calendar-header">
            <span>{tzLabel}</span>
            {weekDays.map((d) => (
              <div className={d.isToday ? "today" : ""} key={d.iso}>
                <small>{d.day}</small>
                <strong>{d.date}</strong>
              </div>
            ))}
          </div>

          <div className="calendar-body">
            <div className="times">
              {["08:00", "10:00", "12:00", "14:00", "16:00", "18:00"].map((t) => (
                <span key={t}>{t}</span>
              ))}
            </div>

            {weekDays.map((d, dayIndex) => {
              const dayEvents = initialEvents.filter((e) => e.dayIndex === dayIndex);
              const dayTasks = scheduledTasks.filter(
                (t) => t.dueDate === d.iso && !dayEvents.some((e) => e.title.toLowerCase() === t.title.toLowerCase())
              );

              type PositionedBlock = {
                id: string;
                title: string;
                subtitle: string;
                startMins: number;
                durationMins: number;
                className: string;
                isMeeting?: boolean;
                provider?: string;
                taskId?: string;
                col: number;
                totalCols: number;
              };

              const rawBlocks: PositionedBlock[] = [
                ...dayEvents.map((evt) => ({
                  id: evt.id,
                  title: evt.title,
                  subtitle: `${evt.time} · ${evt.provider}`,
                  startMins: parseMinutes(evt.time),
                  durationMins: parseDurationMinutes(evt.duration),
                  className: `event ${evt.type}`,
                  isMeeting: evt.type === "meeting",
                  provider: evt.provider,
                  col: 0,
                  totalCols: 1,
                })),
                ...dayTasks.map((task) => ({
                  id: task.id,
                  title: task.title,
                  subtitle: `${task.dueTime} · ${task.effort}m`,
                  startMins: parseMinutes(task.dueTime),
                  durationMins: Math.max(30, task.effort || 30),
                  className: "event task-event",
                  taskId: task.id,
                  col: 0,
                  totalCols: 1,
                })),
              ].sort((a, b) => a.startMins - b.startMins);

              // Assign side-by-side columns for overlapping blocks (within 75 mins window)
              const clusters: PositionedBlock[][] = [];
              for (const blk of rawBlocks) {
                const lastCluster = clusters[clusters.length - 1];
                if (
                  lastCluster &&
                  lastCluster.some((other) => Math.abs(other.startMins - blk.startMins) < 75)
                ) {
                  lastCluster.push(blk);
                } else {
                  clusters.push([blk]);
                }
              }
              for (const cluster of clusters) {
                cluster.forEach((blk, idx) => {
                  blk.col = idx;
                  blk.totalCols = cluster.length;
                });
              }

              const startHourMins = 8 * 60; // 08:00
              const totalSpanMins = 11 * 60; // 08:00 to 19:00

              return (
                <div className={`day-column ${d.isToday ? "today" : ""}`} key={d.iso}>
                  {rawBlocks.map((blk) => {
                    const clampedStart = Math.max(startHourMins, Math.min(17.5 * 60, blk.startMins));
                    const topPct = ((clampedStart - startHourMins) / totalSpanMins) * 100;
                    const widthPct = 100 / blk.totalCols;
                    const leftPct = blk.col * widthPct;

                    return (
                      <div
                        key={blk.id}
                        className={blk.className}
                        style={{
                          top: `${topPct}%`,
                          left: `calc(${leftPct}% + 3px)`,
                          width: `calc(${widthPct}% - 6px)`,
                          right: "auto",
                        }}
                        onClick={blk.taskId ? () => openTask({ id: blk.taskId }) : undefined}
                        role={blk.taskId ? "button" : undefined}
                        tabIndex={blk.taskId ? 0 : undefined}
                      >
                        <strong>{blk.title}</strong>
                        <small>{blk.subtitle}</small>
                        {blk.isMeeting && blk.provider && (
                          <button
                            type="button"
                            onClick={(e) => {
                              e.stopPropagation();
                              onFollowUp(blk.title, blk.provider!);
                            }}
                            title="Create a follow-up task from this meeting"
                          >
                            + Follow-up
                          </button>
                        )}
                      </div>
                    );
                  })}
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* Day View */}
      {tab === "Day" && (
        <section className="panel day-agenda-board">
          <div className="day-agenda-head">
            <div>
              <span className="eyebrow">{todayFormatted}</span>
              <h2>Today’s Complete Timeline</h2>
            </div>
            <div className="day-agenda-stats">
              <span>{initialEvents.filter((e) => e.dayIndex === todayWeekdayIndex).length} Meetings</span>
              <span>{scheduledTasks.filter((t) => t.dueDate === todayIso).length} Scheduled Tasks</span>
            </div>
          </div>

          <div className="day-timeline-list">
            {[
              ...initialEvents
                .filter((e) => e.dayIndex === todayWeekdayIndex)
                .map((e) => ({
                  id: e.id,
                  time: e.time,
                  title: e.title,
                  type: e.type,
                  detail: `${e.provider} · ${e.duration}`,
                  isMeeting: e.type === "meeting",
                  provider: e.provider,
                  taskId: null as string | null,
                })),
              ...scheduledTasks
                .filter(
                  (t) =>
                    t.dueDate === todayIso &&
                    !initialEvents.some((e) => e.title.toLowerCase() === t.title.toLowerCase())
                )
                .map((t) => ({
                  id: t.id,
                  time: t.dueTime,
                  title: t.title,
                  type: t.kind,
                  detail: `${t.location || t.context || "Scheduled"} · ${t.effort}m`,
                  isMeeting: false,
                  provider: null,
                  taskId: t.id,
                })),
            ]
              .sort((a, b) => a.time.localeCompare(b.time))
              .map((slot) => (
                <div className={`timeline-row ${slot.type}`} key={slot.id}>
                  <time>{slot.time}</time>
                  <div className="timeline-node" />
                  <div className="timeline-content">
                    <strong>{slot.title}</strong>
                    <small>{slot.detail}</small>
                  </div>
                  {slot.isMeeting && slot.provider && (
                    <button
                      type="button"
                      className="followup-chip"
                      onClick={() => onFollowUp(slot.title, slot.provider!)}
                    >
                      + Follow-up task
                    </button>
                  )}
                  {slot.taskId && (
                    <button
                      type="button"
                      className="view-task-link"
                      onClick={() => openTask({ id: slot.taskId! })}
                    >
                      View
                    </button>
                  )}
                </div>
              ))}
          </div>
        </section>
      )}

      {/* Month View */}
      {tab === "Month" && (
        <section className="panel month-calendar-board">
          <div className="month-head">
            <h2>{monthTitle}</h2>
            <div className="month-legend">
              <span><i className="meeting-dot" /> Meetings</span>
              <span><i className="task-dot" /> Tasks</span>
              <span><i className="focus-dot" /> Focus</span>
            </div>
          </div>

          <div className="month-grid">
            {["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"].map((w) => (
              <div className="month-weekday" key={w}>
                {w}
              </div>
            ))}

            {monthDays.map((cell) => {
              if (cell.dayNum === null) {
                return <div className="month-cell is-blank" key={cell.iso} />;
              }
              const cellTasks = scheduledTasks.filter((t) => t.dueDate === cell.iso);
              const weekMatchIdx = weekDays.findIndex((wd) => wd.iso === cell.iso);
              const cellEvents = weekMatchIdx >= 0 ? initialEvents.filter((e) => e.dayIndex === weekMatchIdx) : [];
              const hasMeeting = cellEvents.some((e) => e.type === "meeting");
              const hasFocus = cellEvents.some((e) => e.type === "focus");
              const hasTask = cellTasks.length > 0;

              return (
                <div className={`month-cell ${cell.isToday ? "today" : ""}`} key={cell.iso}>
                  <div className="cell-num">{cell.dayNum}</div>
                  {(hasMeeting || hasTask || hasFocus) && (
                    <div className="cell-events">
                      {hasMeeting && <span className="dot meeting" title="Scheduled meeting" />}
                      {hasTask && <span className="dot task" title={`${cellTasks.length} task${cellTasks.length === 1 ? "" : "s"} scheduled`} />}
                      {hasFocus && <span className="dot focus" title="Focus block" />}
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        </section>
      )}
    </div>
  );
}
