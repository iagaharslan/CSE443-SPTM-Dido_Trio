-- =====================================================================
-- SPTM - initial schema (RAD Figure 4, domain model)
--
-- Conventions
--  * Primary keys are UUIDs. Clients may generate them while offline, so a
--    retried upload of the same row is an upsert, never a duplicate (NFR-7).
--  * Every user-owned table has user_id; every query is scoped by it (NFR-27).
--  * Syncable tables carry deleted_at (tombstone, FR-51), version (optimistic
--    locking) and sync_seq (monotonic change cursor, set by trigger).
-- =====================================================================

CREATE SEQUENCE sync_seq;

CREATE OR REPLACE FUNCTION touch_sync_columns() RETURNS trigger AS $$
BEGIN
    NEW.sync_seq   := nextval('sync_seq');
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- ---------------------------------------------------------------------
-- Account and Profile (FR-1 .. FR-4)
-- ---------------------------------------------------------------------
CREATE TABLE users (
    id            UUID PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    email         VARCHAR(254) NOT NULL,
    password_hash VARCHAR(100) NOT NULL,           -- bcrypt (NFR-26)
    time_zone     VARCHAR(64)  NOT NULL DEFAULT 'Europe/Istanbul',
    role          VARCHAR(16)  NOT NULL DEFAULT 'USER' CHECK (role IN ('USER', 'ADMIN')),
    consent_at    TIMESTAMPTZ,                     -- explicit consent (NFR-25)
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       BIGINT       NOT NULL DEFAULT 0
);
CREATE UNIQUE INDEX ux_users_email ON users (lower(email));

CREATE TABLE preferences (
    user_id                 UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    language                VARCHAR(5)  NOT NULL DEFAULT 'en' CHECK (language IN ('en', 'tr')),
    theme                   VARCHAR(10) NOT NULL DEFAULT 'SYSTEM' CHECK (theme IN ('LIGHT', 'DARK', 'SYSTEM')),
    default_view            VARCHAR(10) NOT NULL DEFAULT 'LIST' CHECK (default_view IN ('LIST', 'MATRIX')),
    weekly_review_day       VARCHAR(9)  NOT NULL DEFAULT 'SUNDAY'
        CHECK (weekly_review_day IN ('MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY')),
    weekly_review_time      TIME        NOT NULL DEFAULT '20:00',
    notifications_enabled   BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    version                 BIGINT      NOT NULL DEFAULT 0
);

-- ---------------------------------------------------------------------
-- Mission Statement (FR-5 .. FR-11)
-- ---------------------------------------------------------------------
CREATE TABLE mission_statements (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL UNIQUE REFERENCES users (id) ON DELETE CASCADE, -- exactly one per User
    text        TEXT        NOT NULL CHECK (length(btrim(text)) > 0),               -- UC-2 alt. flow 3a
    values_answer TEXT,                                                              -- guided questions (FR-5)
    roles_answer  TEXT,
    vision_answer TEXT,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ,
    version     BIGINT      NOT NULL DEFAULT 0,
    sync_seq    BIGINT      NOT NULL DEFAULT nextval('sync_seq')
);

-- MissionVersions are immutable (FR-7): no updated_at, no version column.
CREATE TABLE mission_versions (
    id          UUID PRIMARY KEY,
    mission_id  UUID        NOT NULL REFERENCES mission_statements (id) ON DELETE CASCADE,
    version_no  INTEGER     NOT NULL CHECK (version_no > 0),
    text        TEXT        NOT NULL,
    saved_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (mission_id, version_no)
);

CREATE TABLE sub_missions (
    id          UUID PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    mission_id  UUID         NOT NULL REFERENCES mission_statements (id) ON DELETE CASCADE,
    parent_id   UUID         REFERENCES sub_missions (id),         -- nesting (FR-9)
    title       VARCHAR(200) NOT NULL CHECK (length(btrim(title)) > 0),
    description TEXT,
    status      VARCHAR(12)  NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'DEFERRED')),
    position    INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ,
    version     BIGINT       NOT NULL DEFAULT 0,
    sync_seq    BIGINT       NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE INDEX ix_sub_missions_user ON sub_missions (user_id);
