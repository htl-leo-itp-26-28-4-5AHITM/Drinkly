-- Guests use the app without an account: no email, no password, and no way to sign in again.

ALTER TABLE users ADD COLUMN is_guest BOOLEAN DEFAULT FALSE NOT NULL;
ALTER TABLE users ADD CONSTRAINT ck_users_guest_without_login
    CHECK (NOT is_guest OR (email IS NULL AND password_hash IS NULL));

-- Sessions of guests sign in with GUEST. The CHECK constraint has no name, so the column is rebuilt as in V3.
ALTER TABLE sessions ADD COLUMN new_sign_in_method VARCHAR(16)
    CHECK (new_sign_in_method IN ('EMAIL', 'GOOGLE', 'DISCORD', 'FACEBOOK', 'GUEST')) BEFORE created_at;
UPDATE sessions SET new_sign_in_method = sign_in_method;
ALTER TABLE sessions DROP COLUMN sign_in_method;
ALTER TABLE sessions ALTER COLUMN new_sign_in_method RENAME TO sign_in_method;
ALTER TABLE sessions ALTER COLUMN sign_in_method SET NOT NULL;
