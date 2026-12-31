# Dido Trio — Backend & Database Implementation Deliverable

> **Project Name:** Dido Trio (Smart Personal Task Manager)  
> **Document Purpose:** Technical handoff & architecture specification for Backend and Database implementation  
> **Frontend Status:** Complete, verified React 19 + TypeScript + Vite 8 web application (currently running with in-memory state)  
> **Target Audience:** Backend Engineers & Database Engineers

---

## 1. Executive Overview

**Dido Trio** is a Smart Personal Task Manager (SPTM) that unites two proven productivity methodologies into a single calm, intentional workspace:

1. **Stephen Covey’s *The 7 Habits of Highly Effective People***
   - Users author and evolve a **Personal Mission Statement** (with full version history, change notes, and word-level diffs) anchored by **Core Values**, **Life Roles**, **Focus Areas (Missions)**, and **Sub-missions**.
   - Tasks are prioritized across the four **Covey Time Management Matrix Quadrants**:
     - `q1` — **Do now** (Urgent · Important)
     - `q2` — **Schedule** (Not urgent · Important — the growth zone)
     - `q3` — **Delegate** (Urgent · Not important)
     - `q4` — **Limit** (Not urgent · Not important)

2. **David Allen’s *Getting Things Done (GTD)***
   - Low-friction **Quick Capture** (text + voice dictation) drops raw commitments into the **Inbox**.
   - Users clarify items via **Make Task** (moves to *Next Actions*), **Someday** (defers to *Someday / Maybe*), or **Trash** (discards).
   - Actionable items are organized by **GTD Contexts** (`@work`, `@home`, `@phone`, `@calls`, `@computer`, `@errands`, `@focus`, plus custom user-defined contexts) and reviewed during a 4-step **Weekly Review**.

### What Is Already Built (Frontend)
The frontend is fully implemented and verified with **0 TypeScript/build/runtime errors**. All 7 workspace views, drawers, modals, filters, drag-and-drop interactions, dark/light themes, English/Turkish localization, and JSON/CSV client exports work end-to-end against in-memory React state.

**Your job (Backend & Database):** Replace the in-memory state with persistent database storage, authentication, REST APIs, real analytics aggregation, and external calendar sync.

---

## 2. Running the Frontend Locally

```bash
# 1. Install dependencies (if needed)
npm install   # or pnpm install

# 2. Start the Vite dev server (defaults to port 8443)
npm run dev

# 3. Typecheck & production build
npx tsc --noEmit && npm run build
```

- **Local URL:** `http://localhost:8443/`
- **Tech Stack:** React 19, TypeScript 5.7, Vite 8, Tailwind CSS v4 (`@tailwindcss/vite`)

### Frontend Source Map

| File | Responsibility | State / Backend Touchpoints |
|---|---|---|
| `src/App.tsx` | Root shell, navigation, Today dashboard, Weekly Review, Insights, Global Search (`⌘K`), Notifications popover, Auth modal | Holds all top-level state (`tasks`, `mission`, `profile`, `calendars`, `notifications`, `productivity`, `contextsList`) — **primary integration point** |
| `src/TaskDrawer.tsx` | Create/Edit task slide-over, checklist, live focus timer, quadrant suggestion, multi-context picker, voice input, delete/archive with subtask cascade | Defines `Task`, `ChecklistItem`, `Quadrant`, `TaskStatus`, `TaskKind`, `suggestQuadrant()` |
| `src/InboxView.tsx` | GTD workflow tabs (`Inbox`, `Next Actions`, `Waiting For`, `Someday`), context grouping, `Make Task` / `Someday` / `Trash` actions | Consumes `tasks`, `contextsList`; triggers clarify, defer, discard |
| `src/MatrixView.tsx` | 2×2 Covey Matrix with drag-and-drop between quadrants + Q2 investment stats | Consumes `tasks`; triggers `onMoveTask(taskId, targetQuadrant)` |
| `src/CalendarView.tsx` | `Day`, `Week`, and `Month` calendar views, provider selector (`Google`, `Apple`, `Outlook`), sync trigger, `+ Follow-up` task creation | Consumes `tasks` (with `dueDate` + `dueTime`) + calendar events |
| `src/MissionsView.tsx` | Mission statement editor with version history & word diff, Focus Areas & Sub-missions hierarchy, inline renaming | Defines `MissionState`, `MissionVersion`, `FocusArea`, `SubMission`; triggers `onRename` propagation to tasks |
| `src/SettingsModal.tsx` | 5-tab settings modal (`Profile`, `Calendars`, `Notifications`, `Covey & GTD System`, `Data & Privacy`) + JSON/CSV exports | Defines `UserProfile`, `CalendarAccount`, `NotificationSettings`, `ProductivitySettings` |
| `src/TaskFilterBar.tsx` | Multi-criteria filtering (mission, context, dueDate, status, search) & sorting | Maps directly to `GET /api/v1/tasks` query parameters |

