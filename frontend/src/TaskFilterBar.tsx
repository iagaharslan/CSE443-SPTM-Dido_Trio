import { useId, useState } from "react";
import Icon from "./Icon";
import { contexts, isoDate, Task } from "./TaskDrawer";

export type SortOption = "default" | "dueDate" | "quadrant" | "created";

export type FilterState = {
  mission: string;
  context: string;
  dueDate: string;
  status: string;
  search: string;
  sortBy: SortOption;
};

export const initialFilters: FilterState = {
  mission: "all",
  context: "all",
  dueDate: "all",
  status: "all",
  search: "",
  sortBy: "default",
};

export function filterTasks(tasks: Task[], filters: FilterState): Task[] {
  const today = isoDate(0);
  const weekEnd = isoDate(7);

  const filtered = tasks.filter((t) => {
    if (t.archived) return false;

    // Search query
    if (filters.search) {
      const q = filters.search.toLowerCase();
      const match =
        t.title.toLowerCase().includes(q) ||
        t.description.toLowerCase().includes(q) ||
        t.tags.some((tag) => tag.toLowerCase().includes(q)) ||
        (t.location && t.location.toLowerCase().includes(q));
      if (!match) return false;
    }

    // Mission filter
    if (filters.mission !== "all" && t.mission !== filters.mission) {
      return false;
    }

    // Context filter (supports multi-context strings)
    if (filters.context !== "all" && !t.context.split(/\s+/).includes(filters.context)) {
      return false;
    }

    // Due date filter
    if (filters.dueDate !== "all") {
      if (filters.dueDate === "today" && t.dueDate !== today) return false;
      if (filters.dueDate === "week" && (!t.dueDate || t.dueDate < today || t.dueDate > weekEnd)) return false;
      if (filters.dueDate === "overdue" && (!t.dueDate || t.dueDate >= today || t.status === "completed")) return false;
      if (filters.dueDate === "no-date" && t.dueDate !== "") return false;
    }

    // Status filter
    if (filters.status !== "all") {
      if (filters.status === "active" && (t.status === "completed" || t.status === "deferred")) return false;
      if (filters.status === "completed" && t.status !== "completed") return false;
      if (filters.status === "deferred" && t.status !== "deferred") return false;
    }

    return true;
  });

  if (filters.sortBy === "dueDate") {
    return [...filtered].sort((a, b) => {
      if (!a.dueDate && !b.dueDate) return 0;
      if (!a.dueDate) return 1;
      if (!b.dueDate) return -1;
      return `${a.dueDate} ${a.dueTime}`.localeCompare(`${b.dueDate} ${b.dueTime}`);
    });
  }

  if (filters.sortBy === "quadrant") {
    const order = { q1: 1, q2: 2, q3: 3, q4: 4 };
    return [...filtered].sort((a, b) => order[a.quadrant] - order[b.quadrant]);
  }

  if (filters.sortBy === "created") {
    return [...filtered].reverse();
  }

  return filtered;
}

type Props = {
  filters: FilterState;
  setFilters: React.Dispatch<React.SetStateAction<FilterState>>;
  availableMissions: string[];
  availableContexts?: string[];
  totalShown: number;
};

