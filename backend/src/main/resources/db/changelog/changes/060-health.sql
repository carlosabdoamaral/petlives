--liquibase formatted sql

--changeset petlives:060-health-1 splitStatements:false
-- Guarda de registro append-only (modelo-dados §5, ADR-015) dos módulos health, reproduction, nutrition e environment.
-- Nome próprio de propósito: a função forbid_clinical_update() pertence a 050-clinical.sql (outro módulo) e não existe
-- neste pacote de trabalho. Bloqueia DELETE e qualquer UPDATE que mude coluna de conteúdo. As colunas de sincronização,
-- as derivadas da resolução de correção divergente e as listadas em TG_ARGV (por tabela) podem mudar.
CREATE OR REPLACE FUNCTION guard_append_only_record() RETURNS trigger AS $$
DECLARE
    ignored text[] := ARRAY['server_seq', 'server_txid', 'version', 'updated_at', 'updated_by', 'divergent_correction', 'rejected_by_conflict_id'] || TG_ARGV;
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Registro clínico não pode ser excluído (tabela %).', TG_TABLE_NAME USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF (to_jsonb(NEW) - ignored) IS DISTINCT FROM (to_jsonb(OLD) - ignored) THEN
        RAISE EXCEPTION 'Registro clínico é imutável; use uma correção (tabela %).', TG_TABLE_NAME USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

--changeset petlives:060-health-2
-- encounter_id e rejected_by_conflict_id não têm FK aqui: encounter (050) e sync_conflict (110) vivem em outros módulos.
-- A FK de encounter_id é criada pelo changeset 060-health-3 quando a tabela existe (pós-merge); a de
-- rejected_by_conflict_id é responsabilidade do changelog de sync (110), como diz modelo-dados §6.
CREATE TABLE vaccination (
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
    previous_version_id     UUID REFERENCES vaccination (id),
    correction_reason       VARCHAR(500),
    divergent_correction    BOOLEAN      NOT NULL DEFAULT false,
    rejected_by_conflict_id UUID,
    animal_id               UUID         NOT NULL REFERENCES animal (id),
    address_id              UUID         NOT NULL REFERENCES address (id),
    encounter_id            UUID,
    vaccine_id              UUID         NOT NULL REFERENCES vaccine (id),
    dose_protocol_id        UUID REFERENCES vaccine_dose_protocol (id),
    dose_kind               VARCHAR(15)  NOT NULL CHECK (dose_kind IN ('SERIES_DOSE', 'BOOSTER')),
    milk_withdrawal_days    INTEGER CHECK (milk_withdrawal_days >= 0),
    meat_withdrawal_days    INTEGER CHECK (meat_withdrawal_days >= 0),
    manufacturer            VARCHAR(120),
    lot_number              VARCHAR(40)  NOT NULL,
    lot_expiry_date         DATE,
    route                   VARCHAR(20) CHECK (route IN ('SC', 'IM', 'INTRANASAL', 'ORAL', 'OTHER')),
    body_site               VARCHAR(80),
    responsible_vet_id      UUID         NOT NULL REFERENCES app_user (id),
    next_dose_due_date      DATE,
    next_dose_adjusted      BOOLEAN      NOT NULL DEFAULT false,
    CONSTRAINT vaccination_correction_reason_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL),
    CONSTRAINT vaccination_series_protocol_ck CHECK (dose_kind <> 'SERIES_DOSE' OR dose_protocol_id IS NOT NULL)
);
CREATE INDEX vaccination_animal_vaccine_ix ON vaccination (animal_id, vaccine_id, event_at DESC);
CREATE INDEX vaccination_lot_ix ON vaccination (vaccine_id, lot_number);
CREATE INDEX vaccination_address_due_ix ON vaccination (address_id, next_dose_due_date);
CREATE INDEX vaccination_previous_ix ON vaccination (previous_version_id);
CREATE INDEX vaccination_dose_protocol_ix ON vaccination (dose_protocol_id);
CREATE INDEX vaccination_responsible_vet_ix ON vaccination (responsible_vet_id);
CREATE INDEX vaccination_server_seq_ix ON vaccination (server_seq);
CREATE TRIGGER vaccination_sync BEFORE INSERT OR UPDATE ON vaccination
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER vaccination_append_only BEFORE UPDATE OR DELETE ON vaccination
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();

--changeset petlives:060-health-3 splitStatements:false
DO $$
BEGIN
    IF to_regclass('encounter') IS NOT NULL THEN
        ALTER TABLE vaccination ADD CONSTRAINT vaccination_encounter_fk FOREIGN KEY (encounter_id) REFERENCES encounter (id);
        CREATE INDEX vaccination_encounter_ix ON vaccination (encounter_id);
    END IF;
END
$$;
