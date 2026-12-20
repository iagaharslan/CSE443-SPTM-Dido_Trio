-- =====================================================================
-- Day 2: authentication and encryption at rest
-- =====================================================================

-- Refresh tokens (FR-2). Only a SHA-256 hash of the token is stored.
-- Tokens are rotated on every use; all tokens of one login share a family_id,
-- so re-use of an old token (theft) revokes the whole family.
CREATE TABLE refresh_tokens (
    id           UUID PRIMARY KEY,
    user_id      UUID         NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    family_id    UUID         NOT NULL,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    device_name  VARCHAR(100),
    expires_at   TIMESTAMPTZ  NOT NULL,
    revoked_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
CREATE INDEX ix_refresh_tokens_family ON refresh_tokens (family_id);

-- NFR-26: personal text is stored AES-256-GCM encrypted ("enc:v1:<base64>").
-- Ciphertext is longer than the plain text, so the length limits move from the
-- database to request validation and these columns become TEXT.
ALTER TABLE sub_missions    ALTER COLUMN title    TYPE TEXT;
ALTER TABLE tasks           ALTER COLUMN title    TYPE TEXT,
                            ALTER COLUMN location TYPE TEXT;
ALTER TABLE checklist_items ALTER COLUMN text     TYPE TEXT;
ALTER TABLE achievements    ALTER COLUMN title    TYPE TEXT;
ALTER TABLE appointments    ALTER COLUMN title    TYPE TEXT,
                            ALTER COLUMN location TYPE TEXT;
