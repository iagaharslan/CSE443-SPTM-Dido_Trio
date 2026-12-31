import { Dispatch, SetStateAction, useMemo, useState } from "react";
import Icon from "./Icon";
import { Task, TaskStatus, statusInfo, uid } from "./TaskDrawer";

export type SubMission = { id: string; name: string; description: string; status: TaskStatus };
export type AreaColor = "brand" | "gold" | "green" | "blue";
export type FocusArea = { id: string; name: string; description: string; color: AreaColor; status: TaskStatus; subs: SubMission[] };
export type MissionVersion = { id: string; text: string; date: string; note: string };
export type MissionState = { values: string[]; roles: string[]; versions: MissionVersion[]; areas: FocusArea[] };

export const initialMission: MissionState = {
  values: ["Courage", "Connection", "Creativity", "Growth"],
  roles: ["Leader", "Partner", "Parent", "Creator"],
  versions: [
    { id: "v4", date: "2026-09-14", note: "Made wellbeing a non-negotiable.", text: "To create with courage, lead with empathy, and be fully present for the people I love. I will protect my wellbeing, stay curious, and use my work to make a meaningful contribution." },
    { id: "v3", date: "2026-01-08", note: "Shifted from achievement to contribution.", text: "To create with courage, lead with empathy, and be fully present for the people I love. I will stay curious and use my work to make a meaningful contribution." },
    { id: "v2", date: "2025-06-21", note: "Brought family to the centre.", text: "To lead with empathy and be present for the people I love, while building work I am proud of." },
    { id: "v1", date: "2024-11-02", note: "First statement from onboarding.", text: "To build work I am proud of and keep growing every year." },
  ],
  areas: [
    { id: "a1", name: "Creative leadership", color: "brand", status: "in-progress", description: "Lead teams and ideas with courage and empathy.", subs: [
      { id: "s1", name: "Product strategy", description: "Shape a clear, honest product narrative.", status: "in-progress" },
      { id: "s2", name: "Team mentoring", description: "Grow two people into confident leads.", status: "in-progress" },
      { id: "s3", name: "Writing & speaking", description: "Share what I learn publicly.", status: "not-started" },
    ] },
    { id: "a2", name: "Family", color: "gold", status: "in-progress", description: "Be fully present for the people I love.", subs: [
      { id: "s4", name: "Partner time", description: "A protected evening every week.", status: "in-progress" },
      { id: "s5", name: "Parenting", description: "Curious, patient, playful.", status: "in-progress" },
      { id: "s6", name: "Home projects", description: "A calm home that supports us.", status: "deferred" },
    ] },
    { id: "a3", name: "Wellbeing", color: "green", status: "in-progress", description: "Protect the energy that makes everything else possible.", subs: [
      { id: "s7", name: "Fitness", description: "Move with intention four times a week.", status: "in-progress" },
      { id: "s8", name: "Health check-ups", description: "Stay ahead of preventive care.", status: "completed" },
      { id: "s9", name: "Mindfulness", description: "Ten quiet minutes each morning.", status: "not-started" },
    ] },
  ],
};

const reflectionPrompts = [
  "What do I want to be remembered for?",
  "Which roles deserve my best energy?",
  "What would I regret not doing in ten years?",
  "Where did my time not match my values this season?",
];

const colors: AreaColor[] = ["brand", "gold", "green", "blue"];

function formatDate(iso: string, language: "en" | "tr" = "en") {
  return new Date(iso + "T00:00").toLocaleDateString(language === "tr" ? "tr-TR" : "en-US", { day: "numeric", month: "short", year: "numeric" });
}

function todayIso() {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}

