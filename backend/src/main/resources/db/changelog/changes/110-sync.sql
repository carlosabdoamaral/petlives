--liquibase formatted sql

--changeset petlives:110-sync-1
-- Log de idempotência do push (contratos §9.2). Sem colunas STD: não sincroniza.
-- Não há REVOKE UPDATE aqui: a anonimização (P2) precisa redigir `response` das operações da entidade tutor.
CREATE TABLE sync_operation (
    id              UUID PRIMARY KEY,
    user_id         UUID         NOT NULL REFERENCES app_user (id),
    idempotency_key UUID         NOT NULL,
    device_id       VARCHAR(64)  NOT NULL,
    source_device   VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    entity          VARCHAR(40)  NOT NULL,
    entity_id       UUID         NOT NULL,
    op              VARCHAR(10)  NOT NULL CHECK (op IN ('UPSERT', 'DELETE')),
    status          VARCHAR(10)  NOT NULL CHECK (status IN ('APPLIED', 'CONFLICT', 'REJECTED')),
    request_hash    CHAR(64)     NOT NULL,
    response        JSONB        NOT NULL,
    received_at     TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX sync_operation_key_uk ON sync_operation (user_id, idempotency_key);
CREATE INDEX sync_operation_user_ix ON sync_operation (user_id, received_at DESC);
CREATE INDEX sync_operation_entity_ix ON sync_operation (entity, entity_id);

--changeset petlives:110-sync-2
CREATE TABLE sync_conflict (
    id                   UUID PRIMARY KEY,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by           UUID REFERENCES app_user (id),
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by           UUID REFERENCES app_user (id),
    source_device        VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version              BIGINT       NOT NULL DEFAULT 1,
    deleted_at           TIMESTAMPTZ,
    server_seq           BIGINT       NOT NULL,
    server_txid          XID8         NOT NULL,
    kind                 VARCHAR(25)  NOT NULL CHECK (kind IN ('FIELD', 'EDIT_AFTER_DELETE', 'DIVERGENT_CORRECTION')),
    entity               VARCHAR(40)  NOT NULL,
    entity_id            UUID         NOT NULL,
    field                VARCHAR(60),
    server_value         JSONB,
    client_value         JSONB,
    base_version         BIGINT,
    server_field_version BIGINT,
    competing_record_ids UUID[],
    address_id           UUID REFERENCES address (id),
    client_user_id       UUID         NOT NULL REFERENCES app_user (id),
    server_user_id       UUID REFERENCES app_user (id),
    -- O conflito é gravado pelo handler antes da linha de sync_operation (gravada ao fim da transação da operação).
    sync_operation_id    UUID REFERENCES sync_operation (id) DEFERRABLE INITIALLY DEFERRED,
    state                VARCHAR(10)  NOT NULL DEFAULT 'OPEN' CHECK (state IN ('OPEN', 'RESOLVED')),
    resolution           VARCHAR(15)  CHECK (resolution IN ('KEEP_SERVER', 'USE_CLIENT', 'CUSTOM', 'CHOOSE_VERSION')),
    resolved_value       JSONB,
    resolved_by          UUID REFERENCES app_user (id),
    resolved_at          TIMESTAMPTZ,
    CONSTRAINT sync_conflict_field_ck CHECK (kind <> 'FIELD' OR field IS NOT NULL)
);
CREATE INDEX sync_conflict_state_address_ix ON sync_conflict (state, address_id);
CREATE INDEX sync_conflict_client_ix ON sync_conflict (client_user_id, state);
CREATE INDEX sync_conflict_server_user_ix ON sync_conflict (server_user_id, state);
CREATE INDEX sync_conflict_entity_ix ON sync_conflict (entity, entity_id);
CREATE INDEX sync_conflict_operation_ix ON sync_conflict (sync_operation_id);
CREATE INDEX sync_conflict_server_seq_ix ON sync_conflict (server_seq);
CREATE TRIGGER sync_conflict_sync BEFORE INSERT OR UPDATE ON sync_conflict
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

-- As FKs `rejected_by_conflict_id` das tabelas clínicas entram na integração pós-merge (faixa 140-149):
-- aquelas tabelas não existem neste pacote de trabalho.
