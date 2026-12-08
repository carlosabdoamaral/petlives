--liquibase formatted sql

--changeset petlives:100-alerts-1 splitStatements:false
-- Alerta: só as colunas de fluxo (estado e desfecho) mudam; estados finais (RESOLVED, DISMISSED) nunca mudam; nunca excluído.
CREATE OR REPLACE FUNCTION forbid_alert_update() RETURNS trigger AS $$
DECLARE
    allowed text[] := ARRAY['state', 'acknowledged_at', 'acknowledged_by', 'resolved_at', 'resolved_by', 'resolution_note',
                            'dismissed_at', 'dismissed_by', 'dismiss_reason_id', 'dismiss_note',
                            'updated_by', 'source_device', 'server_seq', 'server_txid', 'version', 'updated_at'];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'alerta não pode ser excluído' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF OLD.state IN ('RESOLVED', 'DISMISSED') THEN
        RAISE EXCEPTION 'alerta em estado final não muda' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF (to_jsonb(NEW) - allowed) IS DISTINCT FROM (to_jsonb(OLD) - allowed) THEN
        RAISE EXCEPTION 'só as colunas de fluxo do alerta podem mudar' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

--changeset petlives:100-alerts-2
-- vaccination_id, reproductive_event_id, feeding_plan_item_id e environment_assessment_id nascem SEM chave estrangeira
-- (ADR-020, item 3): as tabelas dos outros módulos não existem neste pacote; as FKs entram na faixa 140-149.
CREATE TABLE alert (
    id                        UUID PRIMARY KEY,
    created_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by                UUID REFERENCES app_user (id),
    updated_at                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by                UUID REFERENCES app_user (id),
    source_device             VARCHAR(20)   NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                   BIGINT        NOT NULL DEFAULT 1,
    deleted_at                TIMESTAMPTZ,
    server_seq                BIGINT        NOT NULL,
    server_txid               XID8          NOT NULL,
    rule_id                   UUID          NOT NULL REFERENCES alert_rule (id),
    rule_code                 VARCHAR(60)   NOT NULL,
    rule_version              INTEGER       NOT NULL,
    type                      VARCHAR(10)   NOT NULL CHECK (type IN ('RANGE', 'TREND', 'SCHEDULE')),
    severity                  VARCHAR(10)   NOT NULL CHECK (severity IN ('INFO', 'WARNING', 'CRITICAL')),
    downgraded                BOOLEAN       NOT NULL DEFAULT false,
    state                     VARCHAR(12)   NOT NULL CHECK (state IN ('OPEN', 'ACKNOWLEDGED', 'RESOLVED', 'DISMISSED')),
    animal_id                 UUID REFERENCES animal (id),
    address_id                UUID          NOT NULL REFERENCES address (id),
    encounter_id              UUID REFERENCES encounter (id),
    environment_assessment_id UUID,
    measurement_id            UUID REFERENCES measurement (id),
    vaccination_id            UUID,
    reproductive_event_id     UUID,
    feeding_plan_item_id      UUID,
    measurement_type          VARCHAR(30),
    observed_value            NUMERIC(10, 3),
    unit                      VARCHAR(10),
    context                   JSONB         NOT NULL DEFAULT '{}',
    summary                   VARCHAR(300)  NOT NULL,
    dedup_key                 VARCHAR(200)  NOT NULL,
    triggered_at              TIMESTAMPTZ   NOT NULL,
    acknowledged_at           TIMESTAMPTZ,
    acknowledged_by           UUID REFERENCES app_user (id),
    resolved_at               TIMESTAMPTZ,
    resolved_by               UUID REFERENCES app_user (id),
    resolution_note           VARCHAR(1000),
    dismissed_at              TIMESTAMPTZ,
    dismissed_by              UUID REFERENCES app_user (id),
    dismiss_reason_id         UUID REFERENCES dismiss_reason (id),
    dismiss_note              VARCHAR(1000),
    CONSTRAINT alert_subject_ck CHECK (animal_id IS NOT NULL OR environment_assessment_id IS NOT NULL),
    CONSTRAINT alert_dismiss_ck CHECK (state <> 'DISMISSED' OR dismiss_reason_id IS NOT NULL)
);
-- Alerta ativo não se repete (ADR-014): jobs e reprocessamentos são idempotentes.
CREATE UNIQUE INDEX alert_dedup_active_uk ON alert (dedup_key) WHERE state IN ('OPEN', 'ACKNOWLEDGED');
CREATE INDEX alert_address_state_ix ON alert (address_id, state, severity, triggered_at DESC);
CREATE INDEX alert_animal_state_ix ON alert (animal_id, state);
CREATE INDEX alert_measurement_ix ON alert (measurement_id);
CREATE INDEX alert_encounter_ix ON alert (encounter_id);
CREATE INDEX alert_rule_ix ON alert (rule_id);
CREATE INDEX alert_dismiss_reason_ix ON alert (dismiss_reason_id);
CREATE INDEX alert_server_seq_ix ON alert (server_seq);
CREATE TRIGGER alert_flow_only BEFORE UPDATE OR DELETE ON alert
    FOR EACH ROW EXECUTE FUNCTION forbid_alert_update();
CREATE TRIGGER alert_sync BEFORE INSERT OR UPDATE ON alert
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
