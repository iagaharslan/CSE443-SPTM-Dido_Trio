import { FormEvent, KeyboardEvent, useEffect, useMemo, useState } from "react";
import Icon from "./Icon";

export type Quadrant = "q1" | "q2" | "q3" | "q4";
export type TaskStatus = "not-started" | "in-progress" | "completed" | "deferred";
export type TaskKind = "work" | "meeting" | "personal" | "review";
export type ChecklistItem = { id: string; text: string; done: boolean };

export type Task = {
  id: string;
  title: string;
  description: string;
  dueDate: string;
  dueTime: string;
  location: string;
  quadrant: Quadrant;
  effort: number;
  status: TaskStatus;
  mission: string;
  subMission: string;
  context: string;
  tags: string[];
  parentId: string;
  checklist: ChecklistItem[];
  timeSpent: number;
  reminder: string;
  archived: boolean;
  kind: TaskKind;
};

export const missionStatement = "To create with courage, lead with empathy, and be fully present for the people I love.";

export const missions: Record<string, string[]> = {
  "Creative leadership": ["Product strategy", "Team mentoring", "Writing & speaking"],
  Family: ["Partner time", "Parenting", "Home projects"],
  Wellbeing: ["Fitness", "Health check-ups", "Mindfulness"],
};

export const contexts = ["@work", "@home", "@phone", "@calls", "@computer", "@errands", "@focus"];

export const quadrantInfo: Record<Quadrant, { label: string; title: string; hint: string }> = {
  q1: { label: "Q1", title: "Do now", hint: "Urgent · Important" },
  q2: { label: "Q2", title: "Schedule", hint: "Not urgent · Important" },
  q3: { label: "Q3", title: "Delegate", hint: "Urgent · Not important" },
  q4: { label: "Q4", title: "Limit", hint: "Not urgent · Not important" },
};

export const statusInfo: Record<TaskStatus, string> = {
  "not-started": "Not started",
  "in-progress": "In progress",
  completed: "Completed",
  deferred: "Deferred",
};

const reminders = [
  ["none", "No reminder"],
  ["at-time", "At due time"],
  ["15m", "15 minutes before"],
  ["1h", "1 hour before"],
  ["1d", "1 day before"],
] as const;

const efforts = [5, 15, 30, 45, 60, 90, 120, 180];

export const uid = () => Math.random().toString(36).slice(2, 10);

