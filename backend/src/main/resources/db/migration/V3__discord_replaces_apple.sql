-- Discord replaces Apple as a sign-in provider. Apple sign-in was never set up, but any Apple identities
-- or sessions are removed, since they could no longer sign in. The CHECK constraints from V1 have no
-- names, so the columns are rebuilt with new ones (the old constraints go with the dropped columns).

DELETE FROM user_identities WHERE provider = 'APPLE';
DELETE FROM sessions WHERE sign_in_method = 'APPLE';

ALTER TABLE user_identities DROP CONSTRAINT uq_user_identities_provider_subject;
ALTER TABLE user_identities ADD COLUMN new_provider VARCHAR(16) CHECK (new_provider IN ('GOOGLE', 'DISCORD', 'FACEBOOK')) BEFORE subject;
UPDATE user_identities SET new_provider = provider;
ALTER TABLE user_identities DROP COLUMN provider;
ALTER TABLE user_identities ALTER COLUMN new_provider RENAME TO provider;
ALTER TABLE user_identities ALTER COLUMN provider SET NOT NULL;
ALTER TABLE user_identities ADD CONSTRAINT uq_user_identities_provider_subject UNIQUE (provider, subject);

ALTER TABLE sessions ADD COLUMN new_sign_in_method VARCHAR(16)
    CHECK (new_sign_in_method IN ('EMAIL', 'GOOGLE', 'DISCORD', 'FACEBOOK')) BEFORE created_at;
UPDATE sessions SET new_sign_in_method = sign_in_method;
ALTER TABLE sessions DROP COLUMN sign_in_method;
ALTER TABLE sessions ALTER COLUMN new_sign_in_method RENAME TO sign_in_method;
ALTER TABLE sessions ALTER COLUMN sign_in_method SET NOT NULL;
