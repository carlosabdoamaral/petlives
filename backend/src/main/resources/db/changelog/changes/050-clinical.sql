--liquibase formatted sql

--changeset petlives:050-clinical-1 splitStatements:false
-- Gatilho genérico de registros clínicos append-only (modelo-dados §5). Rejeita DELETE e qualquer UPDATE que altere
-- uma coluna fora da lista passada em TG_ARGV. As colunas que o gatilho de sincronização (set_sync_columns) escreve e
-- as colunas derivadas da resolução de conflitos precisam estar na lista. Os módulos health, reproduction, nutrition e
-- environment reutilizam esta função nas suas tabelas clínicas.
CREATE OR REPLACE FUNCTION forbid_clinical_update() RETURNS trigger AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'registro clínico não pode ser excluído (tabela %)', TG_TABLE_NAME USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF (to_jsonb(NEW) - TG_ARGV) IS DISTINCT FROM (to_jsonb(OLD) - TG_ARGV) THEN
        RAISE EXCEPTION 'registro clínico é imutável: crie uma nova versão (tabela %)', TG_TABLE_NAME USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

--changeset petlives:050-clinical-2 splitStatements:false
-- Atendimento: enquanto OPEN só reason, notes e a finalização (status, finished_at) mudam; FINISHED é imutável.
CREATE OR REPLACE FUNCTION forbid_encounter_update() RETURNS trigger AS $$
DECLARE
    allowed text[] := ARRAY['reason', 'notes', 'status', 'finished_at', 'updated_by', 'source_device', 'server_seq', 'server_txid', 'version', 'updated_at'];
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'atendimento não pode ser excluído' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF OLD.status = 'FINISHED' THEN
        RAISE EXCEPTION 'atendimento finalizado é imutável' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF (to_jsonb(NEW) - allowed) IS DISTINCT FROM (to_jsonb(OLD) - allowed) THEN
        RAISE EXCEPTION 'só motivo, observações e finalização do atendimento podem mudar' USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

--changeset petlives:050-clinical-3
CREATE TABLE encounter (
    id               UUID PRIMARY KEY,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by       UUID REFERENCES app_user (id),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by       UUID REFERENCES app_user (id),
    source_device    VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version          BIGINT       NOT NULL DEFAULT 1,
    deleted_at       TIMESTAMPTZ,
    server_seq       BIGINT       NOT NULL,
    server_txid      XID8         NOT NULL,
    animal_id        UUID         NOT NULL REFERENCES animal (id),
    address_id       UUID         NOT NULL REFERENCES address (id),
    vet_id           UUID         NOT NULL REFERENCES app_user (id),
    reason           VARCHAR(300),
    notes            TEXT,
    status           VARCHAR(10)  NOT NULL CHECK (status IN ('OPEN', 'FINISHED')),
    started_at       TIMESTAMPTZ  NOT NULL,
    finished_at      TIMESTAMPTZ,
    recorded_at      TIMESTAMPTZ  NOT NULL,
    recorded_offline BOOLEAN      NOT NULL DEFAULT false,
    CONSTRAINT encounter_finished_ck CHECK (status = 'OPEN' OR finished_at IS NOT NULL)
);
CREATE INDEX encounter_animal_ix ON encounter (animal_id, started_at DESC);
CREATE INDEX encounter_address_ix ON encounter (address_id, started_at DESC);
CREATE INDEX encounter_vet_ix ON encounter (vet_id, started_at DESC);
CREATE INDEX encounter_server_seq_ix ON encounter (server_seq);
-- Um animal tem no máximo um atendimento aberto por veterinário (409 encounter-already-open).
CREATE UNIQUE INDEX encounter_open_uk ON encounter (animal_id, vet_id) WHERE status = 'OPEN';
CREATE TRIGGER encounter_immutable BEFORE UPDATE OR DELETE ON encounter
    FOR EACH ROW EXECUTE FUNCTION forbid_encounter_update();