---

## 3. Domain Model & Entity-Relationship Diagram

```mermaid
erDiagram
    USERS ||--|| USER_SETTINGS : "has"
    USERS ||--o{ TASKS : "owns"
    USERS ||--o{ CONTEXTS : "defines"
    USERS ||--o{ MISSION_VERSIONS : "authors"
    USERS ||--o{ FOCUS_AREAS : "maintains"
    USERS ||--o{ CALENDAR_ACCOUNTS : "connects"
    USERS ||--o{ WEEKLY_REVIEWS : "completes"

    FOCUS_AREAS ||--o{ SUB_MISSIONS : "contains"
    FOCUS_AREAS ||--o{ TASKS : "aligns"
    SUB_MISSIONS ||--o{ TASKS : "aligns"

    TASKS ||--o{ TASKS : "parent_of (subtasks)"
    TASKS ||--o{ CHECKLIST_ITEMS : "has"
    TASKS }o--o{ CONTEXTS : "tagged_with"
    TASKS }o--o{ TAGS : "labeled_with"

    CALENDAR_ACCOUNTS ||--o{ CALENDAR_SUB_CALENDARS : "exposes"
    CALENDAR_ACCOUNTS ||--o{ CALENDAR_EVENTS : "syncs"
```

### Core Frontend Data Types (Exact Shapes)

#### 1. `Task` (`src/TaskDrawer.tsx`)
```ts
type Quadrant   = "q1" | "q2" | "q3" | "q4";
type TaskStatus = "not-started" | "in-progress" | "completed" | "deferred";
type TaskKind   = "work" | "meeting" | "personal" | "review";

type ChecklistItem = {
  id: string;
  text: string;
  done: boolean;
};

type Task = {
  id: string;
  title: string;
  description: string;        // Note: "Just captured · needs clarification" marks raw Inbox captures
  dueDate: string;            // ISO date "YYYY-MM-DD" or ""
  dueTime: string;            // 24h "HH:MM" or ""
  location: string;           // e.g. "Studio desk", "Google Meet"
  quadrant: Quadrant;         // Default: user's productivity.defaultQuadrant (default "q2")
  effort: number;             // Estimated minutes: 5, 15, 30, 45, 60, 90, 120, 180
  status: TaskStatus;         // Default: "not-started"
  mission: string;            // FocusArea name (recommend storing focus_area_id FK in DB)
  subMission: string;         // SubMission name (recommend storing sub_mission_id FK in DB)
  context: string;            // Space-separated GTD contexts e.g. "@work @focus" (normalize via join table in DB)
  tags: string[];             // Lowercase tags without "#" e.g. ["deep-work", "strategy"]
  parentId: string;           // Optional parent Task ID for hierarchical subtasks
  checklist: ChecklistItem[]; // Ordered checklist steps
  timeSpent: number;          // Total logged minutes
  reminder: string;           // "none" | "at-time" | "15m" | "1h" | "1d"
  archived: boolean;          // Soft-archive for achievement log / history
  kind: TaskKind;             // Visual category badge on Today & Calendar
};
```

