-- =====================================================================
-- Days 5-7: progress tracking, notifications, calendar and device sync
-- =====================================================================

-- ---------------------------------------------------------------------
-- Change cursor: commit-ordered per User (FR-51)
--
-- A transaction that took a sync_seq value but committed after a later one could be
-- skipped by a device whose cursor had already moved on. All writes of one User now take
-- the same transaction-level advisory lock first, so they are numbered in commit order.
-- Writes of different Users do not wait for each other.
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION lock_user_changes(owner UUID) RETURNS void AS $$
BEGIN
    PERFORM pg_advisory_xact_lock(hashtextextended(owner::text, 0));
END;
$$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION touch_sync_columns() RETURNS trigger AS $$
BEGIN
    PERFORM lock_user_changes(NEW.user_id);
    NEW.sync_seq   := nextval('sync_seq');
    NEW.updated_at := now();
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- achievements has no updated_at column
CREATE OR REPLACE FUNCTION touch_sync_seq() RETURNS trigger AS $$
BEGIN
    PERFORM lock_user_changes(NEW.user_id);
    NEW.sync_seq := nextval('sync_seq');
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DO $$
DECLARE t TEXT;
BEGIN
    FOREACH t IN ARRAY ARRAY['mission_statements', 'sub_missions', 'contexts', 'appointments', 'tasks',
                             'reminders', 'time_entries', 'inbox_items', 'weekly_reviews']
    LOOP
        EXECUTE format('DROP TRIGGER trg_%1$s_sync ON %1$s', t);
        EXECUTE format('CREATE TRIGGER trg_%1$s_sync BEFORE INSERT OR UPDATE ON %1$s
                        FOR EACH ROW EXECUTE FUNCTION touch_sync_columns()', t);
        EXECUTE format('CREATE INDEX ix_%1$s_sync ON %1$s (user_id, sync_seq)', t);
    END LOOP;
END $$;

CREATE TRIGGER trg_achievements_sync BEFORE INSERT OR UPDATE ON achievements
    FOR EACH ROW EXECUTE FUNCTION touch_sync_seq();
CREATE INDEX ix_achievements_sync ON achievements (user_id, sync_seq);

-- FR-45: completing the same Task again moves its entry instead of adding a second one
CREATE UNIQUE INDEX ux_achievements_task ON achievements (task_id) WHERE task_id IS NOT NULL;
CREATE UNIQUE INDEX ux_achievements_sub_mission ON achievements (sub_mission_id) WHERE sub_mission_id IS NOT NULL;

-- FR-46: reports filter completed Tasks by completion time
CREATE INDEX ix_tasks_user_completed ON tasks (user_id, completed_at) WHERE completed_at IS NOT NULL;

-- ---------------------------------------------------------------------
-- Notifications (FR-33, FR-48, FR-49)
-- ---------------------------------------------------------------------
CREATE TABLE notifications (
    id          UUID PRIMARY KEY,
    user_id     UUID        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    kind        VARCHAR(16) NOT NULL CHECK (kind IN ('TASK_REMINDER', 'WEEKLY_REVIEW')),
    task_id     UUID        REFERENCES tasks (id) ON DELETE CASCADE,
    reminder_id UUID        UNIQUE REFERENCES reminders (id) ON DELETE SET NULL,
    title       TEXT        NOT NULL,                  -- encrypted (NFR-26)
    due_at      TIMESTAMPTZ,
    in_app_only BOOLEAN     NOT NULL DEFAULT FALSE,    -- FR-49: do not raise a system notification
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now(),
    read_at     TIMESTAMPTZ
);
CREATE INDEX ix_notifications_user ON notifications (user_id, created_at DESC);

-- One pending weekly review prompt per User (FR-33)
CREATE UNIQUE INDEX ux_reminders_weekly_pending ON reminders (user_id)
    WHERE kind = 'WEEKLY_REVIEW' AND delivered = FALSE AND deleted_at IS NULL;

-- ---------------------------------------------------------------------
-- Calendar integration (FR-36 .. FR-39)
-- ---------------------------------------------------------------------
-- The remote version of a conflict contains personal text, so it is encrypted like the rest (NFR-26).
ALTER TABLE appointments ALTER COLUMN conflict_remote TYPE TEXT USING conflict_remote::text;
-- Idempotency key for creating the event at the provider: a retry never makes a second event (NFR-7).
ALTER TABLE appointments ADD COLUMN push_key UUID;
ALTER TABLE appointments ALTER COLUMN external_id TYPE TEXT;
ALTER TABLE task_calendar_events ALTER COLUMN external_id TYPE TEXT;
-- Appointments from an .ics file have no calendar account; importing the file twice must not duplicate them.
CREATE UNIQUE INDEX ux_appointments_ics ON appointments (user_id, external_id)
    WHERE calendar_account_id IS NULL AND external_id IS NOT NULL;

ALTER TABLE calendar_accounts ADD COLUMN last_error VARCHAR(32);
-- Lease that keeps two sync runs of one account from overlapping; expires if a server dies.
ALTER TABLE calendar_accounts ADD COLUMN sync_lease_until TIMESTAMPTZ;
