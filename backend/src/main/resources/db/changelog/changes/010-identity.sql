--liquibase formatted sql

--changeset petlives:010-identity-1
CREATE TABLE app_user (
    id                  UUID PRIMARY KEY,
    created_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by          UUID REFERENCES app_user (id),
    updated_at          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by          UUID REFERENCES app_user (id),
    source_device       VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version             BIGINT       NOT NULL DEFAULT 1,
    deleted_at          TIMESTAMPTZ,
    server_seq          BIGINT       NOT NULL,
    server_txid         XID8         NOT NULL,
    email               VARCHAR(254) NOT NULL,
    name                VARCHAR(150) NOT NULL,
    password_hash       VARCHAR(100) NOT NULL,
    profile             VARCHAR(10)  NOT NULL CHECK (profile IN ('ADMIN', 'VET', 'OBSERVER', 'TUTOR')),
    status              VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE')),
    -- FK para tutor entra em 030-registry.sql (a tabela ainda não existe).
    tutor_id            UUID,
    failed_login_count  INTEGER      NOT NULL DEFAULT 0,
    locked_until        TIMESTAMPTZ,
    last_login_at       TIMESTAMPTZ,
    password_changed_at TIMESTAMPTZ,
    CONSTRAINT app_user_tutor_profile_ck CHECK ((profile = 'TUTOR') = (tutor_id IS NOT NULL))
);
CREATE UNIQUE INDEX app_user_email_uk ON app_user (lower(email));
CREATE UNIQUE INDEX app_user_tutor_uk ON app_user (tutor_id) WHERE tutor_id IS NOT NULL;
CREATE INDEX app_user_profile_ix ON app_user (profile);
CREATE INDEX app_user_server_seq_ix ON app_user (server_seq);
CREATE TRIGGER app_user_sync BEFORE INSERT OR UPDATE ON app_user
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:010-identity-2
-- FKs de company_id e address_id entram em 020-organization.sql.
CREATE TABLE user_company_link (
    id            UUID PRIMARY KEY,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by    UUID REFERENCES app_user (id),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by    UUID REFERENCES app_user (id),
    source_device VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version       BIGINT      NOT NULL DEFAULT 1,
    deleted_at    TIMESTAMPTZ,
    server_seq    BIGINT      NOT NULL,
    server_txid   XID8        NOT NULL,
    user_id       UUID        NOT NULL REFERENCES app_user (id),
    company_id    UUID        NOT NULL
);
CREATE UNIQUE INDEX user_company_link_uk ON user_company_link (user_id, company_id) WHERE deleted_at IS NULL;
CREATE INDEX user_company_link_company_ix ON user_company_link (company_id);
CREATE INDEX user_company_link_server_seq_ix ON user_company_link (server_seq);
CREATE TRIGGER user_company_link_sync BEFORE INSERT OR UPDATE ON user_company_link
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

CREATE TABLE user_address_link (
    id            UUID PRIMARY KEY,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by    UUID REFERENCES app_user (id),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by    UUID REFERENCES app_user (id),
    source_device VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version       BIGINT      NOT NULL DEFAULT 1,
    deleted_at    TIMESTAMPTZ,
    server_seq    BIGINT      NOT NULL,
    server_txid   XID8        NOT NULL,
    user_id       UUID        NOT NULL REFERENCES app_user (id),
    address_id    UUID        NOT NULL
);
CREATE UNIQUE INDEX user_address_link_uk ON user_address_link (user_id, address_id) WHERE deleted_at IS NULL;
CREATE INDEX user_address_link_address_ix ON user_address_link (address_id);
CREATE INDEX user_address_link_server_seq_ix ON user_address_link (server_seq);
CREATE TRIGGER user_address_link_sync BEFORE INSERT OR UPDATE ON user_address_link
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:010-identity-3
CREATE TABLE refresh_token (
    id             UUID PRIMARY KEY,
    user_id        UUID        NOT NULL REFERENCES app_user (id),
    token_hash     CHAR(64)    NOT NULL,
    family_id      UUID        NOT NULL,
    device_id      VARCHAR(64),
    source_device  VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    issued_at      TIMESTAMPTZ NOT NULL,
    expires_at     TIMESTAMPTZ NOT NULL,
    revoked_at     TIMESTAMPTZ,
    replaced_by_id UUID REFERENCES refresh_token (id)
);
CREATE UNIQUE INDEX refresh_token_hash_uk ON refresh_token (token_hash);
CREATE INDEX refresh_token_user_ix ON refresh_token (user_id);
CREATE INDEX refresh_token_family_ix ON refresh_token (family_id);

CREATE TABLE password_reset_token (
    id         UUID PRIMARY KEY,
    user_id    UUID        NOT NULL REFERENCES app_user (id),
    token_hash CHAR(64)    NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at    TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX password_reset_token_hash_uk ON password_reset_token (token_hash);
CREATE INDEX password_reset_token_user_ix ON password_reset_token (user_id);

CREATE TABLE login_attempt (
    id            BIGSERIAL PRIMARY KEY,
    user_id       UUID REFERENCES app_user (id),
    email_hash    CHAR(64)    NOT NULL,
    success       BOOLEAN     NOT NULL,
    ip_hash       CHAR(64),
    source_device VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    attempted_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX login_attempt_user_ix ON login_attempt (user_id, attempted_at DESC);