#### 2. `MissionState` (`src/MissionsView.tsx`)
```ts
type AreaColor = "brand" | "gold" | "green" | "blue";

type SubMission = {
  id: string;
  name: string;
  description: string;
  status: TaskStatus;
};

type FocusArea = {
  id: string;
  name: string;
  description: string;
  color: AreaColor;
  status: TaskStatus;
  subs: SubMission[];
};

type MissionVersion = {
  id: string;
  text: string;    // Minimum 20 characters enforced in UI
  date: string;    // ISO date "YYYY-MM-DD"
  note: string;    // Change rationale note
};

type MissionState = {
  values: string[];           // Core values chips (e.g. ["Courage", "Connection", ...])
  roles: string[];            // Life roles chips (e.g. ["Leader", "Partner", ...])
  versions: MissionVersion[]; // Ordered newest-first (versions[0] is current)
  areas: FocusArea[];         // Top-level missions with nested sub-missions
};
```

#### 3. `UserProfile`, `CalendarAccount`, `NotificationSettings`, `ProductivitySettings` (`src/SettingsModal.tsx`)
```ts
type UserProfile = {
  name: string;
  email: string;
  timezone: string;          // e.g. "GMT+1 (Europe/London)"
  workStart: string;         // "09:00"
  workEnd: string;           // "17:30"
  dailyQ2GoalHours: number;  // e.g. 4
};

type CalendarAccount = {
  id: string;
  provider: "Google" | "Apple" | "Outlook";
  email: string;
  connected: boolean;
  twoWaySync: boolean;
  syncFrequency: string;     // "Instant (Push)" | "Every 15 minutes" | "Hourly"
  calendars: { id: string; name: string; enabled: boolean }[];
  lastSynced: string;        // ISO timestamp in DB
};

type NotificationSettings = {
  defaultReminder: string;       // "none" | "at-time" | "15m" | "1h" | "1d"
  morningDigest: boolean;
  morningDigestTime: string;     // "HH:MM"
  eveningShutdown: boolean;
  eveningShutdownTime: string;   // "HH:MM"
  weeklyReviewReminder: boolean;
  weeklyReviewTime: string;      // e.g. "Friday 16:00"
  soundEffects: boolean;
};

type ProductivitySettings = {
  defaultQuadrant: Quadrant;
  showTwoMinPrompt: boolean;
  weekStart: "monday" | "sunday";
  showMissionCompass: boolean;
  language: "en" | "tr";
  theme: "light" | "dark";
  defaultTaskView: "list" | "matrix";
};
```

---

## 4. Relational Database Schema (PostgreSQL Blueprint)

Below is a normalized PostgreSQL schema designed to support every feature in Dido Trio while keeping queries fast and data integrity strict.