/** Word-level diff (LCS) used to compare mission versions. */
function diffWords(from: string, to: string) {
  const a = from.split(/\s+/).filter(Boolean);
  const b = to.split(/\s+/).filter(Boolean);
  const dp = Array.from({ length: a.length + 1 }, () => new Array<number>(b.length + 1).fill(0));
  for (let i = a.length - 1; i >= 0; i--) for (let j = b.length - 1; j >= 0; j--) dp[i][j] = a[i] === b[j] ? dp[i + 1][j + 1] + 1 : Math.max(dp[i + 1][j], dp[i][j + 1]);
  const out: { word: string; type: "same" | "add" | "del" }[] = [];
  let i = 0, j = 0;
  while (i < a.length && j < b.length) {
    if (a[i] === b[j]) { out.push({ word: a[i], type: "same" }); i++; j++; }
    else if (dp[i + 1][j] >= dp[i][j + 1]) { out.push({ word: a[i], type: "del" }); i++; }
    else { out.push({ word: b[j], type: "add" }); j++; }
  }
  while (i < a.length) out.push({ word: a[i++], type: "del" });
  while (j < b.length) out.push({ word: b[j++], type: "add" });
  return out;
}

type Props = {
  mission: MissionState;
  setMission: Dispatch<SetStateAction<MissionState>>;
  tasks: Task[];
  openTask: (draft?: Partial<Task>) => void;
  onRename: (area: string, sub: string | null, newName: string) => void;
  notify: (title: string, message: string) => void;
  language?: "en" | "tr";
};

type Renaming = { areaId: string; subId?: string; value: string } | null;