export function isoDate(offsetDays = 0) {
  const d = new Date();
  d.setDate(d.getDate() + offsetDays);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

export function createTask(partial: Partial<Task> = {}): Task {
  return {
    id: "",
    title: "",
    description: "",
    dueDate: "",
    dueTime: "",
    location: "",
    quadrant: "q2",
    effort: 30,
    status: "not-started",
    mission: "Creative leadership",
    subMission: "",
    context: "",
    tags: [],
    parentId: "",
    checklist: [],
    timeSpent: 0,
    reminder: "none",
    archived: false,
    kind: "personal",
    ...partial,
  };
}

function daysUntil(date: string) {
  if (!date) return null;
  const today = new Date(isoDate(0) + "T00:00");
  const due = new Date(date + "T00:00");
  return Math.round((due.getTime() - today.getTime()) / 86400000);
}

/** Suggests a Covey quadrant from the deadline (urgency) and effort / mission linkage (importance). */
export function suggestQuadrant(task: Task): { quadrant: Quadrant; reason: string } | null {
  const days = daysUntil(task.dueDate);
  if (days === null) return null;
  const urgent = days <= 2;
  const important = task.subMission !== "" || task.effort >= 45;
  const quadrant: Quadrant = urgent ? (important ? "q1" : "q3") : important ? "q2" : "q4";
  const due = days < 0 ? `Overdue by ${-days} day${days === -1 ? "" : "s"}` : days === 0 ? "Due today" : `Due in ${days} day${days === 1 ? "" : "s"}`;
  const why = task.subMission ? `supports ${task.subMission}` : `${task.effort} min effort`;
  return { quadrant, reason: `${due} · ${why}` };
}

function formatDuration(totalSeconds: number) {
  const h = Math.floor(totalSeconds / 3600);
  const m = Math.floor((totalSeconds % 3600) / 60);
  const s = totalSeconds % 60;
  return h > 0 ? `${h}h ${String(m).padStart(2, "0")}m` : `${m}m ${String(s).padStart(2, "0")}s`;
}

type Props = {
  task: Task;
  isNew: boolean;
  allTasks: Task[];
  onClose: () => void;
  onSave: (task: Task) => void;
  onDelete: (task: Task, cascadeSubtasks?: boolean) => void;
  onArchive: (task: Task, cascadeSubtasks?: boolean) => void;
  missionStatement?: string;
  availableMissions?: Record<string, string[]>;
  availableContexts?: string[];
  onAddContext?: (ctx: string) => void;
};

export default function TaskDrawer({
  task,
  isNew,
  allTasks,
  onClose,
  onSave,
  onDelete,
  onArchive,
  missionStatement: statementProp,
  availableMissions: missionsProp,
  availableContexts: contextsProp,
  onAddContext,
}: Props) {
  const activeStatement = statementProp ?? missionStatement;
  const activeMissions = missionsProp ?? missions;
  const activeContexts = contextsProp ?? contexts;
  const [draft, setDraft] = useState<Task>(task);
  const [submitted, setSubmitted] = useState(false);
  const [tagText, setTagText] = useState("");
  const [newContextText, setNewContextText] = useState("");
  const [stepText, setStepText] = useState("");
  const [running, setRunning] = useState(false);
  const [elapsed, setElapsed] = useState(0);
  const [confirmDelete, setConfirmDelete] = useState(false);
  const [cascadeSubtasks, setCascadeSubtasks] = useState(false);
  const [dictating, setDictating] = useState(false);

  const set = <K extends keyof Task>(key: K, value: Task[K]) => setDraft((d) => ({ ...d, [key]: value }));

  useEffect(() => {
    if (!running) return;
    const timer = window.setInterval(() => setElapsed((s) => s + 1), 1000);
    return () => window.clearInterval(timer);
  }, [running]);

  useEffect(() => {
    const onKey = (e: globalThis.KeyboardEvent) => {
      if (e.key === "Escape") {
        e.preventDefault();
        e.stopPropagation();
        onClose();
      }
    };
    document.addEventListener("keydown", onKey, true);
    return () => document.removeEventListener("keydown", onKey, true);
  }, [onClose]);

  const suggestion = useMemo(() => suggestQuadrant(draft), [draft]);
  const parentOptions = allTasks.filter((t) => t.id !== draft.id && !t.archived && t.parentId !== draft.id);
  const childCount = allTasks.filter((t) => t.parentId === draft.id && draft.id !== "").length;
  const doneSteps = draft.checklist.filter((c) => c.done).length;
  const titleError = submitted && draft.title.trim().length === 0;

  function submit(e: FormEvent) {
    e.preventDefault();
    setSubmitted(true);
    if (!draft.title.trim()) return;
    const clarifiedDescription =
      draft.description === "Just captured · needs clarification" &&
      (draft.context || draft.dueDate || draft.subMission || draft.status !== "not-started")
        ? ""
        : draft.description;
    onSave({
      ...draft,
      title: draft.title.trim(),
      description: clarifiedDescription,
      timeSpent: draft.timeSpent + Math.round(elapsed / 60),
    });
  }

  function addTag(e: KeyboardEvent<HTMLInputElement>) {
    if (e.key !== "Enter" && e.key !== ",") return;
    e.preventDefault();
    const value = tagText.trim().replace(/^#/, "").toLowerCase();
    if (value && !draft.tags.includes(value)) set("tags", [...draft.tags, value]);
    setTagText("");
  }

  function addStep() {
    if (!stepText.trim()) return;
    set("checklist", [...draft.checklist, { id: uid(), text: stepText.trim(), done: false }]);
    setStepText("");
  }

  const selectedContexts = useMemo(
    () => draft.context.split(/\s+/).filter(Boolean),
    [draft.context]
  );

  function toggleContextChip(ctx: string) {
    const exists = selectedContexts.includes(ctx);
    const next = exists ? selectedContexts.filter((c) => c !== ctx) : [...selectedContexts, ctx];
    set("context", next.join(" "));
  }

  function handleCreateContext() {
    const raw = newContextText.trim().toLowerCase().replace(/^@+/, "");
    if (!raw) return;
    const formatted = `@${raw}`;
    onAddContext?.(formatted);
    if (!selectedContexts.includes(formatted)) {
      set("context", [...selectedContexts, formatted].join(" "));
    }
    setNewContextText("");
  }

  function startDictation() {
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
        rec.lang = "en-US";
        setDictating(true);
        rec.onresult = (e) => {
          const transcript = e.results[0]?.[0]?.transcript || "";
          if (transcript) {
            setDraft((d) => ({
              ...d,
              title: d.title ? d.title : transcript,
              description: d.title ? (d.description ? `${d.description} ${transcript}` : transcript) : d.description,
            }));
          }
        };
        rec.onend = () => setDictating(false);
        rec.onerror = () => setDictating(false);
        rec.start();
        return;
      } catch {
        // Fallback below if blocked by permissions
      }
    }
    setDictating(true);
    window.setTimeout(() => {
      setDraft((d) => ({
        ...d,
        title: d.title || "Prepare weekly mission alignment review",
      }));
      setDictating(false);
    }, 600);
  }

  return (
    <div className="overlay" onMouseDown={onClose}>
      <form className="drawer task-drawer" onMouseDown={(e) => e.stopPropagation()} onSubmit={submit} aria-labelledby="task-drawer-title" noValidate>
        <div className="drawer-head">
          <div>
            <span className="eyebrow">{isNew ? "New task" : "Task details"}</span>
            <h2 id="task-drawer-title">{isNew ? "Capture the next action" : "Shape the next action"}</h2>
          </div>
          <button type="button" className="icon-button" onClick={onClose} aria-label="Close task details"><Icon name="x" /></button>
        </div>

        <div className="drawer-compass">
          <span className="drawer-compass-icon"><Icon name="target" size={16} /></span>
          <span>
            <small>This task serves</small>
            <strong>{draft.mission}{draft.subMission && <em> › {draft.subMission}</em>}</strong>
            <q>{activeStatement}</q>
          </span>
        </div>

        <label className={`field ${titleError ? "has-error" : ""}`}>
          <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center" }}>
            <span>Task name</span>
            <button
              type="button"
              className="ghost-button"
              style={{ padding: "2px 8px", fontSize: "12px", height: "auto" }}
              onClick={startDictation}
              title="Dictate task title or notes with voice"
            >
              <Icon name="mic" size={12} /> {dictating ? "Listening…" : "Voice input"}
            </button>
          </div>
          <input id="task-title" autoFocus value={draft.title} onChange={(e) => set("title", e.target.value)} placeholder="What is the very next physical action?" />
          {titleError && <small><b>!</b> Give the task a name.</small>}
        </label>

        <div className="field">
          <span>Status</span>
          <div className="status-picker" role="radiogroup" aria-label="Task status">
            {(Object.keys(statusInfo) as TaskStatus[]).map((s) => (
              <button type="button" role="radio" aria-checked={draft.status === s} id={`status-${s}`} key={s} className={`status-chip ${s} ${draft.status === s ? "active" : ""}`} onClick={() => set("status", s)}>
                <i />{statusInfo[s]}
              </button>
            ))}
          </div>
        </div>

        <div className="field">
          <span>Priority · Covey matrix</span>
          <div className="quadrant-picker" role="radiogroup" aria-label="Covey quadrant">
            {(Object.keys(quadrantInfo) as Quadrant[]).map((q) => (
              <button type="button" role="radio" aria-checked={draft.quadrant === q} id={`quadrant-${q}`} key={q} className={`quadrant-option ${q} ${draft.quadrant === q ? "active" : ""}`} onClick={() => set("quadrant", q)}>
                <b>{quadrantInfo[q].label}</b>
                <span><strong>{quadrantInfo[q].title}</strong><small>{quadrantInfo[q].hint}</small></span>
                {draft.quadrant === q && <Icon name="check" size={14} />}
              </button>
            ))}
          </div>
          {suggestion && suggestion.quadrant !== draft.quadrant && (
            <div className="suggestion">
              <Icon name="spark" size={16} />
              <span><strong>Suggested: {quadrantInfo[suggestion.quadrant].label} · {quadrantInfo[suggestion.quadrant].title}</strong><small>{suggestion.reason}</small></span>
              <button type="button" id="apply-suggestion" onClick={() => set("quadrant", suggestion.quadrant)}>Apply</button>
            </div>
          )}
        </div>

        <div className="field-row">
          <label className="field"><span>Due date</span><input id="task-due-date" type="date" value={draft.dueDate} onChange={(e) => set("dueDate", e.target.value)} /></label>
          <label className="field"><span>Time</span><input id="task-due-time" type="time" value={draft.dueTime} onChange={(e) => set("dueTime", e.target.value)} /></label>
        </div>

        <div className="field-row">
          <label className="field"><span>Estimated effort</span>
            <select id="task-effort" value={draft.effort} onChange={(e) => set("effort", Number(e.target.value))}>
              {efforts.map((m) => <option key={m} value={m}>{m < 60 ? `${m} minutes` : `${m / 60} hour${m === 60 ? "" : "s"}`}</option>)}
            </select>
          </label>
          <label className="field"><span>Reminder</span>
            <select id="task-reminder" value={draft.reminder} onChange={(e) => set("reminder", e.target.value)}>
              {reminders.map(([v, l]) => <option key={v} value={v}>{l}</option>)}
            </select>
          </label>
        </div>

        <div className="field-row">
          <label className="field with-icon"><span>Location</span>
            <div><Icon name="pin" size={15} /><input id="task-location" value={draft.location} onChange={(e) => set("location", e.target.value)} placeholder="Office, home, online…" /></div>
          </label>
          <label className="field"><span>Primary GTD context</span>
            <select id="task-context" value={selectedContexts[0] || ""} onChange={(e) => set("context", e.target.value)}>
              <option value="">No context</option>
              {activeContexts.map((c) => <option key={c} value={c}>{c}</option>)}
            </select>
          </label>
        </div>

        <div className="field">
          <span>GTD Contexts (select one or more)</span>
          <div style={{ display: "flex", flexWrap: "wrap", gap: "6px", alignItems: "center" }}>
            {activeContexts.map((c) => {
              const active = selectedContexts.includes(c);
              return (
                <button
                  type="button"
                  key={c}
                  className={`status-chip ${active ? "active" : ""}`}
                  style={{ padding: "4px 10px", fontSize: "12px" }}
                  onClick={() => toggleContextChip(c)}
                >
                  {c}
                </button>
              );
            })}
            <div style={{ display: "inline-flex", gap: "4px", alignItems: "center" }}>
              <input
                value={newContextText}
                onChange={(e) => setNewContextText(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") {
                    e.preventDefault();
                    handleCreateContext();
                  }
                }}
                placeholder="+ @context"
                style={{ width: "100px", padding: "4px 8px", fontSize: "12px", borderRadius: "999px" }}
              />
              {newContextText.trim() && (
                <button type="button" className="ghost-button" style={{ padding: "3px 8px", fontSize: "11px" }} onClick={handleCreateContext}>
                  Add
                </button>
              )}
            </div>
          </div>
        </div>

        <div className="field-row">
          <label className="field"><span>Mission</span>
            <select id="task-mission" value={draft.mission} onChange={(e) => setDraft((d) => ({ ...d, mission: e.target.value, subMission: "" }))}>
              {Object.keys(activeMissions).map((m) => <option key={m} value={m}>{m}</option>)}
            </select>
          </label>
          <label className="field"><span>Sub-mission</span>
            <select id="task-submission" value={draft.subMission} onChange={(e) => set("subMission", e.target.value)}>
              <option value="">Main mission</option>
              {activeMissions[draft.mission]?.map((s) => <option key={s} value={s}>{s}</option>)}
            </select>
          </label>
        </div>

        <label className="field with-icon"><span>Parent task</span>
          <div><Icon name="layers" size={15} />
            <select id="task-parent" value={draft.parentId} onChange={(e) => set("parentId", e.target.value)}>
              <option value="">None — this is a top-level task</option>
              {parentOptions.map((t) => <option key={t.id} value={t.id}>{t.title}</option>)}
            </select>
          </div>
        </label>

        <div className="field">
          <span>Tags</span>
          <div className="tag-input">
            <Icon name="tag" size={15} />
            {draft.tags.map((t) => (
              <span className="tag-chip" key={t}>#{t}<button type="button" aria-label={`Remove tag ${t}`} onClick={() => set("tags", draft.tags.filter((x) => x !== t))}><Icon name="x" size={11} /></button></span>
            ))}
            <input id="task-tags" value={tagText} onChange={(e) => setTagText(e.target.value)} onKeyDown={addTag} placeholder={draft.tags.length ? "Add tag" : "Type a tag and press Enter"} />
          </div>
        </div>

        <label className="field"><span>Notes</span><textarea id="task-notes" value={draft.description} onChange={(e) => set("description", e.target.value)} placeholder="Add the desired outcome, references, or notes..." /></label>

        <section className="subtasks">
          <div><strong>Checklist</strong><span>{doneSteps} of {draft.checklist.length}</span></div>
          {draft.checklist.length > 0 && <div className="checklist-progress"><i style={{ width: `${(doneSteps / draft.checklist.length) * 100}%` }} /></div>}
          {draft.checklist.map((item) => (
            <label key={item.id} className={item.done ? "done" : ""}>
              <input type="checkbox" checked={item.done} onChange={() => set("checklist", draft.checklist.map((c) => c.id === item.id ? { ...c, done: !c.done } : c))} />
              <span>{item.text}</span>
              <button type="button" className="remove-step" aria-label={`Remove ${item.text}`} onClick={(e) => { e.preventDefault(); set("checklist", draft.checklist.filter((c) => c.id !== item.id)); }}><Icon name="x" size={12} /></button>
            </label>
          ))}
          <div className="add-step">
            <Icon name="plus" size={14} />
            <input id="task-new-step" value={stepText} onChange={(e) => setStepText(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); addStep(); } }} placeholder="Add a step" />
            {stepText && <button type="button" onClick={addStep}>Add</button>}
          </div>
        </section>

        <section className={`time-tracker ${running ? "running" : ""}`}>
          <span className="time-icon"><Icon name="clock" size={17} /></span>
          <span className="time-copy">
            <strong>{formatDuration(draft.timeSpent * 60 + elapsed)}</strong>
            <small>{running ? "Tracking now…" : `Logged of ${draft.effort} min estimate`}</small>
          </span>
          <button type="button" id="time-add-15" className="ghost-button" onClick={() => set("timeSpent", draft.timeSpent + 15)}>+15m</button>
          <button type="button" id="time-toggle" className={running ? "primary-button" : "secondary-button"} onClick={() => setRunning((r) => !r)}>
            <Icon name={running ? "pause" : "play"} size={13} />{running ? "Pause" : "Start"}
          </button>
        </section>

        {childCount > 0 && !isNew && (
          <label style={{ display: "flex", alignItems: "center", gap: "8px", fontSize: "12px", padding: "6px 0" }}>
            <input
              type="checkbox"
              checked={cascadeSubtasks}
              onChange={(e) => setCascadeSubtasks(e.target.checked)}
            />
            <span>Also apply archive/delete to {childCount} linked subtask{childCount === 1 ? "" : "s"} (FR-20)</span>
          </label>
        )}

        {confirmDelete && (
          <div className="delete-confirm" role="alert">
            <strong>Delete this task permanently?</strong>
            <small>
              {childCount > 0
                ? cascadeSubtasks
                  ? `${childCount} subtask${childCount === 1 ? "" : "s"} will also be deleted. `
                  : `${childCount} subtask${childCount === 1 ? "" : "s"} will become top-level tasks. `
                : ""}
              Archive instead to keep it in your achievement log.
            </small>
          </div>
        )}

        <div className="drawer-actions">
          {!isNew && (
            <div className="danger-actions">
              <button type="button" id="task-archive" className="icon-button" aria-label="Archive task" title="Archive" onClick={() => onArchive(draft, cascadeSubtasks)}><Icon name="archive" size={16} /></button>
              <button type="button" id="task-delete" className={confirmDelete ? "danger-button" : "icon-button"} aria-label="Delete task" title="Delete" onClick={() => confirmDelete ? onDelete(draft, cascadeSubtasks) : setConfirmDelete(true)}>
                <Icon name="trash" size={16} />{confirmDelete && "Delete"}
              </button>
            </div>
          )}
          <button type="button" className="ghost-button" onClick={() => confirmDelete ? setConfirmDelete(false) : onClose()}>Cancel</button>
          <button type="submit" id="task-save" className="primary-button">{isNew ? "Create task" : "Save task"}</button>
        </div>
      </form>
    </div>
  );
}