```sql
-- Extensions
CREATE EXTENSION IF NOT EXISTS "pgcrypto";

-- Enums
CREATE TYPE covey_quadrant AS ENUM ('q1', 'q2', 'q3', 'q4');
CREATE TYPE task_status    AS ENUM ('not-started', 'in-progress', 'completed', 'deferred');
CREATE TYPE task_kind      AS ENUM ('work', 'meeting', 'personal', 'review');
CREATE TYPE gtd_stage      AS ENUM ('inbox', 'next_action', 'waiting_for', 'someday');
CREATE TYPE area_color     AS ENUM ('brand', 'gold', 'green', 'blue');
CREATE TYPE cal_provider   AS ENUM ('Google', 'Apple', 'Outlook');

-- 1. Users
CREATE TABLE users (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  email               TEXT NOT NULL UNIQUE,
  password_hash       TEXT NOT NULL,
  full_name           TEXT NOT NULL,
  timezone            TEXT NOT NULL DEFAULT 'UTC',
  work_start          TIME NOT NULL DEFAULT '09:00',
  work_end            TIME NOT NULL DEFAULT '17:30',
  daily_q2_goal_hours NUMERIC(4,1) NOT NULL DEFAULT 4.0,
  mission_values      TEXT[] NOT NULL DEFAULT '{}',
  mission_roles       TEXT[] NOT NULL DEFAULT '{}',
  created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 2. User Preferences & Notification Settings (1:1 with users)
CREATE TABLE user_settings (
  user_id                UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
  default_quadrant       covey_quadrant NOT NULL DEFAULT 'q2',
  show_two_min_prompt    BOOLEAN NOT NULL DEFAULT TRUE,
  week_start             TEXT NOT NULL DEFAULT 'monday' CHECK (week_start IN ('monday', 'sunday')),
  show_mission_compass   BOOLEAN NOT NULL DEFAULT TRUE,
  language               TEXT NOT NULL DEFAULT 'en' CHECK (language IN ('en', 'tr')),
  theme                  TEXT NOT NULL DEFAULT 'light' CHECK (theme IN ('light', 'dark')),
  default_task_view      TEXT NOT NULL DEFAULT 'list' CHECK (default_task_view IN ('list', 'matrix')),
  default_reminder       TEXT NOT NULL DEFAULT '15m',
  morning_digest         BOOLEAN NOT NULL DEFAULT TRUE,
  morning_digest_time    TIME NOT NULL DEFAULT '08:00',
  evening_shutdown       BOOLEAN NOT NULL DEFAULT TRUE,
  evening_shutdown_time  TIME NOT NULL DEFAULT '18:00',
  weekly_review_reminder BOOLEAN NOT NULL DEFAULT TRUE,
  weekly_review_time     TEXT NOT NULL DEFAULT 'Friday 16:00',
  sound_effects          BOOLEAN NOT NULL DEFAULT FALSE,
  updated_at             TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 3. Mission Statement Versions
CREATE TABLE mission_versions (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  version_number INT NOT NULL,
  statement_text TEXT NOT NULL CHECK (char_length(statement_text) >= 20),
  change_note    TEXT NOT NULL DEFAULT '',
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, version_number)
);

-- 4. Focus Areas (Missions) & Sub-missions
CREATE TABLE focus_areas (
  id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id     UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name        TEXT NOT NULL,
  description TEXT NOT NULL DEFAULT '',
  color       area_color NOT NULL DEFAULT 'brand',
  status      task_status NOT NULL DEFAULT 'in-progress',
  sort_order  INT NOT NULL DEFAULT 0,
  created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, name)
);

CREATE TABLE sub_missions (
  id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  focus_area_id UUID NOT NULL REFERENCES focus_areas(id) ON DELETE CASCADE,
  name          TEXT NOT NULL,
  description   TEXT NOT NULL DEFAULT '',
  status        task_status NOT NULL DEFAULT 'not-started',
  sort_order    INT NOT NULL DEFAULT 0,
  created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (focus_area_id, name)
);

-- 5. GTD Contexts
CREATE TABLE contexts (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id    UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  name       TEXT NOT NULL CHECK (name LIKE '@%'),
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, name)
);

-- 6. Tasks (Core Entity)
CREATE TABLE tasks (
  id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id        UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  parent_id      UUID REFERENCES tasks(id) ON DELETE SET NULL,
  focus_area_id  UUID REFERENCES focus_areas(id) ON DELETE SET NULL,
  sub_mission_id UUID REFERENCES sub_missions(id) ON DELETE SET NULL,
  title          TEXT NOT NULL,
  description    TEXT NOT NULL DEFAULT '',
  gtd_stage      gtd_stage NOT NULL DEFAULT 'inbox',
  quadrant       covey_quadrant NOT NULL DEFAULT 'q2',
  status         task_status NOT NULL DEFAULT 'not-started',
  kind           task_kind NOT NULL DEFAULT 'personal',
  due_date       DATE,
  due_time       TIME,
  location       TEXT NOT NULL DEFAULT '',
  effort_minutes INT NOT NULL DEFAULT 30 CHECK (effort_minutes > 0),
  time_spent_min INT NOT NULL DEFAULT 0 CHECK (time_spent_min >= 0),
  reminder       TEXT NOT NULL DEFAULT 'none',
  tags           TEXT[] NOT NULL DEFAULT '{}',
  archived       BOOLEAN NOT NULL DEFAULT FALSE,
  completed_at   TIMESTAMPTZ,
  deleted_at     TIMESTAMPTZ, -- Enables Undo / soft delete
  created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at     TIMESTAMPTZ NOT NULL DEFAULT now()
);

-- 7. Task <-> Contexts (Many-to-Many)
CREATE TABLE task_contexts (
  task_id    UUID NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
  context_id UUID NOT NULL REFERENCES contexts(id) ON DELETE CASCADE,
  PRIMARY KEY (task_id, context_id)
);

-- 8. Task Checklist Items
CREATE TABLE checklist_items (
  id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  task_id    UUID NOT NULL REFERENCES tasks(id) ON DELETE CASCADE,
  text       TEXT NOT NULL,
  done       BOOLEAN NOT NULL DEFAULT FALSE,
  sort_order INT NOT NULL DEFAULT 0
);

-- 9. Connected Calendar Accounts & Synced Events
CREATE TABLE calendar_accounts (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  provider            cal_provider NOT NULL,
  email               TEXT NOT NULL,
  connected           BOOLEAN NOT NULL DEFAULT FALSE,
  two_way_sync        BOOLEAN NOT NULL DEFAULT TRUE,
  sync_frequency      TEXT NOT NULL DEFAULT 'Every 15 minutes',
  oauth_access_token  TEXT, -- Encrypt at rest!
  oauth_refresh_token TEXT, -- Encrypt at rest!
  token_expires_at    TIMESTAMPTZ,
  last_synced_at      TIMESTAMPTZ,
  UNIQUE (user_id, provider, email)
);

CREATE TABLE calendar_sub_calendars (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  calendar_account_id UUID NOT NULL REFERENCES calendar_accounts(id) ON DELETE CASCADE,
  external_id         TEXT NOT NULL,
  name                TEXT NOT NULL,
  enabled             BOOLEAN NOT NULL DEFAULT TRUE
);

CREATE TABLE calendar_events (
  id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id             UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  calendar_account_id UUID REFERENCES calendar_accounts(id) ON DELETE CASCADE,
  external_event_id   TEXT,
  title               TEXT NOT NULL,
  start_at            TIMESTAMPTZ NOT NULL,
  end_at              TIMESTAMPTZ NOT NULL,
  event_type          task_kind NOT NULL DEFAULT 'meeting',
  location            TEXT NOT NULL DEFAULT '',
  linked_task_id      UUID REFERENCES tasks(id) ON DELETE SET NULL
);

-- 10. Weekly Review Sessions
CREATE TABLE weekly_reviews (
  id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  user_id         UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  week_start_date DATE NOT NULL,
  current_step    INT NOT NULL DEFAULT 1 CHECK (current_step BETWEEN 1 AND 4),
  checklist_state BOOLEAN[] NOT NULL DEFAULT ARRAY[false, false, false, false],
  reflection_note TEXT NOT NULL DEFAULT '',
  completed_at    TIMESTAMPTZ,
  created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
  UNIQUE (user_id, week_start_date)
);

-- Recommended Indexes
CREATE INDEX idx_tasks_user_active   ON tasks(user_id, archived, deleted_at);
CREATE INDEX idx_tasks_user_due      ON tasks(user_id, due_date, due_time);
CREATE INDEX idx_tasks_user_quadrant ON tasks(user_id, quadrant, status);
CREATE INDEX idx_tasks_user_stage    ON tasks(user_id, gtd_stage, status);
CREATE INDEX idx_tasks_parent        ON tasks(parent_id);
CREATE INDEX idx_cal_events_range    ON calendar_events(user_id, start_at, end_at);
```