CREATE INDEX ix_sub_missions_parent ON sub_missions (parent_id);

-- ---------------------------------------------------------------------
-- Contexts (FR-28)
-- ---------------------------------------------------------------------
CREATE TABLE contexts (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    name        VARCHAR(50) NOT NULL CHECK (name ~ '^@?[^\s].*$'),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ,
    version     BIGINT      NOT NULL DEFAULT 0,
    sync_seq    BIGINT      NOT NULL DEFAULT nextval('sync_seq')
);
CREATE UNIQUE INDEX ux_contexts_user_name ON contexts (user_id, lower(name)) WHERE deleted_at IS NULL;

-- ---------------------------------------------------------------------
-- Calendar (FR-36 .. FR-41) - created before tasks (follow-up FK)
-- ---------------------------------------------------------------------
CREATE TABLE calendar_accounts (
    id                      UUID PRIMARY KEY,
    user_id                 UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    provider                VARCHAR(10)  NOT NULL CHECK (provider IN ('GOOGLE', 'OUTLOOK', 'APPLE')),
    account_email           VARCHAR(254),
    access_token_enc        TEXT,                    -- AES-256-GCM encrypted (NFR-26)
    refresh_token_enc       TEXT,
    token_expires_at        TIMESTAMPTZ,
    sync_cursor             TEXT,                    -- provider sync token / delta link
    last_sync_at            TIMESTAMPTZ,
    sync_enabled            BOOLEAN      NOT NULL DEFAULT TRUE,
    deadline_export_enabled BOOLEAN      NOT NULL DEFAULT FALSE,   -- FR-38
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version                 BIGINT       NOT NULL DEFAULT 0,
    UNIQUE (user_id, provider, account_email)
);

CREATE TABLE appointments (
    id                   UUID PRIMARY KEY,
    user_id              UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    calendar_account_id  UUID         REFERENCES calendar_accounts (id) ON DELETE SET NULL,
    external_id          VARCHAR(255),
    external_etag        VARCHAR(255),
    title                VARCHAR(300) NOT NULL,
    description          TEXT,
    location             VARCHAR(300),
    start_at             TIMESTAMPTZ  NOT NULL,
    end_at               TIMESTAMPTZ  NOT NULL,
    all_day              BOOLEAN      NOT NULL DEFAULT FALSE,
    locally_modified     BOOLEAN      NOT NULL DEFAULT FALSE,     -- pending push to provider
    conflict_remote      JSONB,                                    -- FR-39: remote version kept until User chooses
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at           TIMESTAMPTZ,
    version              BIGINT       NOT NULL DEFAULT 0,
    sync_seq             BIGINT       NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (end_at >= start_at)
);
-- No duplicate Appointments after an interrupted sync (NFR-7)
CREATE UNIQUE INDEX ux_appointments_external ON appointments (calendar_account_id, external_id)
    WHERE external_id IS NOT NULL;
CREATE INDEX ix_appointments_user_start ON appointments (user_id, start_at);