CREATE TRIGGER encounter_sync BEFORE INSERT OR UPDATE ON encounter
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:050-clinical-4
CREATE TABLE measurement (
    id                       UUID PRIMARY KEY,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by               UUID REFERENCES app_user (id),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by               UUID REFERENCES app_user (id),
    source_device            VARCHAR(20)   NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                  BIGINT        NOT NULL DEFAULT 1,
    deleted_at               TIMESTAMPTZ,
    server_seq               BIGINT        NOT NULL,
    server_txid              XID8          NOT NULL,
    event_at                 TIMESTAMPTZ   NOT NULL,
    recorded_at              TIMESTAMPTZ   NOT NULL,
    recorded_offline         BOOLEAN       NOT NULL DEFAULT false,
    previous_version_id      UUID REFERENCES measurement (id),
    correction_reason        VARCHAR(500),
    divergent_correction     BOOLEAN       NOT NULL DEFAULT false,
    -- FK para sync_conflict(id) entra na integração pós-merge (faixa 140-149): a tabela nasce em 110-sync.sql.
    rejected_by_conflict_id  UUID,
    encounter_id             UUID          NOT NULL REFERENCES encounter (id),
    animal_id                UUID          NOT NULL REFERENCES animal (id),
    address_id               UUID          NOT NULL REFERENCES address (id),
    type                     VARCHAR(30)   NOT NULL CHECK (type IN ('TEMPERATURE', 'HEART_RATE', 'RESPIRATORY_RATE', 'BLOOD_PRESSURE', 'CRT', 'WEIGHT', 'BCS', 'HYDRATION', 'BODY_MEASUREMENT')),
    numeric_value            NUMERIC(10, 3),
    unit                     VARCHAR(10)   NOT NULL,
    method                   VARCHAR(30),
    context                  VARCHAR(20)   NOT NULL DEFAULT 'REST' CHECK (context IN ('REST', 'POST_EXERCISE', 'RESTRAINT_STRESS', 'HOT_ENVIRONMENT', 'POST_TRANSPORT')),
    details                  JSONB         NOT NULL DEFAULT '{}',
    note                     VARCHAR(1000),
    reference_status         VARCHAR(14)   NOT NULL CHECK (reference_status IN ('BELOW', 'WITHIN', 'ABOVE', 'NO_REFERENCE', 'NOT_COMPARABLE')),
    age_group                VARCHAR(8)    NOT NULL CHECK (age_group IN ('NEONATE', 'YOUNG', 'ADULT')),
    reference_range_id       UUID REFERENCES reference_range (id),
    body_measurement_type_id UUID REFERENCES body_measurement_type (id),
    CONSTRAINT measurement_correction_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL),
    CONSTRAINT measurement_body_type_ck CHECK (type <> 'BODY_MEASUREMENT' OR body_measurement_type_id IS NOT NULL)
);
CREATE INDEX measurement_animal_type_ix ON measurement (animal_id, type, event_at DESC);
CREATE INDEX measurement_encounter_ix ON measurement (encounter_id);
CREATE INDEX measurement_address_ix ON measurement (address_id, event_at DESC);
CREATE INDEX measurement_previous_ix ON measurement (previous_version_id);
CREATE INDEX measurement_reference_range_ix ON measurement (reference_range_id);
CREATE INDEX measurement_server_seq_ix ON measurement (server_seq);
CREATE TRIGGER measurement_append_only BEFORE UPDATE OR DELETE ON measurement
    FOR EACH ROW EXECUTE FUNCTION forbid_clinical_update('divergent_correction', 'rejected_by_conflict_id', 'server_seq', 'server_txid', 'version', 'updated_at', 'updated_by');
CREATE TRIGGER measurement_sync BEFORE INSERT OR UPDATE ON measurement
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:050-clinical-5
CREATE TABLE anamnesis (
    id                       UUID PRIMARY KEY,
    created_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by               UUID REFERENCES app_user (id),
    updated_at               TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by               UUID REFERENCES app_user (id),
    source_device            VARCHAR(20)   NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                  BIGINT        NOT NULL DEFAULT 1,
    deleted_at               TIMESTAMPTZ,
    server_seq               BIGINT        NOT NULL,
    server_txid              XID8          NOT NULL,
    event_at                 TIMESTAMPTZ   NOT NULL,
    recorded_at              TIMESTAMPTZ   NOT NULL,
    recorded_offline         BOOLEAN       NOT NULL DEFAULT false,
    previous_version_id      UUID REFERENCES anamnesis (id),
    correction_reason        VARCHAR(500),
    divergent_correction     BOOLEAN       NOT NULL DEFAULT false,
    rejected_by_conflict_id  UUID,
    encounter_id             UUID          NOT NULL REFERENCES encounter (id),
    animal_id                UUID          NOT NULL REFERENCES animal (id),
    address_id               UUID          NOT NULL REFERENCES address (id),
    template_id              UUID          NOT NULL REFERENCES anamnesis_template (id),
    template_version         INTEGER       NOT NULL,
    answers                  JSONB         NOT NULL,
    free_text                TEXT,
    CONSTRAINT anamnesis_correction_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL)
);
CREATE INDEX anamnesis_animal_ix ON anamnesis (animal_id, event_at DESC);
CREATE INDEX anamnesis_encounter_ix ON anamnesis (encounter_id);
CREATE INDEX anamnesis_previous_ix ON anamnesis (previous_version_id);
CREATE INDEX anamnesis_template_ix ON anamnesis (template_id);
CREATE INDEX anamnesis_address_ix ON anamnesis (address_id);
CREATE INDEX anamnesis_server_seq_ix ON anamnesis (server_seq);
CREATE TRIGGER anamnesis_append_only BEFORE UPDATE OR DELETE ON anamnesis
    FOR EACH ROW EXECUTE FUNCTION forbid_clinical_update('divergent_correction', 'rejected_by_conflict_id', 'server_seq', 'server_txid', 'version', 'updated_at', 'updated_by');
CREATE TRIGGER anamnesis_sync BEFORE INSERT OR UPDATE ON anamnesis
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