> **Design Note on `gtd_stage`:**  
> Currently, the frontend infers Inbox membership via `description === "Just captured · needs clarification" || (!context && !dueDate)`. Storing an explicit `gtd_stage` column (`inbox | next_action | waiting_for | someday`) in the database is strongly recommended—it makes GTD transitions deterministic and eliminates fragile string matching.

---

## 5. REST API Contract Specification

- **Base URL:** `/api/v1`
- **Auth:** `Authorization: Bearer <jwt>` (or `HttpOnly` session cookie)
- **Content-Type:** `application/json`
- **Standard Error Shape:**
  ```json
  {
    "error": {
      "code": "VALIDATION_ERROR",
      "message": "Task title is required.",
      "details": { "field": "title" }
    }
  }
  ```

### 5.1 Authentication & User Profile

| Method | Endpoint | Description |
|---|---|---|
| `POST` | `/auth/signup` | Register user (name ≥ 2 chars, valid email, password ≥ 8 chars with number + symbol); seeds default contexts & settings |
| `POST` | `/auth/signin` | Authenticate and return access/refresh tokens + user profile |
| `POST` | `/auth/signout` | Revoke refresh token / clear session |
| `POST` | `/auth/oauth/:provider` | OAuth sign-in (`google`, `apple`) |
| `GET` | `/me` | Fetch current `UserProfile` + `UserSettings` |
| `PATCH` | `/me` | Update profile fields (`name`, `email`, `timezone`, `workStart`, `workEnd`, `dailyQ2GoalHours`) |