export default function TaskFilterBar({ filters, setFilters, availableMissions, availableContexts, totalShown }: Props) {
  const [openDropdown, setOpenDropdown] = useState<string | null>(null);
  const filterId = useId();
  const activeContexts = availableContexts ?? contexts;

  const isFiltered =
    filters.mission !== "all" ||
    filters.context !== "all" ||
    filters.dueDate !== "all" ||
    filters.status !== "all" ||
    filters.search !== "" ||
    filters.sortBy !== "default";

  const toggle = (name: string) => {
    setOpenDropdown((cur) => (cur === name ? null : name));
  };

  const close = () => setOpenDropdown(null);

  return (
    <div className="filter-bar-container">
      <div className="filter-row-active" role="toolbar" aria-label="Task filters">
        {/* Mission Filter */}
        <div className="filter-dropdown-wrapper">
          <button
            type="button"
            className={`filter-chip ${filters.mission !== "all" ? "is-active" : ""}`}
            onClick={() => toggle("mission")}
            aria-expanded={openDropdown === "mission"}
            aria-haspopup="listbox"
          >
            <Icon name="target" size={13} />
            <span>{filters.mission === "all" ? "Mission" : filters.mission}</span>
            <Icon name="chevron" size={11} />
          </button>
          {openDropdown === "mission" && (
            <div className="filter-menu" role="listbox">
              <button
                type="button"
                className={filters.mission === "all" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, mission: "all" }));
                  close();
                }}
              >
                All missions
              </button>
              {availableMissions.map((m) => (
                <button
                  type="button"
                  key={m}
                  className={filters.mission === m ? "selected" : ""}
                  onClick={() => {
                    setFilters((f) => ({ ...f, mission: m }));
                    close();
                  }}
                >
                  {m}
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Context Filter */}
        <div className="filter-dropdown-wrapper">
          <button
            type="button"
            className={`filter-chip ${filters.context !== "all" ? "is-active" : ""}`}
            onClick={() => toggle("context")}
            aria-expanded={openDropdown === "context"}
            aria-haspopup="listbox"
          >
            <Icon name="briefcase" size={13} />
            <span>{filters.context === "all" ? "Context" : filters.context}</span>
            <Icon name="chevron" size={11} />
          </button>
          {openDropdown === "context" && (
            <div className="filter-menu" role="listbox">
              <button
                type="button"
                className={filters.context === "all" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, context: "all" }));
                  close();
                }}
              >
                All contexts
              </button>
              {activeContexts.map((c) => (
                <button
                  type="button"
                  key={c}
                  className={filters.context === c ? "selected" : ""}
                  onClick={() => {
                    setFilters((f) => ({ ...f, context: c }));
                    close();
                  }}
                >
                  {c}
                </button>
              ))}
            </div>
          )}
        </div>

        {/* Due Date Filter */}
        <div className="filter-dropdown-wrapper">
          <button
            type="button"
            className={`filter-chip ${filters.dueDate !== "all" ? "is-active" : ""}`}
            onClick={() => toggle("dueDate")}
            aria-expanded={openDropdown === "dueDate"}
            aria-haspopup="listbox"
          >
            <Icon name="calendar" size={13} />
            <span>
              {filters.dueDate === "all"
                ? "Due date"
                : filters.dueDate === "today"
                ? "Due today"
                : filters.dueDate === "week"
                ? "This week"
                : filters.dueDate === "overdue"
                ? "Overdue"
                : "No date"}
            </span>
            <Icon name="chevron" size={11} />
          </button>
          {openDropdown === "dueDate" && (
            <div className="filter-menu" role="listbox">
              <button
                type="button"
                className={filters.dueDate === "all" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, dueDate: "all" }));
                  close();
                }}
              >
                Any date
              </button>
              <button
                type="button"
                className={filters.dueDate === "today" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, dueDate: "today" }));
                  close();
                }}
              >
                Due today
              </button>
              <button
                type="button"
                className={filters.dueDate === "week" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, dueDate: "week" }));
                  close();
                }}
              >
                This week
              </button>
              <button
                type="button"
                className={filters.dueDate === "overdue" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, dueDate: "overdue" }));
                  close();
                }}
              >
                Overdue
              </button>
              <button
                type="button"
                className={filters.dueDate === "no-date" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, dueDate: "no-date" }));
                  close();
                }}
              >
                Unscheduled
              </button>
            </div>
          )}
        </div>

        {/* Status Filter */}
        <div className="filter-dropdown-wrapper">
          <button
            type="button"
            className={`filter-chip ${filters.status !== "all" ? "is-active" : ""}`}
            onClick={() => toggle("status")}
            aria-expanded={openDropdown === "status"}
            aria-haspopup="listbox"
          >
            <Icon name="check" size={13} />
            <span>
              {filters.status === "all"
                ? "Status"
                : filters.status === "active"
                ? "Active"
                : filters.status === "completed"
                ? "Completed"
                : "Deferred"}
            </span>
            <Icon name="chevron" size={11} />
          </button>
          {openDropdown === "status" && (
            <div className="filter-menu" role="listbox">
              <button
                type="button"
                className={filters.status === "all" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, status: "all" }));
                  close();
                }}
              >
                All status
              </button>
              <button
                type="button"
                className={filters.status === "active" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, status: "active" }));
                  close();
                }}
              >
                Active only
              </button>
              <button
                type="button"
                className={filters.status === "completed" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, status: "completed" }));
                  close();
                }}
              >
                Completed
              </button>
              <button
                type="button"
                className={filters.status === "deferred" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, status: "deferred" }));
                  close();
                }}
              >
                Deferred
              </button>
            </div>
          )}
        </div>

        {/* Sort By Dropdown (FR-23) */}
        <div className="filter-dropdown-wrapper">
          <button
            type="button"
            className={`filter-chip ${filters.sortBy !== "default" ? "is-active" : ""}`}
            onClick={() => toggle("sortBy")}
            aria-expanded={openDropdown === "sortBy"}
            aria-haspopup="listbox"
          >
            <Icon name="layers" size={13} />
            <span>
              {filters.sortBy === "default"
                ? "Sort by"
                : filters.sortBy === "dueDate"
                ? "Sort: Due date"
                : filters.sortBy === "quadrant"
                ? "Sort: Quadrant"
                : "Sort: Created"}
            </span>
            <Icon name="chevron" size={11} />
          </button>
          {openDropdown === "sortBy" && (
            <div className="filter-menu" role="listbox">
              <button
                type="button"
                className={filters.sortBy === "default" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, sortBy: "default" }));
                  close();
                }}
              >
                Default order
              </button>
              <button
                type="button"
                className={filters.sortBy === "dueDate" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, sortBy: "dueDate" }));
                  close();
                }}
              >
                Due date (earliest first)
              </button>
              <button
                type="button"
                className={filters.sortBy === "quadrant" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, sortBy: "quadrant" }));
                  close();
                }}
              >
                Quadrant (Q1 → Q4)
              </button>
              <button
                type="button"
                className={filters.sortBy === "created" ? "selected" : ""}
                onClick={() => {
                  setFilters((f) => ({ ...f, sortBy: "created" }));
                  close();
                }}
              >
                Creation date (newest first)
              </button>
            </div>
          )}
        </div>

        {/* Clear Filters Reset */}
        {isFiltered && (
          <button
            type="button"
            className="filter-reset-btn"
            onClick={() => setFilters(initialFilters)}
            title="Reset all filters"
          >
            <Icon name="x" size={12} />
            <span>Reset</span>
          </button>
        )}
      </div>

      <div className="filter-meta-count">
        <span>{totalShown} item{totalShown === 1 ? "" : "s"} shown</span>
      </div>
    </div>
  );
}
