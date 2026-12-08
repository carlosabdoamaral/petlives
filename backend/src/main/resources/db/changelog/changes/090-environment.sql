--liquibase formatted sql

--changeset petlives:090-environment-1
-- Avaliação ambiental por endereço (não por animal). rejected_by_conflict_id sem FK (sync_conflict é do módulo sync, 110).
CREATE TABLE environment_assessment (
    id                      UUID PRIMARY KEY,
    created_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by              UUID REFERENCES app_user (id),
    updated_at              TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by              UUID REFERENCES app_user (id),
    source_device           VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                 BIGINT       NOT NULL DEFAULT 1,
    deleted_at              TIMESTAMPTZ,
    server_seq              BIGINT       NOT NULL,
    server_txid             XID8         NOT NULL,
    event_at                TIMESTAMPTZ  NOT NULL,
    recorded_at             TIMESTAMPTZ  NOT NULL,
    recorded_offline        BOOLEAN      NOT NULL DEFAULT false,
    previous_version_id     UUID REFERENCES environment_assessment (id),
    correction_reason       VARCHAR(500),
    divergent_correction    BOOLEAN      NOT NULL DEFAULT false,
    rejected_by_conflict_id UUID,
    address_id              UUID         NOT NULL REFERENCES address (id),
    overall_note            TEXT,
    index_score             NUMERIC(5,1),
    index_band              VARCHAR(30),
    CONSTRAINT environment_assessment_correction_reason_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL)
);
CREATE INDEX environment_assessment_address_ix ON environment_assessment (address_id, event_at DESC);
CREATE INDEX environment_assessment_previous_ix ON environment_assessment (previous_version_id);
CREATE INDEX environment_assessment_server_seq_ix ON environment_assessment (server_seq);
CREATE TRIGGER environment_assessment_sync BEFORE INSERT OR UPDATE ON environment_assessment
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER environment_assessment_append_only BEFORE UPDATE OR DELETE ON environment_assessment
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();

CREATE TABLE environment_assessment_item (
    id                UUID PRIMARY KEY,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by        UUID REFERENCES app_user (id),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by        UUID REFERENCES app_user (id),
    source_device     VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version           BIGINT       NOT NULL DEFAULT 1,
    deleted_at        TIMESTAMPTZ,
    server_seq        BIGINT       NOT NULL,
    server_txid       XID8         NOT NULL,
    assessment_id     UUID         NOT NULL REFERENCES environment_assessment (id),
    checklist_item_id UUID         NOT NULL REFERENCES environment_checklist_item (id),
    rating            VARCHAR(20)  NOT NULL CHECK (rating IN ('ADEQUATE', 'PARTIAL', 'INADEQUATE', 'NOT_APPLICABLE')),
    note              VARCHAR(500),
    CONSTRAINT environment_assessment_item_uk UNIQUE (assessment_id, checklist_item_id)
);
CREATE INDEX environment_assessment_item_checklist_ix ON environment_assessment_item (checklist_item_id);
CREATE INDEX environment_assessment_item_server_seq_ix ON environment_assessment_item (server_seq);
CREATE TRIGGER environment_assessment_item_sync BEFORE INSERT OR UPDATE ON environment_assessment_item
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER environment_assessment_item_append_only BEFORE UPDATE OR DELETE ON environment_assessment_item
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();