### 5.2 Tasks, Checklists & GTD Workflows

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/tasks` | List tasks. Query params: `stage`, `quadrant`, `status`, `mission`, `context`, `due` (`today\|week\|overdue\|no-date`), `search`, `archived`, `sortBy` |
| `POST` | `/tasks` | Create task (supports Quick Capture with just `{ title }` → defaults to `gtd_stage: "inbox"`) |
| `PATCH` | `/tasks/:id` | Update task fields, checklist items, tags, contexts, or `timeSpent` |
| `POST` | `/tasks/:id/clarify` | Convert Inbox item → `next_action` (with optional updated fields from TaskDrawer) |
| `POST` | `/tasks/:id/defer` | Move task to `someday` (`status: "deferred"`, `quadrant: "q4"`) |
| `PATCH` | `/tasks/:id/move` | Drag-and-drop Covey quadrant change: `{ "quadrant": "q1" \| "q2" \| "q3" \| "q4" }` |
| `POST` | `/tasks/:id/toggle` | Toggle `completed` ↔ `not-started` (sets/clears `completed_at`) |
| `POST` | `/tasks/:id/archive` | Archive task; body `{ "cascadeSubtasks": boolean }` |
| `DELETE` | `/tasks/:id` | Soft-delete task (for Undo); query `?cascadeSubtasks=true\|false` |
| `POST` | `/tasks/:id/restore` | Restore soft-deleted or archived task (powers frontend **Undo** toast!) |

**Example `POST /api/v1/tasks` Request:**
```json
{
  "title": "Refine Q3 product narrative",
  "description": "Tighten the story for the leadership offsite.",
  "dueDate": "2026-11-23",
  "dueTime": "09:00",
  "location": "Studio desk",
  "quadrant": "q2",
  "effort": 60,
  "status": "in-progress",
  "focusAreaId": "uuid-of-creative-leadership",
  "subMissionId": "uuid-of-product-strategy",
  "contexts": ["@focus", "@work"],
  "tags": ["deep-work", "strategy"],
  "reminder": "15m",
  "kind": "work",
  "checklist": [
    { "text": "Review customer evidence", "done": true },
    { "text": "Outline the core argument", "done": false }
  ]
}
```

### 5.3 GTD Contexts

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/contexts` | List all user `@contexts` |
| `POST` | `/contexts` | Create new context (normalize to lowercase with leading `@`) |
| `PATCH` | `/contexts/:id` | Rename context (automatically reflected on all linked tasks via FK!) |
| `DELETE` | `/contexts/:id` | Delete context (removes associations from `task_contexts`) |

