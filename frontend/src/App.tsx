import { FormEvent, KeyboardEvent as ReactKeyboardEvent, ReactNode, useEffect, useMemo, useState } from "react";
import Icon, { IconName } from "./Icon";
import MissionsView, { initialMission, MissionState } from "./MissionsView";
import TaskDrawer, { contexts as initialContextsList, Quadrant, quadrantInfo, Task, createTask, isoDate, statusInfo, uid } from "./TaskDrawer";

import CalendarView from "./CalendarView";
import InboxView from "./InboxView";
import MatrixView from "./MatrixView";
import SettingsModal, {
  CalendarAccount,
  NotificationSettings,
  ProductivitySettings,
  UserProfile,
  initialCalendarAccounts,
  initialNotifications,
  initialProductivity,
  initialProfile,
} from "./SettingsModal";

type OpenTask = (draft?: Partial<Task>) => void;

const nav = [
  ["home", "Today"],
  ["inbox", "Inbox", "7"],
  ["matrix", "Covey Matrix"],
  ["calendar", "Calendar"],
  ["target", "Missions"],
  ["review", "Weekly review"],
  ["insights", "Insights"],
] as const;

const initialTasks: Task[] = [
  createTask({
    id: "t1",
    dueDate: isoDate(0),
    dueTime: "09:00",
    title: "Refine Q3 product narrative",
    description: "Tighten the story for the leadership offsite.",
    location: "Studio desk",
    context: "@focus",
    effort: 60,
    kind: "work",
    status: "in-progress",
    mission: "Creative leadership",
    subMission: "Product strategy",
    quadrant: "q2",
    tags: ["deep-work", "strategy"],
    timeSpent: 25,
    reminder: "15m",
    checklist: [
      { id: "c1", text: "Review customer evidence", done: true },
      { id: "c2", text: "Outline the core argument", done: false },
      { id: "c3", text: "Share draft with Mia", done: false },
    ],
  }),
  createTask({
    id: "t2",
    dueDate: isoDate(0),
    dueTime: "11:00",
    title: "Design critique with product team",
    description: "Review component tokens and feedback on the new interaction model.",
    location: "Google Meet",
    context: "@work",
    effort: 45,
    kind: "meeting",
    status: "not-started",
    mission: "Creative leadership",
    subMission: "Team mentoring",
    quadrant: "q1",
    reminder: "15m",
  }),
  createTask({
    id: "t3",
    dueDate: isoDate(0),
    dueTime: "14:30",
    title: "Book annual health check",
    description: "Schedule appointment with Dr. Chen at Downtown Clinic.",
    location: "Downtown Clinic",
    context: "@calls",
    effort: 10,
    kind: "personal",
    status: "completed",
    mission: "Wellbeing",
    subMission: "Health check-ups",
    quadrant: "q2",
    timeSpent: 10,
  }),
  createTask({
    id: "t4",
    dueDate: isoDate(0),
    dueTime: "16:00",
    title: "Review tomorrow's priorities",
    description: "Close open loops and define top 3 outcomes for tomorrow.",
    context: "@focus",
    effort: 20,
    kind: "review",
    status: "not-started",
    mission: "Creative leadership",
    quadrant: "q2",
    reminder: "at-time",
  }),
  createTask({
    id: "t5",
    dueDate: "",
    dueTime: "",
    title: "Clarify travel options for October",
    description: "Just captured · needs clarification",
    context: "@computer",
    effort: 30,
    kind: "personal",
    status: "not-started",
    mission: "Family",
    subMission: "Partner time",
    quadrant: "q2",
  }),
  createTask({
    id: "t6",
    dueDate: isoDate(0),
    dueTime: "17:30",
    title: "Send revised contract to Jordan",
    description: "Legal approved the terms, attach PDF and send final copy.",
    context: "@work",
    effort: 15,
    kind: "work",
    status: "not-started",
    mission: "Creative leadership",
    quadrant: "q1",
  }),
  createTask({
    id: "t7",
    dueDate: isoDate(3),
    dueTime: "12:00",
    title: "Compare family insurance plans",
    description: "Evaluate vision and dental additions for next year.",
    context: "@home",
    effort: 45,
    kind: "personal",
    status: "not-started",
    mission: "Family",
    subMission: "Home projects",
    quadrant: "q2",
  }),
  createTask({
    id: "t8",
    dueDate: isoDate(1),
    dueTime: "10:00",
    title: "Ask Mia for research summary",
    description: "Waiting on participant interview findings before wireframing.",
    context: "@calls",
    effort: 15,
    kind: "work",
    status: "in-progress",
    mission: "Creative leadership",
    subMission: "Team mentoring",
    quadrant: "q3",
  }),
  createTask({
    id: "t9",
    dueDate: "",
    dueTime: "",
    title: "Tidy saved articles & references",
    description: "Archive read bookmarks and organize Notion library.",
    context: "@computer",
    effort: 30,
    kind: "personal",
    status: "deferred",
    mission: "Creative leadership",
    subMission: "Writing & speaking",
    quadrant: "q4",
  }),
  createTask({
    id: "t10",
    dueDate: isoDate(4),
    dueTime: "09:00",
    title: "Weekly planning reset",
    description: "Review horizons and calibrate weekly commitments.",
    context: "@focus",
    effort: 30,
    kind: "review",
    status: "not-started",
    mission: "Creative leadership",
    quadrant: "q2",
  }),
];

function taskMeta(task: Task) {
  const parts = [task.location || task.context, `${task.effort} min`];
  if (task.checklist.length) parts.push(`${task.checklist.filter((c) => c.done).length}/${task.checklist.length} steps`);
  if (task.status === "deferred" || task.status === "in-progress") parts.push(statusInfo[task.status]);
  return parts.filter(Boolean).join(" · ");
}

const quadrants: { q: Quadrant; title: string; color: string; tag: string }[] = [
  { q: "q1", title: "Do now", color: "coral", tag: "Due today" },
  { q: "q2", title: "Schedule", color: "mustard", tag: "This week" },
  { q: "q3", title: "Delegate", color: "blue", tag: "At work" },
  { q: "q4", title: "Limit", color: "gray", tag: "Someday" },
];

function PageIntro({ eyebrow, title, copy, action }: { eyebrow: string; title: string; copy: string; action?: ReactNode }) {
  return <section className="page-intro"><div><span className="eyebrow">{eyebrow}</span><h1>{title}</h1><p>{copy}</p></div>{action}</section>;
}

function formatShortMonthYear(iso: string, language: "en" | "tr" = "en") {
  return new Date(iso + "T00:00").toLocaleDateString(language === "tr" ? "tr-TR" : "en-US", { month: "short", year: "numeric" });
}

