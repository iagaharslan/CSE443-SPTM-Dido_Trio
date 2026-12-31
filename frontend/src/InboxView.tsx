import { useMemo, useState } from "react";
import Icon from "./Icon";
import TaskFilterBar, { FilterState, filterTasks, initialFilters } from "./TaskFilterBar";
import { Quadrant, Task } from "./TaskDrawer";

type Props = {
  tasks: Task[];
  openTask: (draft?: Partial<Task>) => void;
  toggleTask: (id: string) => void;
  availableMissions: string[];
  availableContexts?: string[];
  onDeferTask?: (task: Task) => void;
  onDiscardTask?: (task: Task) => void;
};

export default function InboxView({
  tasks,
  openTask,
  toggleTask,
  availableMissions,
  availableContexts,
  onDeferTask,
  onDiscardTask,
}: Props) {
  const [tab, setTab] = useState<string>("Inbox");
  const [filters, setFilters] = useState<FilterState>(initialFilters);
  const [groupByContext, setGroupByContext] = useState<boolean>(true);

  const groups = ["Inbox", "Next Actions", "Waiting For", "Someday"];

  // Categorize tasks into GTD buckets
  const buckets = useMemo(() => {
    const live = tasks.filter((t) => !t.archived);

    // Inbox: Needs clarification or has no context and no due date
    const inbox = live.filter(
      (t) =>
        t.status !== "completed" &&
        (t.description === "Just captured · needs clarification" || (!t.context && !t.dueDate))
    );

    // Next Actions: Actionable tasks ready to be worked on
    const nextActions = live.filter(
      (t) =>
        t.status !== "completed" &&
        t.status !== "deferred" &&
        t.description !== "Just captured · needs clarification" &&
        (Boolean(t.context) || Boolean(t.dueDate))
    );

    // Waiting For: Delegated or @calls / @errands / in-progress
    const waitingFor = live.filter(
      (t) =>
        t.status !== "completed" &&
        (t.context === "@calls" || t.quadrant === "q3" || t.tags.includes("waiting"))
    );

    // Someday: Deferred or Q4
    const someday = live.filter(
      (t) => t.status === "deferred" || t.quadrant === "q4" || t.tags.includes("someday")
    );

    return { inbox, nextActions, waitingFor, someday };
  }, [tasks]);

  const currentBucketTasks = useMemo(() => {
    switch (tab) {
      case "Inbox":
        return buckets.inbox;
      case "Next Actions":
        return buckets.nextActions;
      case "Waiting For":
        return buckets.waitingFor;
      case "Someday":
        return buckets.someday;
      default:
        return buckets.inbox;
    }
  }, [tab, buckets]);

  // Apply filters to current bucket
  const filteredTasks = useMemo(() => {
    return filterTasks(currentBucketTasks, filters);
  }, [currentBucketTasks, filters]);

  // Inbox zero calculation
  const inboxTotal = buckets.inbox.length;
  const inboxZeroPercent = inboxTotal === 0 ? 100 : Math.max(0, Math.round(((10 - Math.min(10, inboxTotal)) / 10) * 100));

  return (
    <div className="workspace-view">
      <section className="page-intro">
        <div>
          <span className="eyebrow">GTD workflow</span>
          <h1>Clear mind, trusted system.</h1>
          <p>Clarify what each commitment means and choose the very next action.</p>
        </div>
        <button
          type="button"
          className="primary-button"
          onClick={() => openTask({ description: "Just captured · needs clarification" })}
        >
          <Icon name="plus" /> New task
        </button>
      </section>

      {/* Segmented Bucket Tabs */}
      <div className="view-toolbar">
        <div className="segmented" role="tablist" aria-label="GTD Workflows">
          {groups.map((item) => {
            const count =
              item === "Inbox"
                ? buckets.inbox.length
                : item === "Next Actions"
                ? buckets.nextActions.length
                : item === "Waiting For"
                ? buckets.waitingFor.length
                : buckets.someday.length;

            return (
              <button
                key={item}
                type="button"
                role="tab"
                aria-selected={tab === item}
                className={tab === item ? "active" : ""}
                onClick={() => setTab(item)}
              >
                {item}
                <em>{count}</em>
              </button>
            );
          })}
        </div>
      </div>

      {/* Working Filters */}
      <div className="inbox-toolbar-filters">
        <TaskFilterBar
          filters={filters}
          setFilters={setFilters}
          availableMissions={availableMissions}
          availableContexts={availableContexts}
          totalShown={filteredTasks.length}
        />
      </div>

      <div className="list-layout">
        <section className="panel task-list-panel" aria-label="Task list">
          <div className="list-title">
            <div>
              <h2>{tab}</h2>
              <p>
                {tab === "Inbox"
                  ? "Process each item until your inbox is clear."
                  : tab === "Next Actions"
                  ? "Organized commitments ready for immediate action."
                  : tab === "Waiting For"
                  ? "Commitments delegated or waiting on external response."
                  : "Ideas and deferred projects for future reflection."}
              </p>
            </div>
            <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
              {tab === "Next Actions" && (
                <button
                  type="button"
                  className={`filter-chip ${groupByContext ? "is-active" : ""}`}
                  style={{ fontSize: "12px", padding: "4px 10px" }}
                  onClick={() => setGroupByContext((v) => !v)}
                >
                  <Icon name="layers" size={12} />
                  <span>Group by Context</span>
                </button>
              )}
              <span>{filteredTasks.length} shown</span>
            </div>
          </div>

          <div className="gtd-tasks-list">
            {tab === "Next Actions" && groupByContext ? (
              Array.from(
                filteredTasks.reduce((acc, t) => {
                  const primaryCtx = t.context.split(/\s+/).filter(Boolean)[0] || "Unassigned context";
                  const list = acc.get(primaryCtx) || [];
                  list.push(t);
                  acc.set(primaryCtx, list);
                  return acc;
                }, new Map<string, Task[]>())
              ).map(([ctxName, groupTasks]) => (
                <div key={ctxName} style={{ marginBottom: "12px" }}>
                  <div
                    style={{
                      display: "flex",
                      justifyContent: "space-between",
                      alignItems: "center",
                      padding: "6px 12px",
                      fontSize: "12px",
                      fontWeight: 700,
                      color: "var(--brand, #5C0A15)",
                      background: "rgba(92, 10, 21, 0.05)",
                      borderRadius: "8px",
                      marginBottom: "6px",
                    }}
                  >
                    <span>{ctxName}</span>
                    <small>{groupTasks.length} next action{groupTasks.length === 1 ? "" : "s"}</small>
                  </div>
                  {groupTasks.map((task) => (
                    <article className={`gtd-row ${task.status === "completed" ? "completed" : ""}`} key={task.id}>
                      <button
                        type="button"
                        className="check"
                        onClick={() => toggleTask(task.id)}
                        aria-label={`Complete ${task.title}`}
                      >
                        {task.status === "completed" && <Icon name="check" size={13} />}
                      </button>

                      <button
                        type="button"
                        className="gtd-main"
                        onClick={() => openTask({ id: task.id })}
                      >
                        <strong>{task.title}</strong>
                        <small>
                          {`${task.mission}${task.subMission ? ` › ${task.subMission}` : ""} · ${task.effort}m`}
                        </small>
                      </button>

                      {task.context && <span className="context-tag">{task.context}</span>}

                      <span className={`quad-tag ${task.quadrant}`}>
                        {task.quadrant.toUpperCase()}
                      </span>

                      <button
                        type="button"
                        className="icon-button"
                        onClick={() => openTask({ id: task.id })}
                        aria-label="Edit task"
                      >
                        <Icon name="more" size={14} />
                      </button>
                    </article>
                  ))}
                </div>
              ))
            ) : (
              filteredTasks.map((task) => (
                <article className={`gtd-row ${task.status === "completed" ? "completed" : ""}`} key={task.id}>
                  <button
                    type="button"
                    className="check"
                    onClick={() => toggleTask(task.id)}
                    aria-label={`Complete ${task.title}`}
                  >
                    {task.status === "completed" && <Icon name="check" size={13} />}
                  </button>

                  <button
                    type="button"
                    className="gtd-main"
                    onClick={() => openTask({ id: task.id })}
                  >
                    <strong>{task.title}</strong>
                    <small>
                      {task.description === "Just captured · needs clarification"
                        ? "Unclarified · Captured in Inbox"
                        : `${task.mission}${task.subMission ? ` › ${task.subMission}` : ""} · ${task.effort}m`}
                    </small>
                  </button>

                  {tab === "Inbox" && (
                    <div className="gtd-inbox-actions">
                      <button
                        type="button"
                        className="ghost-button"
                        style={{ padding: "3px 8px", fontSize: "11px" }}
                        onClick={() =>
                          openTask({
                            id: task.id,
                            description:
                              task.description === "Just captured · needs clarification"
                                ? ""
                                : task.description,
                            context: task.context || "@work",
                          })
                        }
                        title="Clarify and convert to actionable Task"
                      >
                        Make Task
                      </button>
                      {onDeferTask && (
                        <button
                          type="button"
                          className="ghost-button"
                          style={{ padding: "3px 8px", fontSize: "11px" }}
                          onClick={() => onDeferTask(task)}
                          title="Move to Someday / Maybe (Deferred)"
                        >
                          Someday
                        </button>
                      )}
                      {onDiscardTask && (
                        <button
                          type="button"
                          className="ghost-button"
                          style={{ padding: "3px 8px", fontSize: "11px", color: "#b42318" }}
                          onClick={() => onDiscardTask(task)}
                          title="Discard Inbox item"
                        >
                          Trash
                        </button>
                      )}
                    </div>
                  )}

                  {task.context && <span className="context-tag">{task.context}</span>}

                  <span className={`quad-tag ${task.quadrant}`}>
                    {task.quadrant.toUpperCase()}
                  </span>

                  <button
                    type="button"
                    className="icon-button"
                    onClick={() => openTask({ id: task.id })}
                    aria-label="Edit task"
                  >
                    <Icon name="more" size={14} />
                  </button>
                </article>
              ))
            )}

            {filteredTasks.length === 0 && (
              <div className="gtd-empty-notice">
                <Icon name="check" size={24} />
                <strong>
                  {tab === "Inbox" ? "Inbox zero achieved!" : `No items in ${tab}`}
                </strong>
                <p>
                  {tab === "Inbox"
                    ? "Your mind is clear. All captured commitments have been clarified."
                    : "No tasks match your current filter criteria."}
                </p>
              </div>
            )}
          </div>

          <button
            type="button"
            className="add-row"
            onClick={() =>
              openTask(
                tab === "Inbox"
                  ? { description: "Just captured · needs clarification" }
                  : tab === "Waiting For"
                  ? { context: "@calls", quadrant: "q3" }
                  : tab === "Someday"
                  ? { status: "deferred", quadrant: "q4" }
                  : { context: "@focus", quadrant: "q2" }
              )
            }
          >
            <Icon name="plus" size={16} /> Capture another item
          </button>
        </section>

        {/* Processing Guide Aside */}
        <aside className="panel processing-guide" aria-label="GTD Processing Guide">
          <span className="eyebrow">GTD processing</span>
          <h2>What is it?</h2>

          <div className={`guide-step ${tab === "Inbox" ? "active" : ""}`}>
            <b>1</b>
            <span>
              <strong>Is it actionable?</strong>
              <small>If no, trash, reference, or incubate it in Someday.</small>
            </span>
          </div>

          <div className={`guide-step ${tab === "Next Actions" ? "active" : ""}`}>
            <b>2</b>
            <span>
              <strong>What’s the next action?</strong>
              <small>Make it visible, physical, and assign a context.</small>
            </span>
          </div>

          <div className="guide-step">
            <b>3</b>
            <span>
              <strong>Will it take 2 minutes?</strong>
              <small>If yes, do it now before filing it.</small>
            </span>
          </div>

          <div className="inbox-goal">
            <Icon name="inbox" />
            <span>
              <strong>Inbox zero</strong>
              <small>{inboxTotal} item{inboxTotal === 1 ? "" : "s"} to clarify</small>
            </span>
            <em>{inboxZeroPercent}%</em>
          </div>
        </aside>
      </div>
    </div>
  );
}