### 5.4 Missions, Sub-missions & Versioning

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/mission` | Returns `values`, `roles`, `versions` (newest first), and `areas` (with nested `subs` and task completion counts) |
| `PATCH` | `/mission/identity` | Update `values[]` and/or `roles[]` |
| `POST` | `/mission/versions` | Create new mission statement version (`text` ≥ 20 chars, optional `note`) |
| `POST` | `/mission/areas` | Create Focus Area (`name`, `description`, `color`) |
| `PATCH` | `/mission/areas/:id` | Update/rename Focus Area or change its `status` |
| `DELETE` | `/mission/areas/:id` | Delete Focus Area (cascades `sub_missions`, sets `tasks.focus_area_id = NULL`) |
| `POST` | `/mission/areas/:id/subs` | Add Sub-mission |
| `PATCH` | `/mission/subs/:id` | Update/rename Sub-mission or change its `status` |
| `DELETE` | `/mission/subs/:id` | Delete Sub-mission |

### 5.5 Calendar & External Sync

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/calendars` | List connected `CalendarAccount`s and their sub-calendars |
| `POST` | `/calendars/:provider/connect` | Initiate/complete OAuth connection for `Google`, `Apple`, or `Outlook` |
| `PATCH` | `/calendars/:id` | Toggle `connected`, `twoWaySync`, `syncFrequency`, or sub-calendar `enabled` flags |
| `POST` | `/calendars/:id/sync` | Trigger immediate bidirectional sync and return updated `lastSyncedAt` + events |
| `GET` | `/calendar/events` | Fetch merged events for date range (`?start=YYYY-MM-DD&end=YYYY-MM-DD`) |

### 5.6 Weekly Review, Insights, Settings & Exports

| Method | Endpoint | Description |
|---|---|---|
| `GET` | `/reviews/current` | Fetch or initialize the current week's `weekly_reviews` session + live `inboxCount` & `waitingCount` |
| `PATCH` | `/reviews/current` | Save `currentStep`, `checklistState`, `reflectionNote`, or mark `completedAt` |
| `GET` | `/insights` | Query `?range=day\|week\|month` → returns KPIs (`missionAlignmentPct`, `tasksCompleted`, `q2InvestmentMinutes`, `focusStreakDays`), `quadrantSeries[]`, `missionProgress[]`, and `recentWins[]` |
| `GET` / `PATCH` | `/settings` | Read or update `NotificationSettings` & `ProductivitySettings` |
| `GET` | `/export/json` | Download full workspace backup JSON (profile, settings, mission, contexts, tasks) |
| `GET` | `/export/csv` | Download spreadsheet-ready CSV of all tasks |

---

## 6. Core Business Logic & Behavioral Rules

Backend engineers should be aware of these specific product behaviors already implemented in the frontend:

1. **Covey Quadrant Auto-Suggestion (`suggestQuadrant` in `src/TaskDrawer.tsx`):**
   - **Urgent:** `dueDate` is within `<= 2` days from today (including overdue).
   - **Important:** Task is linked to a `subMission` **OR** `effort >= 45` minutes.
   - Mapping: Urgent+Important → `q1`, Not Urgent+Important → `q2`, Urgent+Not Important → `q3`, Not Urgent+Not Important → `q4`.