function ReviewView({
  onOpenMissions,
  inboxCount,
  waitingCount,
  mission,
  language,
}: {
  onOpenMissions?: () => void;
  inboxCount: number;
  waitingCount: number;
  mission: MissionState;
  language: "en" | "tr";
}) {
  const [step, setStep] = useState(1);
  const [checks, setChecks] = useState([true, inboxCount === 0, false, false]);
  const labels = ["Collect loose notes and papers", "Get Inbox to zero", "Review waiting-for items", "Review upcoming calendar"];
  const recentVersions = mission.versions.slice(0, 3);
  const areaSummary = mission.areas.map((a) => a.name).join(" · ");

  return <div className="workspace-view">
    <PageIntro eyebrow="GTD weekly review" title="Get clear. Get current. Get creative." copy="A guided reset to reconnect your commitments with your mission." action={<span className="review-time"><Icon name="clock" /> About 25 minutes</span>} />
    <section className="review-layout">
      <aside className="review-steps">{["Get clear", "Get current", "Get creative", "Reflect"].map((item, i) => <button className={step === i + 1 ? "active" : step > i + 1 ? "done" : ""} onClick={() => setStep(i + 1)} key={item}><b>{step > i + 1 ? "✓" : i + 1}</b><span><strong>{item}</strong><small>{["Gather and process", "Review every horizon", "Imagine new possibilities", "Reconnect with mission"][i]}</small></span></button>)}</aside>
      <section className="panel review-work">
        <div className="review-progress"><span>Step {step} of 4</span><div><i style={{ width: `${step * 25}%` }} /></div><strong>{step * 25}%</strong></div>
        <span className="eyebrow">{["Capture everything", "Review your system", "Think beyond the list", "Mission alignment"][step - 1]}</span>
        <h2>{["Clear the decks", "Bring everything up to date", "Make room for possibility", "Notice what has changed"][step - 1]}</h2>
        <p>Complete each prompt thoughtfully. Your progress is saved automatically.</p>
        <div className="review-checks">
          {labels.map((label, i) => (
            <label key={label}>
              <input type="checkbox" checked={checks[i]} onChange={() => setChecks((all) => all.map((value, index) => index === i ? !value : value))} />
              <span>
                <strong>{label}</strong>
                <small>
                  {i === 1
                    ? `${inboxCount} item${inboxCount === 1 ? "" : "s"} remaining`
                    : i === 2
                    ? `${waitingCount} delegated commitment${waitingCount === 1 ? "" : "s"}`
                    : "Suggested review item"}
                </small>
              </span>
            </label>
          ))}
        </div>
        <div className="reflection"><span>Weekly reflection</span><textarea placeholder="What worked well? What would make next week feel more aligned?" /></div>
        <div className="review-nav"><button className="ghost-button" disabled={step === 1} onClick={() => setStep(step - 1)}>Back</button><button className="primary-button" onClick={() => setStep(Math.min(4, step + 1))}>{step === 4 ? "Complete review" : "Continue"}</button></div>
      </section>
      <aside className="panel version-card">
        <span className="eyebrow">Mission history</span>
        <h3>Your compass evolves</h3>
        <p>Review how your language and priorities have shifted.</p>
        {recentVersions.map((v, i) => {
          const title = `${i === 0 ? "Current" : `Version ${mission.versions.length - i}`} · ${formatShortMonthYear(v.date, language)}`;
          return (
            <button key={v.id} onClick={onOpenMissions}>
              <span>
                <strong>{title}</strong>
                <small>{i === 0 ? areaSummary : v.note}</small>
              </span>
              <Icon name="chevron" />
            </button>
          );
        })}
        <button className="secondary-button" onClick={onOpenMissions}>Edit mission statement</button>
      </aside>
    </section>
  </div>;
}

