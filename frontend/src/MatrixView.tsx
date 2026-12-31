import { useMemo, useState } from "react";
import Icon from "./Icon";
import TaskFilterBar, { FilterState, filterTasks, initialFilters } from "./TaskFilterBar";
import { Quadrant, quadrantInfo, Task } from "./TaskDrawer";

const quadrants: { q: Quadrant; title: string; color: string }[] = [
  { q: "q1", title: "Do now", color: "coral" },
  { q: "q2", title: "Schedule", color: "mustard" },
  { q: "q3", title: "Delegate", color: "blue" },
  { q: "q4", title: "Limit", color: "gray" },
];

type Props = {
  tasks: Task[];
  openTask: (draft?: Partial<Task>) => void;
  onMoveTask: (taskId: string, targetQuadrant: Quadrant) => void;
  availableMissions: string[];
};

export default function MatrixView({ tasks, openTask, onMoveTask, availableMissions }: Props) {
  const [filters, setFilters] = useState<FilterState>(initialFilters);

  const filteredTasks = useMemo(() => {
    return filterTasks(tasks, filters);
  }, [tasks, filters]);

  // Dynamic statistics from tasks
  const stats = useMemo(() => {
    const q2Tasks = tasks.filter((t) => !t.archived && t.quadrant === "q2");
    const q2Minutes = q2Tasks.reduce((sum, t) => sum + (t.timeSpent > 0 ? t.timeSpent : t.effort), 0);
    const hours = Math.floor(q2Minutes / 60);
    const mins = q2Minutes % 60;
    return {
      q2Count: q2Tasks.length,
      q2Time: `${hours}h ${mins > 0 ? `${mins}m` : ""}`,
    };
  }, [tasks]);

  return (
    <div className="workspace-view">
      <section className="page-intro">
        <div>
          <span className="eyebrow">Covey prioritization</span>
          <h1>Protect what matters most.</h1>
          <p>Drag work between quadrants as urgency and importance change.</p>
        </div>
        <button
          type="button"
          className="primary-button"
          onClick={() => openTask({ quadrant: "q2" })}
        >
          <Icon name="plus" /> Add to matrix
        </button>
      </section>

      {/* Working Filters */}
      <div className="matrix-toolbar">
        <TaskFilterBar
          filters={filters}
          setFilters={setFilters}
          availableMissions={availableMissions}
          totalShown={filteredTasks.length}
        />
      </div>

      <div className="matrix-axes">
        <span>Important ↑</span>
        <span>← Urgent · Not urgent →</span>
      </div>

      <section className="full-matrix" aria-label="Covey Matrix Quadrants">
        {quadrants.map((quad) => {
          const quadTasks = filteredTasks.filter((t) => t.quadrant === quad.q);
          const info = quadrantInfo[quad.q];

          return (
            <article
              className={`matrix-column ${quad.color}`}
              key={quad.q}
              onDragOver={(e) => e.preventDefault()}
              onDrop={(e) => {
                const taskId = e.dataTransfer.getData("task");
                if (taskId) {
                  onMoveTask(taskId, quad.q);
                }
              }}
            >
              <div className="matrix-head">
                <span>
                  <b>{info.label}</b>
                  <strong>{info.title}</strong>
                  <small>{info.hint}</small>
                </span>
                <em>{quadTasks.length}</em>
              </div>

              <div className="matrix-cards">
                {quadTasks.map((task) => (
                  <button
                    key={task.id}
                    type="button"
                    draggable
                    onDragStart={(e) => e.dataTransfer.setData("task", task.id)}
                    onClick={() => openTask({ id: task.id })}
                    className={`matrix-card ${task.status === "completed" ? "is-done" : ""}`}
                  >
                    <span className="drag-dots" aria-hidden="true">⠿</span>
                    <span>
                      <strong>{task.title}</strong>
                      <small>
                        {task.context || task.location || `${task.effort}m`}
                        {task.subMission ? ` · ${task.subMission}` : ""}
                      </small>
                    </span>
                    {task.status === "completed" ? (
                      <span className="card-done-badge"><Icon name="check" size={12} /></span>
                    ) : (
                      <Icon name="more" size={14} />
                    )}
                  </button>
                ))}

                {quadTasks.length === 0 && (
                  <div className="matrix-empty-slot">
                    <small>No tasks here. Drop items to prioritize.</small>
                  </div>
                )}
              </div>

              <button
                type="button"
                className="matrix-add"
                onClick={() => openTask({ quadrant: quad.q })}
              >
                <Icon name="plus" size={14} /> Add task
              </button>
            </article>
          );
        })}
      </section>

      <div className="offline-banner">
        <Icon name="target" />
        <span>
          <strong>Q2 is your growth zone.</strong> You have {stats.q2Count} prioritized tasks ({stats.q2Time} planned investment) aligned with your personal mission compass.
        </span>
      </div>
    </div>
  );
}