2. **Subtask Cascade vs. Orphan Rule:**
   - When deleting or archiving a parent task that has child tasks (`parent_id = task.id`), the user can choose whether to **cascade** (`cascadeSubtasks: true` deletes/archives children too) or **keep children as top-level tasks** (`cascadeSubtasks: false` sets `parent_id = NULL`).
3. **Undo Support:**
   - Deleting, archiving, deferring (`Someday`), or discarding (`Trash`) displays a 4-second **Undo** toast. Implementing `deleted_at` soft deletes + `POST /tasks/:id/restore` makes Undo safe and reliable across reloads.
4. **Live Focus Timer:**
   - Users can run a stopwatch inside `TaskDrawer` or click `+15m`. On save, elapsed minutes are added to `time_spent_min`.
5. **Reminders & Notifications:**
   - `activeReminders` surfaces incomplete tasks where `reminder !== "none"` or `due_date === today`. A background worker (cron/queue) should dispatch email/push notifications for task reminders, morning digests, evening shutdowns, and weekly review prompts based on `user_settings`.
6. **Global Search (`⌘K`):**
   - Searches across `tasks` (`title`, `description`, `context`, `mission`, `tags`) and `focus_areas` / `sub_missions`. PostgreSQL `pg_trgm` or full-text `tsvector` indexes are recommended for fast search as data grows.

---

## 7. Frontend-to-Backend Integration Guide

When the backend API is ready, here is how to wire the existing React frontend with minimal refactoring:

1. **Add Environment Config:** Create `.env` with `VITE_API_BASE_URL=http://localhost:4000/api/v1` (and enable CORS on the backend for `http://localhost:8443`).
2. **Create `src/api/client.ts`:** Wrap `fetch` with base URL, `Authorization` header injection, JSON parsing, and typed error handling.
3. **Hydrate State in `src/App.tsx`:**
   - Replace `initialTasks`, `initialMission`, `initialProfile`, `initialCalendarAccounts`, `initialNotifications`, `initialProductivity`, and `initialContextsList` with an initial `useEffect` (or TanStack Query hooks) fetching `/me`, `/tasks`, `/mission`, `/contexts`, and `/calendars`.
   - Update mutation handlers in `src/App.tsx`:
     - `addTask` → `POST /tasks`
     - `saveTask` → `POST /tasks` or `PATCH /tasks/:id`
     - `deleteTask` / `handleDiscardInboxTask` → `DELETE /tasks/:id` (Undo → `POST /tasks/:id/restore`)
     - `archiveTask` → `POST /tasks/:id/archive`
     - `handleDeferInboxTask` → `POST /tasks/:id/defer`
     - `toggleTask` → `POST /tasks/:id/toggle`
     - `moveTask` → `PATCH /tasks/:id/move`
     - `handleAddContext` / `handleRenameContext` / `handleDeleteContext` → `/contexts` endpoints
   - Keep **optimistic UI updates** with rollback on API error so the app retains its instant feel.

---

## 8. Recommended Implementation Roadmap

| Phase | Scope | Key Deliverables |
|---|---|---|
| **Phase 1 — Foundation** | Database setup, migrations, Auth | PostgreSQL schema + migrations, `/auth/*`, `/me`, `/settings`, JWT middleware, seed script |
| **Phase 2 — Core Tasks & GTD** | Tasks, Checklists, Contexts, Covey Matrix | `/tasks/*` CRUD + clarify/defer/move/toggle/archive/restore, `/contexts/*`, filtering & search |
| **Phase 3 — Missions & Review** | Mission Versioning, Focus Areas, Weekly Review | `/mission/*` hierarchy & versioning, `/reviews/current` persistence |
| **Phase 4 — Analytics, Sync & Exports** | Insights, Calendar OAuth, Notifications, Exports | `/insights` SQL aggregations, Google/Apple/Outlook calendar sync, reminder scheduler, `/export/json` & `/export/csv` |