-- ---------------------------------------------------------------------
-- Tasks (FR-12 .. FR-27, FR-32, FR-42)
-- ---------------------------------------------------------------------
CREATE TABLE tasks (
    id                   UUID PRIMARY KEY,
    user_id              UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    mission_id           UUID         NOT NULL REFERENCES mission_statements (id),   -- FR-13: always linked
    sub_mission_id       UUID         REFERENCES sub_missions (id),                  -- at most one
    parent_id            UUID         REFERENCES tasks (id),                         -- hierarchy (FR-15)
    follow_up_of_id      UUID         REFERENCES appointments (id) ON DELETE SET NULL, -- FR-40
    title                VARCHAR(300) NOT NULL CHECK (length(btrim(title)) > 0),
    description          TEXT,
    due_at               TIMESTAMPTZ,
    location             VARCHAR(300),
    estimated_effort_min INTEGER      CHECK (estimated_effort_min IS NULL OR estimated_effort_min >= 0),
    important            BOOLEAN      NOT NULL DEFAULT TRUE,
    urgent               BOOLEAN      NOT NULL DEFAULT FALSE,
    -- FR-24: exactly one Quadrant, always consistent with importance/urgency
    quadrant             VARCHAR(30)  GENERATED ALWAYS AS (
        CASE
            WHEN important AND urgent           THEN 'Q1_URGENT_IMPORTANT'
            WHEN important AND NOT urgent       THEN 'Q2_NOT_URGENT_IMPORTANT'
            WHEN NOT important AND urgent       THEN 'Q3_URGENT_NOT_IMPORTANT'
            ELSE                                     'Q4_NOT_URGENT_NOT_IMPORTANT'
        END) STORED,
    quadrant_overridden  BOOLEAN      NOT NULL DEFAULT FALSE,   -- FR-26
    status               VARCHAR(12)  NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (status IN ('NOT_STARTED', 'IN_PROGRESS', 'COMPLETED', 'DEFERRED')),
    next_action          BOOLEAN      NOT NULL DEFAULT FALSE,   -- FR-32
    archived             BOOLEAN      NOT NULL DEFAULT FALSE,   -- FR-18
    archived_at          TIMESTAMPTZ,
    completed_at         TIMESTAMPTZ,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted_at           TIMESTAMPTZ,
    version              BIGINT       NOT NULL DEFAULT 0,
    sync_seq             BIGINT       NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (parent_id IS NULL OR parent_id <> id),
    CHECK ((status = 'COMPLETED') = (completed_at IS NOT NULL))
);
CREATE INDEX ix_tasks_user_active ON tasks (user_id) WHERE archived = FALSE AND deleted_at IS NULL;
CREATE INDEX ix_tasks_user_due ON tasks (user_id, due_at);
CREATE INDEX ix_tasks_parent ON tasks (parent_id);
CREATE INDEX ix_tasks_sub_mission ON tasks (sub_mission_id);

CREATE TABLE task_contexts (
    task_id     UUID NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    context_id  UUID NOT NULL REFERENCES contexts (id) ON DELETE CASCADE,
    PRIMARY KEY (task_id, context_id)
);
CREATE INDEX ix_task_contexts_context ON task_contexts (context_id);