export default function MissionsView({ mission, setMission, tasks, openTask, onRename, notify, language = "en" }: Props) {
  const current = mission.versions[0];
  const [editing, setEditing] = useState(false);
  const [draftText, setDraftText] = useState(current.text);
  const [draftNote, setDraftNote] = useState("");
  const [selectedVersion, setSelectedVersion] = useState(mission.versions[1]?.id ?? "");
  const [collapsed, setCollapsed] = useState<string[]>([]);
  const [newSub, setNewSub] = useState<Record<string, string>>({});
  const [newArea, setNewArea] = useState("");
  const [renaming, setRenaming] = useState<Renaming>(null);

  const liveTasks = tasks.filter((t) => !t.archived);
  const linked = (area: string, sub?: string) => liveTasks.filter((t) => t.mission === area && (sub === undefined || t.subMission === sub));
  const progress = (list: Task[]) => list.length ? Math.round((list.filter((t) => t.status === "completed").length / list.length) * 100) : 0;

  const stats = useMemo(() => {
    const subs = mission.areas.reduce((n, a) => n + a.subs.length, 0);
    const linkedCount = liveTasks.filter((t) => mission.areas.some((a) => a.name === t.mission)).length;
    return { areas: mission.areas.length, subs, linkedCount, done: progress(liveTasks) };
  }, [mission.areas, liveTasks]);

  const selected = mission.versions.find((v) => v.id === selectedVersion);
  const selectedIndex = mission.versions.findIndex((v) => v.id === selectedVersion);
  const versionLabel = (index: number) => index === 0 ? "Current" : `Version ${mission.versions.length - index}`;
  const trimmed = draftText.trim();
  const canSave = trimmed.length >= 20 && trimmed !== current.text;

  function startEdit() { setDraftText(current.text); setDraftNote(""); setEditing(true); }

  function saveVersion() {
    if (!canSave) return;
    const version: MissionVersion = { id: uid(), text: trimmed, date: todayIso(), note: draftNote.trim() || "Refined wording." };
    setMission((m) => ({ ...m, versions: [version, ...m.versions] }));
    setSelectedVersion(current.id);
    setEditing(false);
    notify(`Saved as version ${mission.versions.length + 1}`, "Your previous statement is kept in history.");
  }

  function restore(v: MissionVersion, label: string) {
    const version: MissionVersion = { id: uid(), text: v.text, date: todayIso(), note: `Restored from ${label}.` };
    setMission((m) => ({ ...m, versions: [version, ...m.versions] }));
    setSelectedVersion(current.id);
    notify("Mission restored", `${label} is now your current statement.`);
  }

  const updateArea = (id: string, patch: Partial<FocusArea>) => setMission((m) => ({ ...m, areas: m.areas.map((a) => a.id === id ? { ...a, ...patch } : a) }));
  const updateSub = (areaId: string, subId: string, patch: Partial<SubMission>) => setMission((m) => ({ ...m, areas: m.areas.map((a) => a.id === areaId ? { ...a, subs: a.subs.map((s) => s.id === subId ? { ...s, ...patch } : s) } : a) }));

  function addArea() {
    const name = newArea.trim();
    if (!name) return;
    if (mission.areas.some((a) => a.name.toLowerCase() === name.toLowerCase())) return notify("Already exists", `"${name}" is already a focus area.`);
    setMission((m) => ({ ...m, areas: [...m.areas, { id: uid(), name, description: "Describe what success looks like here.", color: colors[m.areas.length % colors.length], status: "not-started", subs: [] }] }));
    setNewArea("");
  }

  function addSub(area: FocusArea) {
    const name = (newSub[area.id] ?? "").trim();
    if (!name) return;
    if (area.subs.some((s) => s.name.toLowerCase() === name.toLowerCase())) return notify("Already exists", `"${name}" is already under ${area.name}.`);
    updateArea(area.id, { subs: [...area.subs, { id: uid(), name, description: "", status: "not-started" }] });
    setNewSub((s) => ({ ...s, [area.id]: "" }));
  }

  function deleteArea(area: FocusArea) {
    const count = linked(area.name).length;
    if (count) return notify("Can't remove yet", `Reassign or archive the ${count} task${count === 1 ? "" : "s"} linked to ${area.name} first.`);
    if (mission.areas.length === 1) return notify("Keep at least one", "Every task needs a mission to belong to.");
    setMission((m) => ({ ...m, areas: m.areas.filter((a) => a.id !== area.id) }));
    notify("Focus area removed", area.name);
  }

  function deleteSub(area: FocusArea, sub: SubMission) {
    const count = linked(area.name, sub.name).length;
    if (count) return notify("Can't remove yet", `Reassign the ${count} task${count === 1 ? "" : "s"} linked to ${sub.name} first.`);
    updateArea(area.id, { subs: area.subs.filter((s) => s.id !== sub.id) });
  }

  function commitRename() {
    if (!renaming) return;
    const value = renaming.value.trim();
    const area = mission.areas.find((a) => a.id === renaming.areaId);
    if (!area || !value) return setRenaming(null);
    if (renaming.subId) {
      const sub = area.subs.find((s) => s.id === renaming.subId);
      if (sub && sub.name !== value) { updateSub(area.id, sub.id, { name: value }); onRename(area.name, sub.name, value); }
    } else if (area.name !== value) {
      updateArea(area.id, { name: value });
      onRename(area.name, null, value);
    }
    setRenaming(null);
  }

  const renameInput = (
    <input className="rename-input" autoFocus value={renaming?.value ?? ""} onChange={(e) => setRenaming((r) => r && { ...r, value: e.target.value })} onBlur={commitRename} onKeyDown={(e) => { if (e.key === "Enter") commitRename(); if (e.key === "Escape") setRenaming(null); }} aria-label="New name" />
  );

  return (
    <div className="workspace-view">
      <section className="page-intro">
        <div><span className="eyebrow">Personal compass</span><h1>Your mission, your map.</h1><p>Shape the statement that guides every choice, and the focus areas that bring it to life.</p></div>
        <button id="missions-new-task" className="primary-button" onClick={() => openTask({ mission: mission.areas[0]?.name })}><Icon name="plus" /> Mission task</button>
      </section>

      <section className={`compass-hero ${editing ? "is-editing" : ""}`}>
        <div className="compass-hero-art" />
        <div className="compass-hero-top">
          <span className="compass-label"><Icon name="target" size={15} /> My mission statement</span>
          <span className="version-pill">Version {mission.versions.length} · Updated {formatDate(current.date, language)}</span>
        </div>
        {editing ? (
          <div className="compass-edit">
            <div className="compass-edit-main">
              <textarea id="mission-editor" className="compass-editor" autoFocus value={draftText} onChange={(e) => setDraftText(e.target.value)} aria-label="Mission statement" />
              <input id="mission-change-note" className="compass-note" value={draftNote} onChange={(e) => setDraftNote(e.target.value)} placeholder="What changed and why? (saved with this version)" />
              <div className="compass-edit-foot">
                <small>{trimmed.length < 20 ? "Write at least 20 characters." : trimmed === current.text ? "No changes yet." : `${trimmed.split(/\s+/).length} words · will be saved as version ${mission.versions.length + 1}`}</small>
                <button type="button" className="compass-ghost" onClick={() => setEditing(false)}>Cancel</button>
                <button type="button" id="mission-save" className="compass-primary" disabled={!canSave} onClick={saveVersion}>Save new version</button>
              </div>
            </div>
            <aside className="compass-prompts">
              <span>Reflect before you write</span>
              {reflectionPrompts.map((p) => <p key={p}><Icon name="spark" size={13} />{p}</p>)}
            </aside>
          </div>
        ) : (
          <blockquote>“{current.text}”</blockquote>
        )}
        <div className="compass-foot">
          <div className="compass-chips">
            <span className="chip-label">Values</span>{mission.values.map((v) => <span key={v}>{v}</span>)}
            <span className="chip-label">Roles</span>{mission.roles.map((r) => <span key={r}>{r}</span>)}
          </div>
          {!editing && <button id="mission-edit" className="compass-primary" onClick={startEdit}><Icon name="edit" size={14} /> Edit statement</button>}
        </div>
      </section>

      <div className="mission-stats">
        {[[stats.areas, "Focus areas", "target"], [stats.subs, "Sub-missions", "layers"], [stats.linkedCount, "Linked tasks", "check"], [`${stats.done}%`, "Completed", "insights"]].map(([value, label, icon]) => (
          <article className="panel" key={label}><span className="stat-icon"><Icon name={icon as "target"} size={16} /></span><div><strong>{value}</strong><small>{label}</small></div></article>
        ))}
      </div>

      <div className="missions-grid">
        <section className="panel focus-panel">
          <div className="panel-heading">
            <div><span className="eyebrow">Mission hierarchy</span><h2>Focus areas & sub-missions</h2></div>
          </div>
          <p className="focus-hint">Every task links to a focus area or sub-mission. Progress is calculated from linked tasks.</p>

          <div className="area-list">
            {mission.areas.map((area) => {
              const areaTasks = linked(area.name);
              const pct = progress(areaTasks);
              const open = !collapsed.includes(area.id);
              return (
                <article className={`area-card ${area.color}`} key={area.id}>
                  <header>
                    <button className="area-toggle" aria-expanded={open} aria-label={`${open ? "Collapse" : "Expand"} ${area.name}`} onClick={() => setCollapsed((c) => open ? [...c, area.id] : c.filter((id) => id !== area.id))}><Icon name="chevron" size={16} /></button>
                    <div className="area-title">
                      {renaming?.areaId === area.id && !renaming.subId ? renameInput : <strong>{area.name}</strong>}
                      <small>{area.description}</small>
                    </div>
                    <select className={`status-select ${area.status}`} value={area.status} onChange={(e) => updateArea(area.id, { status: e.target.value as TaskStatus })} aria-label={`${area.name} status`}>
                      {(Object.keys(statusInfo) as TaskStatus[]).map((s) => <option key={s} value={s}>{statusInfo[s]}</option>)}
                    </select>
                    <div className="area-ring" style={{ ["--pct" as string]: `${pct * 3.6}deg` }}><span>{pct}%</span></div>
                    <div className="row-actions">
                      <button aria-label={`Add task to ${area.name}`} title="Add task" onClick={() => openTask({ mission: area.name })}><Icon name="plus" size={14} /></button>
                      <button aria-label={`Rename ${area.name}`} title="Rename" onClick={() => setRenaming({ areaId: area.id, value: area.name })}><Icon name="edit" size={14} /></button>
                      <button aria-label={`Remove ${area.name}`} title="Remove" onClick={() => deleteArea(area)}><Icon name="trash" size={14} /></button>
                    </div>
                  </header>
                  <div className="area-meter"><i style={{ width: `${pct}%` }} /></div>
                  <small className="area-meta">{areaTasks.filter((t) => t.status === "completed").length} of {areaTasks.length} tasks done · {area.subs.length} sub-mission{area.subs.length === 1 ? "" : "s"}</small>

                  {open && (
                    <ul className="sub-list">
                      {area.subs.map((sub) => {
                        const subTasks = linked(area.name, sub.name);
                        const subPct = progress(subTasks);
                        return (
                          <li key={sub.id}>
                            <span className="tree-line" />
                            <div className="sub-title">
                              {renaming?.subId === sub.id ? renameInput : <strong>{sub.name}</strong>}
                              {sub.description && <small>{sub.description}</small>}
                            </div>
                            <select className={`status-select small ${sub.status}`} value={sub.status} onChange={(e) => updateSub(area.id, sub.id, { status: e.target.value as TaskStatus })} aria-label={`${sub.name} status`}>
                              {(Object.keys(statusInfo) as TaskStatus[]).map((s) => <option key={s} value={s}>{statusInfo[s]}</option>)}
                            </select>
                            <div className="sub-meter" title={`${subPct}% complete`}><i style={{ width: `${subPct}%` }} /></div>
                            <span className="sub-count">{subTasks.length} task{subTasks.length === 1 ? "" : "s"}</span>
                            <div className="row-actions">
                              <button aria-label={`Add task to ${sub.name}`} title="Add task" onClick={() => openTask({ mission: area.name, subMission: sub.name })}><Icon name="plus" size={13} /></button>
                              <button aria-label={`Rename ${sub.name}`} title="Rename" onClick={() => setRenaming({ areaId: area.id, subId: sub.id, value: sub.name })}><Icon name="edit" size={13} /></button>
                              <button aria-label={`Remove ${sub.name}`} title="Remove" onClick={() => deleteSub(area, sub)}><Icon name="trash" size={13} /></button>
                            </div>
                          </li>
                        );
                      })}
                      <li className="add-sub">
                        <span className="tree-line" />
                        <Icon name="plus" size={13} />
                        <input value={newSub[area.id] ?? ""} onChange={(e) => setNewSub((s) => ({ ...s, [area.id]: e.target.value }))} onKeyDown={(e) => { if (e.key === "Enter") addSub(area); }} placeholder={`Add a sub-mission to ${area.name}`} aria-label={`New sub-mission for ${area.name}`} />
                        {(newSub[area.id] ?? "").trim() && <button onClick={() => addSub(area)}>Add</button>}
                      </li>
                    </ul>
                  )}
                </article>
              );
            })}
          </div>

          <div className="add-area">
            <Icon name="target" size={16} />
            <input id="new-focus-area" value={newArea} onChange={(e) => setNewArea(e.target.value)} onKeyDown={(e) => { if (e.key === "Enter") addArea(); }} placeholder="New focus area, e.g. Learning, Community, Finances" />
            <button className="secondary-button" disabled={!newArea.trim()} onClick={addArea}>Add focus area</button>
          </div>
        </section>

        <aside className="panel history-panel">
          <span className="eyebrow">Version history</span>
          <h2>How your compass evolved</h2>
          <ol className="timeline">
            {mission.versions.map((v, i) => (
              <li key={v.id}>
                <button className={`${selectedVersion === v.id ? "selected" : ""} ${i === 0 ? "current" : ""}`} onClick={() => setSelectedVersion(v.id)}>
                  <b />
                  <span>
                    <strong>{versionLabel(i)}<em>{formatDate(v.date, language)}</em></strong>
                    <small>{v.note}</small>
                  </span>
                </button>
              </li>
            ))}
          </ol>

          {selected && selectedIndex > 0 ? (
            <div className="compare">
              <div className="compare-head"><span>{versionLabel(selectedIndex)} → Current</span><span className="legend-chips"><i className="add">added</i><i className="del">removed</i></span></div>
              <p className="diff">{diffWords(selected.text, current.text).map((w, i) => <span key={i} className={w.type}>{w.word} </span>)}</p>
              <button className="ghost-button" onClick={() => restore(selected, versionLabel(selectedIndex))}><Icon name="review" size={14} /> Restore this version</button>
            </div>
          ) : (
            <div className="compare empty"><Icon name="spark" size={16} /><p>Select an earlier version to see exactly how your words have changed.</p></div>
          )}
        </aside>
      </div>
    </div>
  );
}