function InsightsView({
  tasks,
  mission,
  onOpenMatrix,
}: {
  tasks: Task[];
  mission: MissionState;
  onOpenMatrix: () => void;
}) {
  const [range, setRange] = useState<"Month" | "Week" | "Day">("Week");

  const liveTasks = useMemo(() => tasks.filter((t) => !t.archived), [tasks]);
  const completedCount = useMemo(() => liveTasks.filter((t) => t.status === "completed").length, [liveTasks]);
  const q2Minutes = useMemo(
    () => liveTasks.filter((t) => t.quadrant === "q2").reduce((s, t) => s + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0),
    [liveTasks]
  );
  const totalMinutes = useMemo(
    () => liveTasks.reduce((s, t) => s + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0),
    [liveTasks]
  );
  const baseAlignment = totalMinutes > 0 ? Math.round((q2Minutes / totalMinutes) * 100) : 68;

  const rangeConfig = useMemo(() => {
    const formatHrs = (mins: number) => {
      const h = Math.floor(mins / 60);
      const m = mins % 60;
      return h > 0 ? `${h}h${m > 0 ? ` ${m}m` : ""}` : `${m}m`;
    };
    if (range === "Month") {
      return {
        metrics: [
          [`${Math.min(98, baseAlignment + 6)}%`, "Mission alignment", "+11%"],
          [String(completedCount + 28), "Tasks completed", "+9"],
          [formatHrs(q2Minutes * 4), "Q2 investment", "+4.5h"],
          ["16 days", "Focus streak", "Best: 19"],
        ],
        bars: [
          ["W1", 58, 24],
          ["W2", 68, 20],
          ["W3", 74, 16],
          ["W4", 82, 14],
        ] as [string, number, number][],
      };
    }
    if (range === "Day") {
      const todayCompleted = liveTasks.filter((t) => t.status === "completed" && t.dueDate === isoDate(0)).length;
      return {
        metrics: [
          [`${baseAlignment}%`, "Mission alignment", "Today"],
          [String(todayCompleted), "Tasks completed", "Today"],
          [formatHrs(Math.round(q2Minutes / 3)), "Q2 investment", "On track"],
          ["4 days", "Focus streak", "Active"],
        ],
        bars: [
          ["9am", 65, 25],
          ["11am", 40, 45],
          ["1pm", 70, 15],
          ["3pm", 80, 12],
          ["5pm", 45, 20],
        ] as [string, number, number][],
      };
    }
    return {
      metrics: [
        [`${baseAlignment}%`, "Mission alignment", "+8%"],
        [String(completedCount + 6), "Tasks completed", "+4"],
        [formatHrs(q2Minutes), "Q2 investment", "+1.2h"],
        ["4 days", "Focus streak", "Best: 9"],
      ],
      bars: [
        ["Mon", 42, 22],
        ["Tue", 62, 18],
        ["Wed", 48, 30],
        ["Thu", 75, 12],
        ["Fri", 55, 25],
        ["Sat", 34, 10],
        ["Sun", 28, 8],
      ] as [string, number, number][],
    };
  }, [range, baseAlignment, completedCount, q2Minutes, liveTasks]);

  const areaProgress = useMemo(() => {
    return mission.areas.map((area) => {
      const areaTasks = liveTasks.filter((t) => t.mission === area.name);
      const pct = areaTasks.length
        ? Math.round((areaTasks.filter((t) => t.status === "completed").length / areaTasks.length) * 100)
        : 0;
      return { name: area.name, pct };
    });
  }, [mission.areas, liveTasks]);

  return <div className="workspace-view">
    <PageIntro
      eyebrow="Achievement tracking"
      title="Progress with perspective."
      copy="See where your time went and whether it moved your mission forward."
      action={
        <div className="segmented compact-tabs" role="tablist" aria-label="Insights timeframe">
          {(["Month", "Week", "Day"] as const).map((r) => (
            <button
              type="button"
              role="tab"
              aria-selected={range === r}
              key={r}
              className={range === r ? "active" : ""}
              onClick={() => setRange(r)}
            >
              {r}
            </button>
          ))}
        </div>
      }
    />
    <div className="metric-grid">{rangeConfig.metrics.map((m, i) => <article className="panel metric" key={m[1]}><span className={`metric-icon m${i}`}><Icon name={i === 0 ? "target" : i === 1 ? "check" : i === 2 ? "clock" : "sun"} /></span><div><strong>{m[0]}</strong><span>{m[1]}</span></div><em>{m[2]}</em></article>)}</div>
    <div className="insights-grid">
      <section className="panel chart-panel">
        <div className="panel-heading">
          <div><span className="eyebrow">Time allocation · {range}</span><h2>Energy by quadrant</h2></div>
          <button type="button" className="icon-button" aria-label="Open Covey Matrix" title="View Covey Matrix" onClick={onOpenMatrix}><Icon name="more" /></button>
        </div>
        <div className="bar-chart">{rangeConfig.bars.map(d => <div key={d[0]}><div><i style={{ height: `${d[1]}%` }} /><b style={{ height: `${d[2]}%` }} /></div><span>{d[0]}</span></div>)}</div>
        <div className="chart-legend"><span><i /> Q2 · Important</span><span><i /> Q1 · Urgent</span></div>
      </section>
      <section className="panel mission-progress">
        <span className="eyebrow">Focus areas</span>
        <h2>Mission progress</h2>
        {areaProgress.map(m => <div className="mission-bar" key={m.name}><p><span>{m.name}</span><strong>{m.pct}%</strong></p><div><i style={{ width: `${m.pct}%` }} /></div></div>)}
        <div className="milestone"><Icon name="target" /><span><strong>Milestone reached</strong><small>12 weeks of intentional Q2 time</small></span></div>
      </section>
    </div>
    <section className="panel achievement-row"><div><span className="eyebrow">Recent wins</span><h2>Completed milestones</h2></div>{["Product strategy shared", "10 weekly reviews", "Health routine established"].map((item, i) => <article key={item}><span>{i + 1}</span><div><strong>{item}</strong><small>{["Creative leadership", "Personal system", "Wellbeing"][i]}</small></div><Icon name="check" /></article>)}</section>
  </div>;
}

function AuthFlow({ close }: { close: () => void }) {
  const [mode, setMode] = useState<"signin" | "signup" | "mission">("signin");
  const [step, setStep] = useState(1);
  const [name, setName] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [submitted, setSubmitted] = useState(false);
  const emailError = submitted && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
  const nameError = submitted && mode === "signup" && name.trim().length < 2;
  const passwordError = submitted && (password.length < 8 || !/\d/.test(password) || !/[^A-Za-z0-9]/.test(password));
  const confirmError = submitted && mode === "signup" && confirm !== password;
  if (mode === "mission") return <div className="overlay auth-overlay"><section className="onboarding-card">
    <div className="onboarding-art"><span className="brand-mark">D</span><div><span className="eyebrow">Mission builder</span><h2>Write the compass before the map.</h2><p>Your mission is private, editable, and always yours.</p></div><div className="wizard-steps">{["Core values", "Life roles", "Aspirations", "Your statement"].map((item, i) => <span className={step === i + 1 ? "active" : step > i + 1 ? "done" : ""} key={item}><b>{step > i + 1 ? "✓" : i + 1}</b>{item}</span>)}</div></div>
    <div className="wizard-content"><button className="close-auth" onClick={close}><Icon name="x" /></button><span className="eyebrow">Step {step} of 4</span><h2>{["What matters most to you?", "Who do you choose to be?", "What future are you creating?", "Your mission, in your words"][step - 1]}</h2><p>{["Choose the values you want to return to when decisions feel difficult.", "Name the roles where your presence and contribution matter most.", "Describe the impact and life you want to move toward.", "We shaped your reflections into a statement. Make it sound like you."][step - 1]}</p>
      {step < 4 ? <div className="choice-grid">{(step === 1 ? ["Courage", "Connection", "Creativity", "Growth", "Integrity", "Wellbeing"] : step === 2 ? ["Self", "Partner", "Parent", "Friend", "Leader", "Creator"] : ["Lead with empathy", "Build meaningful work", "Be fully present", "Stay curious", "Create lasting health", "Serve my community"]).map((item, i) => <button className={i < 3 ? "selected" : ""} key={item}><span>{i < 3 && <Icon name="check" size={14} />}</span>{item}</button>)}</div> : <textarea className="mission-editor" defaultValue="To create with courage, lead with empathy, and be fully present for the people I love. I will protect my wellbeing, stay curious, and use my work to make a meaningful contribution." />}
      <div className="wizard-actions"><button className="ghost-button" onClick={() => step === 1 ? setMode("signup") : setStep(step - 1)}>Back</button><button className="primary-button" onClick={() => step === 4 ? close() : setStep(step + 1)}>{step === 4 ? "Save my mission" : "Continue"}</button></div>
    </div>
  </section></div>;
  return <div className="overlay auth-overlay"><section className="auth-card">
    <div className="auth-visual"><span className="brand-mark">D</span><div><span className="eyebrow">Dido Trio</span><blockquote>“The key is not to prioritize what’s on your schedule, but to schedule your priorities.”</blockquote><small>Purposeful productivity, every day.</small></div></div>
    <form className="auth-form" onSubmit={(e) => {
      e.preventDefault();
      setSubmitted(true);
      const validEmail = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email);
      const validPassword = password.length >= 8 && /\d/.test(password) && /[^A-Za-z0-9]/.test(password);
      if (validEmail && validPassword && (mode === "signin" || (name.trim().length >= 2 && confirm === password))) {
        if (mode === "signup") setMode("mission"); else close();
      }
    }}>
      <button type="button" className="close-auth" onClick={close}><Icon name="x" /></button><span className="eyebrow">{mode === "signin" ? "Welcome back" : "Start with purpose"}</span><h2>{mode === "signin" ? "Sign in to Dido Trio" : "Create your account"}</h2><p>{mode === "signin" ? "Your trusted system is ready when you are." : "Build a life aligned with what matters most."}</p>
      {mode === "signup" && <label className={`field ${nameError ? "has-error" : ""}`}><span>Name</span><input value={name} onChange={(e) => setName(e.target.value)} placeholder="Alex Morgan" />{nameError && <small><b>!</b> Enter at least 2 characters.</small>}</label>}
      <label className={`field ${emailError ? "has-error" : ""}`}><span>Email address</span><input value={email} onChange={(e) => setEmail(e.target.value)} placeholder="alex@example.com" />{emailError && <small><b>!</b> Enter a valid email address.</small>}</label>
      <label className={`field ${passwordError ? "has-error" : ""}`}><span>Password</span><input type="password" value={password} onChange={(e) => setPassword(e.target.value)} placeholder="At least 8 characters" />{passwordError ? <small><b>!</b> Use 8+ characters with a number and symbol.</small> : mode === "signup" && <small className="helper">Use 8+ characters with a number and symbol.</small>}</label>
      {mode === "signup" && <label className={`field ${confirmError ? "has-error" : ""}`}><span>Confirm password</span><input type="password" value={confirm} onChange={(e) => setConfirm(e.target.value)} placeholder="Repeat your password" />{confirmError && <small><b>!</b> Passwords do not match.</small>}</label>}
      <button className="primary-button auth-submit">{mode === "signin" ? "Sign in" : "Create account"}</button>
      <div className="auth-divider"><span>or continue with</span></div><div className="social-row"><button type="button">G&nbsp; Google</button><button type="button">A&nbsp; Apple</button></div>
      <p className="auth-switch">{mode === "signin" ? "New to Dido Trio?" : "Already have an account?"} <button type="button" onClick={() => { setMode(mode === "signin" ? "signup" : "signin"); setSubmitted(false); }}>{mode === "signin" ? "Create account" : "Sign in"}</button></p>
    </form>
  </section></div>;
}