CREATE TABLE checklist_items (
    id          UUID PRIMARY KEY,
    task_id     UUID         NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    text        VARCHAR(500) NOT NULL CHECK (length(btrim(text)) > 0),
    done        BOOLEAN      NOT NULL DEFAULT FALSE,
    position    INTEGER      NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_checklist_items_task ON checklist_items (task_id);

-- FR-38: one exported event per Task per connected calendar
CREATE TABLE task_calendar_events (
    task_id              UUID         NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    calendar_account_id  UUID         NOT NULL REFERENCES calendar_accounts (id) ON DELETE CASCADE,
    external_id          VARCHAR(255) NOT NULL,
    exported_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (task_id, calendar_account_id)
);

-- ---------------------------------------------------------------------
-- Reminders (FR-47 .. FR-49, FR-33)
-- ---------------------------------------------------------------------
CREATE TABLE reminders (
    id              UUID PRIMARY KEY,
    user_id         UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    task_id         UUID        REFERENCES tasks (id) ON DELETE CASCADE,
    kind            VARCHAR(16) NOT NULL CHECK (kind IN ('ABSOLUTE', 'RELATIVE', 'WEEKLY_REVIEW')),
    offset_minutes  INTEGER,                  -- RELATIVE: minutes before due date
    remind_at       TIMESTAMPTZ NOT NULL,     -- resolved firing time
    delivered       BOOLEAN     NOT NULL DEFAULT FALSE,
    delivered_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at      TIMESTAMPTZ,
    version         BIGINT      NOT NULL DEFAULT 0,
    sync_seq        BIGINT      NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (kind = 'WEEKLY_REVIEW' OR task_id IS NOT NULL),
    CHECK (kind <> 'RELATIVE' OR offset_minutes IS NOT NULL)
);
-- The scheduler polls exactly this index (UC-17)
CREATE INDEX ix_reminders_due ON reminders (remind_at) WHERE delivered = FALSE AND deleted_at IS NULL;

-- ---------------------------------------------------------------------
-- Progress and Achievements (FR-42 .. FR-46)
-- ---------------------------------------------------------------------
CREATE TABLE time_entries (
    id                UUID PRIMARY KEY,
    user_id           UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    task_id           UUID        NOT NULL REFERENCES tasks (id) ON DELETE CASCADE,
    started_at        TIMESTAMPTZ NOT NULL,
    ended_at          TIMESTAMPTZ,
    duration_seconds  BIGINT      CHECK (duration_seconds IS NULL OR duration_seconds >= 0),
    manual            BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at        TIMESTAMPTZ,
    version           BIGINT      NOT NULL DEFAULT 0,
    sync_seq          BIGINT      NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (ended_at IS NULL OR ended_at >= started_at)
);
-- At most one running timer per User (FR-44)
CREATE UNIQUE INDEX ux_time_entries_running ON time_entries (user_id) WHERE ended_at IS NULL AND deleted_at IS NULL;
CREATE INDEX ix_time_entries_user_started ON time_entries (user_id, started_at);

CREATE TABLE achievements (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    task_id         UUID         REFERENCES tasks (id) ON DELETE SET NULL,
    sub_mission_id  UUID         REFERENCES sub_missions (id) ON DELETE SET NULL,
    title           VARCHAR(300) NOT NULL,      -- copied so the log survives deletion
    achieved_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    note            TEXT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sync_seq        BIGINT       NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (task_id IS NULL OR sub_mission_id IS NULL)    -- one Task OR one SubMission (FR-45)
);
CREATE INDEX ix_achievements_user_date ON achievements (user_id, achieved_at);

-- ---------------------------------------------------------------------
-- GTD: Inbox and Weekly Review (FR-29 .. FR-35)
-- ---------------------------------------------------------------------
CREATE TABLE inbox_items (
    id                 UUID PRIMARY KEY,
    user_id            UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    content            TEXT        NOT NULL CHECK (length(btrim(content)) > 0),
    source             VARCHAR(8)  NOT NULL DEFAULT 'TEXT' CHECK (source IN ('TEXT', 'VOICE')),
    captured_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    processed          BOOLEAN     NOT NULL DEFAULT FALSE,
    processed_at       TIMESTAMPTZ,
    outcome            VARCHAR(8)  CHECK (outcome IN ('TASK', 'SOMEDAY', 'TRASH')),
    resulting_task_id  UUID        REFERENCES tasks (id) ON DELETE SET NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted_at         TIMESTAMPTZ,
    version            BIGINT      NOT NULL DEFAULT 0,
    sync_seq           BIGINT      NOT NULL DEFAULT nextval('sync_seq'),
    CHECK (processed = (outcome IS NOT NULL))
);
-- Dashboard counter (FR-30) and oldest-first listing (UC-11)
CREATE INDEX ix_inbox_unprocessed ON inbox_items (user_id, captured_at) WHERE processed = FALSE AND deleted_at IS NULL;

CREATE TABLE weekly_reviews (
    id               UUID PRIMARY KEY,
    user_id          UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    started_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    completed_at     TIMESTAMPTZ,
    current_step     VARCHAR(16) NOT NULL DEFAULT 'MISSION'
        CHECK (current_step IN ('MISSION', 'INBOX', 'TASKS', 'REPORT', 'REFLECT', 'DONE')),
    notes            TEXT,
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ NOT NULL DEFAULT now(),
    version          BIGINT      NOT NULL DEFAULT 0,
    sync_seq         BIGINT      NOT NULL DEFAULT nextval('sync_seq')
);
-- Only one unfinished review per User, so it can be resumed (UC-12 quality req.)
CREATE UNIQUE INDEX ux_weekly_reviews_open ON weekly_reviews (user_id) WHERE completed_at IS NULL;

-- ---------------------------------------------------------------------
-- Change-cursor triggers on every syncable table (FR-51, NFR-10)
-- ---------------------------------------------------------------------
DO $$
DECLARE t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['mission_statements', 'sub_missions', 'contexts', 'appointments', 'tasks',
                             'reminders', 'time_entries', 'inbox_items', 'weekly_reviews']
    LOOP
        EXECUTE format('CREATE TRIGGER trg_%1$s_sync BEFORE UPDATE ON %1$s
                        FOR EACH ROW EXECUTE FUNCTION touch_sync_columns()', t);
    END LOOP;
END $$;