type Toast = { title: string; message: string; undo?: () => void };

function App() {
  const [tasks, setTasks] = useState<Task[]>(initialTasks);
  const [mission, setMission] = useState<MissionState>(initialMission);
  const [capture, setCapture] = useState("");
  const [missionOpen, setMissionOpen] = useState(true);
  const [editing, setEditing] = useState<{ task: Task; isNew: boolean } | null>(null);
  const [toast, setToast] = useState<Toast | null>(null);
  const [active, setActive] = useState("Today");
  const [authOpen, setAuthOpen] = useState(false);
  const [searchOpen, setSearchOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [notificationsOpen, setNotificationsOpen] = useState(false);

  const [profile, setProfile] = useState<UserProfile>(initialProfile);
  const [calendars, setCalendars] = useState<CalendarAccount[]>(initialCalendarAccounts);
  const [notifications, setNotifications] = useState<NotificationSettings>(initialNotifications);
  const [productivity, setProductivity] = useState<ProductivitySettings>(initialProductivity);
  const [settingsOpen, setSettingsOpen] = useState(false);
  const [contextsList, setContextsList] = useState<string[]>(initialContextsList);
  const [voiceListening, setVoiceListening] = useState(false);

  function handleAddContext(raw: string) {
    const clean = `@${raw.trim().toLowerCase().replace(/^@+/, "")}`;
    if (clean.length < 2) return;
    setContextsList((cur) => (cur.includes(clean) ? cur : [...cur, clean]));
    showToast({ title: "Context added", message: `${clean} is now available across all tasks.` });
  }

  function handleRenameContext(oldCtx: string, newRaw: string) {
    const clean = `@${newRaw.trim().toLowerCase().replace(/^@+/, "")}`;
    if (clean.length < 2 || clean === oldCtx) return;
    setContextsList((cur) => cur.map((c) => (c === oldCtx ? clean : c)));
    setTasks((cur) =>
      cur.map((t) => ({
        ...t,
        context: t.context
          .split(/\s+/)
          .map((tok) => (tok === oldCtx ? clean : tok))
          .join(" "),
      }))
    );
    showToast({ title: "Context renamed", message: `${oldCtx} → ${clean}` });
  }

  function handleDeleteContext(ctx: string) {
    setContextsList((cur) => cur.filter((c) => c !== ctx));
    setTasks((cur) =>
      cur.map((t) => ({
        ...t,
        context: t.context
          .split(/\s+/)
          .filter((tok) => tok !== ctx)
          .join(" "),
      }))
    );
    showToast({ title: "Context removed", message: `${ctx} was removed.` });
  }

  function startVoiceCapture() {
    const SpeechRec = (window as unknown as Record<string, unknown>).SpeechRecognition || (window as unknown as Record<string, unknown>).webkitSpeechRecognition;
    if (typeof SpeechRec === "function") {
      try {
        const rec = new (SpeechRec as new () => {
          lang: string;
          onresult: (e: { results: { [key: number]: { [key: number]: { transcript: string } } } }) => void;
          onend: () => void;
          onerror: () => void;
          start: () => void;
        })();
        rec.lang = productivity.language === "tr" ? "tr-TR" : "en-US";
        setVoiceListening(true);
        rec.onresult = (e) => {
          const text = e.results[0]?.[0]?.transcript || "";
          if (text) setCapture(text);
        };
        rec.onend = () => setVoiceListening(false);
        rec.onerror = () => setVoiceListening(false);
        rec.start();
        return;
      } catch {
        // Fallback demo below
      }
    }
    setVoiceListening(true);
    window.setTimeout(() => {
      setCapture((prev) => prev || "Renew passport and book embassy slot");
      setVoiceListening(false);
      showToast({ title: "Voice captured", message: "Press Enter to send to Inbox." });
    }, 600);
  }

  function handleSignOut() {
    setSettingsOpen(false);
    setAuthOpen(true);
    showToast({
      title: "Signed out",
      message: "You are now in guest mode. Sign in to sync your changes.",
    });
  }

  function showToast(next: Toast) {
    setToast(next);
    window.setTimeout(() => setToast((current) => current === next ? null : current), 4000);
  }

  const availableMissions = useMemo(() => {
    const map: Record<string, string[]> = {};
    for (const a of mission.areas) {
      map[a.name] = a.subs.map((s) => s.name);
    }
    return map;
  }, [mission.areas]);

  const currentMissionText = mission.versions[0]?.text || "To live with purpose and clarity.";

  function handleMissionRename(areaName: string, subName: string | null, newName: string) {
    setTasks((current) =>
      current.map((t) => {
        if (subName) {
          if (t.mission === areaName && t.subMission === subName) return { ...t, subMission: newName };
        } else if (t.mission === areaName) {
          return { ...t, mission: newName };
        }
        return t;
      })
    );
  }

  const openTask: OpenTask = (draft) => {
    const existing = draft?.id ? tasks.find((t) => t.id === draft.id) : undefined;
    setEditing({
      task: existing ? { ...existing, ...draft } : createTask(draft),
      isNew: !draft?.id,
    });
  };

  function saveTask(task: Task) {
    const isUpdate = tasks.some((t) => t.id === task.id);
    const saved = task.id ? task : { ...task, id: uid() };
    setTasks((current) => isUpdate ? current.map((t) => t.id === saved.id ? saved : t) : [...current, saved]);
    setEditing(null);
    showToast({ title: isUpdate ? "Task updated" : "Task created", message: `${saved.title} · linked to ${saved.subMission || saved.mission}` });
  }

  function deleteTask(task: Task, cascadeSubtasks = false) {
    const snapshot = tasks;
    setTasks((current) =>
      current
        .filter((t) => t.id !== task.id && (!cascadeSubtasks || t.parentId !== task.id))
        .map((t) => (t.parentId === task.id ? { ...t, parentId: "" } : t))
    );
    setEditing(null);
    showToast({ title: "Task deleted", message: task.title, undo: () => setTasks(snapshot) });
  }

  function archiveTask(task: Task, cascadeSubtasks = false) {
    const snapshot = tasks;
    const exists = tasks.some((t) => t.id === task.id);
    const archived = { ...task, archived: true, id: task.id || uid() };
    setTasks((current) =>
      exists
        ? current.map((t) =>
            t.id === task.id || (cascadeSubtasks && t.parentId === task.id)
              ? { ...t, archived: true }
              : t
          )
        : [...current, archived]
    );
    setEditing(null);
    showToast({
      title: "Archived",
      message: "Kept in your achievement log for reflection.",
      undo: () => setTasks(snapshot),
    });
  }

  function handleDeferInboxTask(task: Task) {
    const snapshot = tasks;
    setTasks((cur) =>
      cur.map((t) =>
        t.id === task.id
          ? {
              ...t,
              status: "deferred",
              quadrant: "q4",
              description: t.description === "Just captured · needs clarification" ? "Deferred during Inbox processing" : t.description,
            }
          : t
      )
    );
    showToast({
      title: "Moved to Someday / Maybe",
      message: `${task.title} is now deferred.`,
      undo: () => setTasks(snapshot),
    });
  }

  function handleDiscardInboxTask(task: Task) {
    const snapshot = tasks;
    setTasks((cur) => cur.filter((t) => t.id !== task.id));
    showToast({
      title: "Discarded from Inbox",
      message: task.title,
      undo: () => setTasks(snapshot),
    });
  }

  function addTask(event: FormEvent) {
    event.preventDefault();
    if (!capture.trim()) return;
    setTasks((current) => [
      ...current,
      createTask({
        id: uid(),
        title: capture.trim(),
        description: "Just captured · needs clarification",
        quadrant: productivity.defaultQuadrant,
      }),
    ]);
    setCapture("");
    showToast({ title: "Added to Inbox", message: "You can clarify it during your next review." });
  }

  function toggleTask(id: string) {
    setTasks((current) => current.map((task) => task.id === id ? { ...task, status: task.status === "completed" ? "not-started" : "completed" } : task));
  }

  function moveTask(taskId: string, targetQuadrant: Quadrant) {
    setTasks((current) =>
      current.map((t) => (t.id === taskId ? { ...t, quadrant: targetQuadrant } : t))
    );
    const info = quadrantInfo[targetQuadrant];
    showToast({
      title: "Task moved",
      message: `Moved to ${info.title} (${info.label})`,
    });
  }

  function handleFollowUp(eventTitle: string, provider: string) {
    openTask({
      title: `Follow up: ${eventTitle}`,
      description: `Follow-up action from ${provider} Calendar meeting "${eventTitle}".`,
      context: "@work",
      kind: "work",
      dueDate: isoDate(1),
      dueTime: "10:00",
      quadrant: "q1",
      effort: 15,
    });
  }

  useEffect(() => {
    function handleKeyDown(e: KeyboardEvent) {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === "k") {
        e.preventDefault();
        setSearchOpen((prev) => !prev);
      } else if (e.key === "Escape") {
        setSearchOpen(false);
        setNotificationsOpen(false);
        setSettingsOpen(false);
      }
    }
    window.addEventListener("keydown", handleKeyDown);
    return () => window.removeEventListener("keydown", handleKeyDown);
  }, []);

  useEffect(() => {
    window.scrollTo({ top: 0, behavior: "instant" as ScrollBehavior });
    document.querySelector(".main")?.scrollTo({ top: 0 });
  }, [active]);

  const visibleTasks = useMemo(() => tasks.filter((t) => !t.archived), [tasks]);

  const inboxCount = useMemo(() => {
    return tasks.filter(
      (t) =>
        !t.archived &&
        t.status !== "completed" &&
        (t.description === "Just captured · needs clarification" || (!t.context && !t.dueDate))
    ).length;
  }, [tasks]);

  const waitingCount = useMemo(() => {
    return tasks.filter(
      (t) =>
        !t.archived &&
        t.status !== "completed" &&
        (t.context === "@calls" || t.quadrant === "q3" || t.tags.includes("waiting"))
    ).length;
  }, [tasks]);

  const activeReminders = useMemo(() => {
    const today = isoDate(0);
    return tasks.filter(
      (t) =>
        !t.archived &&
        t.status !== "completed" &&
        (t.reminder !== "none" || t.dueDate === today)
    );
  }, [tasks]);

  const momentumStats = useMemo(() => {
    const live = visibleTasks;
    const q1Mins = live
      .filter((t) => t.quadrant === "q1")
      .reduce((sum, t) => sum + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0);
    const q2Mins = live
      .filter((t) => t.quadrant === "q2")
      .reduce((sum, t) => sum + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0);
    const otherMins = live
      .filter((t) => t.quadrant === "q3" || t.quadrant === "q4")
      .reduce((sum, t) => sum + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0);
    const total = q1Mins + q2Mins + otherMins;
    const q2Percent = total > 0 ? Math.round((q2Mins / total) * 100) : 68;

    const formatHours = (mins: number) => {
      const h = Math.floor(mins / 60);
      const m = mins % 60;
      return `${h}h ${m > 0 ? `${m}m` : ""}`.trim() || "0h";
    };

    return {
      q2Percent,
      q2Formatted: formatHours(q2Mins),
      q1Formatted: formatHours(q1Mins),
      otherFormatted: formatHours(otherMins),
    };
  }, [visibleTasks]);

  const todayIso = isoDate(0);
  const todayTasks = useMemo(() => {
    const forToday = visibleTasks.filter(
      (t) => t.dueDate === todayIso || (!t.dueDate && t.status === "in-progress")
    );
    return forToday.length > 0 ? forToday : visibleTasks.slice(0, 5);
  }, [visibleTasks, todayIso]);

  const searchResults = useMemo(() => {
    if (!searchQuery.trim()) {
      return {
        tasks: visibleTasks.slice(0, 4),
        areas: mission.areas.slice(0, 3),
      };
    }
    const q = searchQuery.toLowerCase().trim();
    const matchedTasks = visibleTasks.filter(
      (t) =>
        t.title.toLowerCase().includes(q) ||
        t.description.toLowerCase().includes(q) ||
        t.context.toLowerCase().includes(q) ||
        t.mission.toLowerCase().includes(q) ||
        t.tags.some((tag) => tag.toLowerCase().includes(q))
    );
    const matchedAreas = mission.areas.filter(
      (a) =>
        a.name.toLowerCase().includes(q) ||
        a.subs.some((s) => s.name.toLowerCase().includes(q))
    );
    return { tasks: matchedTasks, areas: matchedAreas };
  }, [visibleTasks, mission.areas, searchQuery]);

  const isTr = productivity.language === "tr";

  const todayFormatted = useMemo(() => {
    return new Date().toLocaleDateString(isTr ? "tr-TR" : "en-US", {
      weekday: "long",
      day: "numeric",
      month: "long",
    });
  }, [isTr]);

  const navItems: { icon: IconName; label: string; displayLabel: string; badge?: string }[] = [
    { icon: "home", label: "Today", displayLabel: isTr ? "Bugün" : "Today" },
    { icon: "inbox", label: "Inbox", displayLabel: isTr ? "Gelen Kutusu" : "Inbox", badge: inboxCount > 0 ? String(inboxCount) : undefined },
    { icon: "matrix", label: "Covey Matrix", displayLabel: isTr ? "Covey Matrisi" : "Covey Matrix" },
    { icon: "calendar", label: "Calendar", displayLabel: isTr ? "Takvim" : "Calendar" },
    { icon: "target", label: "Missions", displayLabel: isTr ? "Misyonlar" : "Missions" },
    { icon: "review", label: "Weekly review", displayLabel: isTr ? "Haftalık Değerlendirme" : "Weekly review" },
    { icon: "insights", label: "Insights", displayLabel: isTr ? "İçgörüler" : "Insights" },
  ];

  return (
    <div className={`app-shell ${productivity.theme === "dark" ? "dark-theme" : ""}`}>
      <aside className="sidebar">
        <div className="brand">
          <span className="brand-mark">D</span>
          <div><strong>Dido Trio</strong><small>{isTr ? "Zamanı anlamlı kıl" : "Make time meaningful"}</small></div>
        </div>
        <nav className="nav-list" aria-label="Primary navigation">
          <span className="nav-label">{isTr ? "Alanım" : "My space"}</span>
          {navItems.map(({ icon, label, displayLabel, badge }) => (
            <button key={label} className={`nav-item ${active === label ? "active" : ""}`} onClick={() => setActive(label)}>
              <Icon name={icon} /><span>{displayLabel}</span>{badge && <em>{badge}</em>}
            </button>
          ))}
        </nav>
        <div className="sidebar-bottom">
          <div className="week-progress">
            <div className="week-row"><span>{isTr ? "Haftalık netlik" : "Weekly clarity"}</span><strong>72%</strong></div>
            <div className="progress-track"><i /></div>
            <small>{isTr ? "Cuma günü değerlendirme" : "Review due Friday"}</small>
          </div>
          <button
            className="profile"
            onClick={() => setSettingsOpen(true)}
            title="Open Settings & Workspace Preferences"
          >
            <span className="avatar">
              {profile.name
                .split(" ")
                .map((n) => n[0])
                .join("")
                .toUpperCase()
                .slice(0, 2) || "AM"}
            </span>
            <span>
              <strong>{profile.name}</strong>
              <small>{isTr ? "Ayarlar ve tercihler" : "Settings & preferences"}</small>
            </span>
            <Icon name="settings" size={16} />
          </button>
        </div>
      </aside>

      <main className="main">
        <header className="topbar">
          <div className="mobile-brand"><span className="brand-mark">D</span><strong>Dido Trio</strong></div>
          <button className="search" onClick={() => setSearchOpen(true)}>
            <Icon name="search" /><span>{isTr ? "Herhangi bir şey ara" : "Search anything"}</span><kbd>⌘ K</kbd>
          </button>
          <div className="top-actions">
            <span className="sync"><i /> {isTr ? "Tüm değişiklikler kaydedildi" : "All changes saved"}</span>
            <div style={{ position: "relative" }}>
              <button
                className="icon-button"
                aria-label="Notifications"
                onClick={() => setNotificationsOpen((v) => !v)}
              >
                <Icon name="bell" />
                {activeReminders.length > 0 && <b />}
              </button>

              {notificationsOpen && (
                <div className="notifications-popover" role="dialog" aria-label="Notifications">
                  <div className="notifications-head">
                    <h3>Reminders & Alerts</h3>
                    <span>{activeReminders.length} active</span>
                  </div>
                  <div className="notifications-list">
                    {activeReminders.map((r) => (
                      <button
                        key={r.id}
                        type="button"
                        className="notification-item"
                        onClick={() => {
                          openTask({ id: r.id });
                          setNotificationsOpen(false);
                        }}
                      >
                        <div className="notification-bell-icon">
                          <Icon name="clock" size={13} />
                        </div>
                        <div className="notification-content">
                          <strong>{r.title}</strong>
                          <small>
                            {r.dueDate === todayIso ? "Due today" : r.dueDate} {r.dueTime && `· ${r.dueTime}`} · {r.quadrant.toUpperCase()}
                          </small>
                        </div>
                      </button>
                    ))}
                    {activeReminders.length === 0 && (
                      <div className="notification-empty">
                        <Icon name="check" size={20} />
                        <p>No pending reminders for today.</p>
                      </div>
                    )}
                  </div>
                </div>
              )}
            </div>
            <button id="topbar-add-task" className="primary-button" onClick={() => openTask()}><Icon name="plus" /> {isTr ? "Görev ekle" : "Add task"}</button>
          </div>
        </header>

        <div className="content">
          <div className={active === "Today" ? "" : "is-hidden"}>
            <section className="welcome">
              <div><span className="eyebrow">{todayFormatted}</span><h1>{isTr ? "Günaydın" : "Good morning"}, {profile.name.split(" ")[0] || "Alex"}.</h1><p>{isTr ? `Bugün ${todayTasks.length} önceliğiniz var. Önemli olana yer açın.` : `You have ${todayTasks.length} priorities today. Make space for what matters.`}</p></div>
              <div className="day-score"><span>{isTr ? "Gün dengesi" : "Day balance"}</span><strong>82</strong><small>{isTr ? "İyi hizalandı" : "Well aligned"}</small></div>
            </section>

            {productivity.showMissionCompass && (
              <section className={`mission ${missionOpen ? "expanded" : ""}`}>
                <div className="mission-art" />
                <div className="mission-icon"><Icon name="target" size={22} /></div>
                <div className="mission-copy">
                  <span>My mission compass</span>
                  <blockquote>“{currentMissionText}”</blockquote>
                  {missionOpen && (
                    <div className="mission-tags">
                      {mission.areas.map((a) => (
                        <button key={a.id} type="button" className="mission-tag-pill" onClick={() => setActive("Missions")}>{a.name}</button>
                      ))}
                      <button type="button" className="mission-tag-pill add" onClick={() => setActive("Missions")}>+ Focus area</button>
                    </div>
                  )}
                </div>
                <button className="collapse" onClick={() => setMissionOpen((value) => !value)} aria-label="Toggle mission"><Icon name="chevron" /></button>
              </section>
            )}

            <form className="capture" onSubmit={addTask}>
              <span className="capture-plus"><Icon name="plus" /></span>
              <input value={capture} onChange={(event) => setCapture(event.target.value)} placeholder={voiceListening ? "Listening for voice input..." : "Capture a thought, task, or commitment..."} aria-label="Quick capture" />
              <span className="capture-hint">{voiceListening ? "Listening…" : "Press Enter to inbox"}</span>
              <button type="button" className="mic-button" aria-label="Voice capture" title="Dictate Inbox Item" onClick={startVoiceCapture}><Icon name="mic" /></button>
            </form>

            <div className="dashboard-grid">
              <section className="panel agenda-panel">
                <div className="panel-heading">
                  <div><span className="eyebrow">Focus plan</span><h2>Today’s agenda</h2></div>
                  <button className="text-button" onClick={() => setActive("Calendar")}>Open calendar <span>→</span></button>
                </div>
                <div className="agenda-list">
                  {todayTasks.map((task) => (
                    <article className={`agenda-item ${task.status === "completed" ? "completed" : ""} ${task.status === "deferred" ? "deferred" : ""}`} key={task.id}>
                      <time>{task.dueTime || "Today"}</time>
                      <button className="check" onClick={() => toggleTask(task.id)} aria-label={`Mark ${task.title} complete`}>{task.status === "completed" && <Icon name="check" size={14} />}</button>
                      <button className="task-copy" onClick={() => openTask({ id: task.id })}>
                        <strong>{task.title}</strong><span>{task.description === "Just captured · needs clarification" ? task.description : taskMeta(task)}</span>
                      </button>
                      <span className={`task-type ${task.kind}`}><Icon name={task.kind === "work" ? "briefcase" : task.kind === "meeting" ? "calendar" : task.kind === "review" ? "sun" : "user"} size={14} /></span>
                    </article>
                  ))}
                </div>
                <button className="add-row" onClick={() => openTask({ dueDate: isoDate(0) })}><Icon name="plus" size={16} /> Add to today</button>
              </section>

              <aside className="side-stack">
                <section className="panel momentum">
                  <div className="panel-heading compact"><div><span className="eyebrow">This week</span><h2>Momentum</h2></div><button type="button" className="icon-button" aria-label="Open Insights" title="View Insights" onClick={() => setActive("Insights")}><Icon name="more" /></button></div>
                  <div className="momentum-body">
                    <div className="ring"><strong>{momentumStats.q2Percent}%</strong><span>aligned</span></div>
                    <div className="legend">
                      <p><i className="q2" /><span>Q2 investment</span><strong>{momentumStats.q2Formatted}</strong></p>
                      <p><i className="q1" /><span>Q1 urgency</span><strong>{momentumStats.q1Formatted}</strong></p>
                      <p><i className="other" /><span>Other</span><strong>{momentumStats.otherFormatted}</strong></p>
                    </div>
                  </div>
                  <div className="insight"><Icon name="insights" /><span><strong>12% more Q2 time</strong> than last week. Keep protecting it.</span></div>
                </section>

                <section className="panel review-card">
                  <div className="review-symbol"><Icon name="review" size={22} /></div>
                  <div><span className="eyebrow">Weekly review</span><h3>Stay clear and current</h3><p>{inboxCount} inbox item{inboxCount === 1 ? "" : "s"} ready to process.</p></div>
                  <button className="secondary-button" onClick={() => setActive("Weekly review")}>Start review</button>
                </section>
              </aside>
            </div>

            <section className="priorities">
              <div className="panel-heading">
                <div><span className="eyebrow">Covey matrix</span><h2>Priority landscape</h2></div>
                <button className="text-button" onClick={() => setActive("Covey Matrix")}>View full matrix <span>→</span></button>
              </div>
              <div className="quadrant-grid">
                {(["q1", "q2", "q3", "q4"] as Quadrant[]).map((qKey) => {
                  const info = quadrantInfo[qKey];
                  const qTasks = visibleTasks.filter((t) => t.quadrant === qKey && t.status !== "completed");
                  const topTask = qTasks[0];
                  const color = qKey === "q1" ? "coral" : qKey === "q2" ? "mustard" : qKey === "q3" ? "blue" : "gray";
                  return (
                    <article
                      className={`quadrant ${color}`}
                      key={qKey}
                      onDragOver={(e) => e.preventDefault()}
                      onDrop={(e) => {
                        const taskId = e.dataTransfer.getData("task");
                        if (taskId) moveTask(taskId, qKey);
                      }}
                    >
                      <div className="quadrant-top">
                        <span><b>{info.label}</b>{info.title}</span>
                        <em>{qTasks.length}</em>
                      </div>
                      {topTask ? (
                        <button
                          type="button"
                          className="quadrant-task"
                          draggable
                          onDragStart={(e) => e.dataTransfer.setData("task", topTask.id)}
                          onClick={() => openTask({ id: topTask.id })}
                        >
                          <span className="drag-dots" aria-hidden="true">⠿</span>
                          <span>
                            <strong>{topTask.title}</strong>
                            <small>{topTask.context || topTask.location || `${topTask.effort}m`}</small>
                          </span>
                          <Icon name="more" />
                        </button>
                      ) : (
                        <button
                          type="button"
                          className="quadrant-task is-empty"
                          onClick={() => openTask({ quadrant: qKey })}
                        >
                          <span><small>No active tasks · Click to add</small></span>
                          <Icon name="plus" size={14} />
                        </button>
                      )}
                    </article>
                  );
                })}
              </div>
            </section>
          </div>

          {active === "Inbox" && (
            <InboxView
              tasks={tasks}
              openTask={openTask}
              toggleTask={toggleTask}
              availableMissions={mission.areas.map((a) => a.name)}
              availableContexts={contextsList}
              onDeferTask={handleDeferInboxTask}
              onDiscardTask={handleDiscardInboxTask}
            />
          )}
          {active === "Covey Matrix" && (
            <MatrixView
              tasks={tasks}
              openTask={openTask}
              onMoveTask={moveTask}
              availableMissions={mission.areas.map((a) => a.name)}
            />
          )}
          {active === "Calendar" && (
            <CalendarView
              tasks={tasks}
              openTask={openTask}
              onFollowUp={handleFollowUp}
              showToast={showToast}
              onOpenSettings={() => setSettingsOpen(true)}
              language={productivity.language}
            />
          )}
          {active === "Missions" && (
            <MissionsView
              mission={mission}
              setMission={setMission}
              tasks={tasks}
              openTask={openTask}
              onRename={handleMissionRename}
              notify={(title, message) => showToast({ title, message })}
              language={productivity.language}
            />
          )}
          {active === "Weekly review" && (
            <ReviewView
              onOpenMissions={() => setActive("Missions")}
              inboxCount={inboxCount}
              waitingCount={waitingCount}
              mission={mission}
              language={productivity.language}
            />
          )}
          {active === "Insights" && (
            <InsightsView
              tasks={tasks}
              mission={mission}
              onOpenMatrix={() => setActive("Covey Matrix")}
            />
          )}
        </div>
      </main>

      <nav className="mobile-nav" aria-label="Mobile navigation">
        {navItems.map(({ icon, label, badge }) => (
          <button key={label} className={active === label ? "active" : ""} onClick={() => setActive(label)}>
            <Icon name={icon} />
            <span>{label === "Covey Matrix" ? "Matrix" : label === "Weekly review" ? "Review" : label}</span>
            {badge && <em>{badge}</em>}
          </button>
        ))}
      </nav>

      {/* Global Search Palette Modal (⌘ K) */}
      {searchOpen && (
        <div className="search-palette-overlay" onClick={() => setSearchOpen(false)}>
          <div className="search-palette-modal" onClick={(e) => e.stopPropagation()}>
            <div className="search-palette-input-wrap">
              <Icon name="search" size={18} />
              <input
                autoFocus
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search tasks, missions, contexts, tags..."
                aria-label="Global search query"
              />
              <kbd>ESC</kbd>
            </div>

            <div className="search-palette-results">
              {searchResults.tasks.length > 0 && (
                <>
                  <div className="search-palette-group-title">Tasks & Commitments</div>
                  {searchResults.tasks.map((task) => (
                    <button
                      key={task.id}
                      type="button"
                      className="search-result-item"
                      onClick={() => {
                        openTask({ id: task.id });
                        setSearchOpen(false);
                      }}
                    >
                      <div className="search-result-icon">
                        <Icon name={task.quadrant === "q1" ? "clock" : task.quadrant === "q2" ? "target" : "briefcase"} size={14} />
                      </div>
                      <div className="search-result-text">
                        <strong>{task.title}</strong>
                        <small>{task.mission} {task.context && `· ${task.context}`} · {task.effort}m · {task.quadrant.toUpperCase()}</small>
                      </div>
                      <span className={`quad-tag ${task.quadrant}`}>{task.quadrant.toUpperCase()}</span>
                    </button>
                  ))}
                </>
              )}

              {searchResults.areas.length > 0 && (
                <>
                  <div className="search-palette-group-title">Missions & Focus Areas</div>
                  {searchResults.areas.map((area) => (
                    <button
                      key={area.id}
                      type="button"
                      className="search-result-item"
                      onClick={() => {
                        setActive("Missions");
                        setSearchOpen(false);
                      }}
                    >
                      <div className="search-result-icon">
                        <Icon name="target" size={14} />
                      </div>
                      <div className="search-result-text">
                        <strong>{area.name}</strong>
                        <small>{area.subs.length} sub-missions ({area.subs.map((s) => s.name).join(", ")})</small>
                      </div>
                    </button>
                  ))}
                </>
              )}

              {searchResults.tasks.length === 0 && searchResults.areas.length === 0 && (
                <div className="search-palette-empty">
                  <p>No results found for "{searchQuery}".</p>
                </div>
              )}
            </div>

            <div className="search-palette-footer">
              <span>Press <kbd>↑</kbd> <kbd>↓</kbd> to navigate</span>
              <span><kbd>Enter</kbd> to open</span>
            </div>
          </div>
        </div>
      )}

      {editing && (
        <TaskDrawer
          key={editing.task.id || "new"}
          task={editing.task}
          isNew={editing.isNew}
          allTasks={tasks}
          onClose={() => setEditing(null)}
          onSave={saveTask}
          onDelete={deleteTask}
          onArchive={archiveTask}
          missionStatement={currentMissionText}
          availableMissions={availableMissions}
          availableContexts={contextsList}
          onAddContext={handleAddContext}
        />
      )}

      {toast && <div className="toast" role="status"><span><Icon name="check" /></span><div><strong>{toast.title}</strong><small>{toast.message}</small></div>{toast.undo ? <button onClick={() => { toast.undo?.(); setToast(null); }}>Undo</button> : <button onClick={() => setToast(null)} aria-label="Dismiss"><Icon name="x" size={14} /></button>}</div>}
      {authOpen && <AuthFlow close={() => setAuthOpen(false)} />}
      <SettingsModal
        isOpen={settingsOpen}
        onClose={() => setSettingsOpen(false)}
        profile={profile}
        setProfile={setProfile}
        calendars={calendars}
        setCalendars={setCalendars}
        notifications={notifications}
        setNotifications={setNotifications}
        productivity={productivity}
        setProductivity={setProductivity}
        tasks={tasks}
        mission={mission}
        onSignOut={handleSignOut}
        notify={(title, message) => showToast({ title, message })}
        availableContexts={contextsList}
        onAddContext={handleAddContext}
        onRenameContext={handleRenameContext}
        onDeleteContext={handleDeleteContext}
      />
    </div>
  );
}

export default App;
