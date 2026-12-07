--liquibase formatted sql

--changeset petlives:070-reproduction-1
-- encounter_id e rejected_by_conflict_id: mesma regra de 060-health.sql (sem FK aqui).
CREATE TABLE reproductive_event (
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
    previous_version_id     UUID REFERENCES reproductive_event (id),
    correction_reason       VARCHAR(500),
    divergent_correction    BOOLEAN      NOT NULL DEFAULT false,
    rejected_by_conflict_id UUID,
    animal_id               UUID         NOT NULL REFERENCES animal (id),
    address_id              UUID         NOT NULL REFERENCES address (id),
    encounter_id            UUID,
    type                    VARCHAR(30)  NOT NULL CHECK (type IN ('HEAT', 'NATURAL_MATING', 'ARTIFICIAL_INSEMINATION', 'PREGNANCY_DIAGNOSIS', 'BIRTH', 'ABORTION', 'WEANING')),
    sire_animal_id          UUID REFERENCES animal (id),
    sire_external_name      VARCHAR(100),
    sire_external_registry  VARCHAR(60),
    semen_code              VARCHAR(60),
    technician_name         VARCHAR(150),
    diagnosis_method        VARCHAR(20) CHECK (diagnosis_method IN ('PALPATION', 'ULTRASOUND', 'OTHER')),
    diagnosis_result        VARCHAR(10) CHECK (diagnosis_result IN ('POSITIVE', 'NEGATIVE')),
    gestational_age_days    INTEGER CHECK (gestational_age_days >= 0),
    expected_birth_date     DATE,
    gestation_reference_id  UUID REFERENCES gestation_reference (id),
    birth_type              VARCHAR(12) CHECK (birth_type IN ('EUTOCIC', 'DYSTOCIC', 'CESAREAN')),
    offspring_total         INTEGER CHECK (offspring_total >= 0),
    offspring_alive         INTEGER CHECK (offspring_alive >= 0),
    offspring_stillborn     INTEGER CHECK (offspring_stillborn >= 0),
    note                    VARCHAR(1000),
    CONSTRAINT reproductive_event_correction_reason_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL),
    CONSTRAINT reproductive_event_sire_ck CHECK (sire_animal_id IS NULL OR sire_external_name IS NULL)
);
CREATE INDEX reproductive_event_animal_ix ON reproductive_event (animal_id, event_at DESC);
CREATE INDEX reproductive_event_address_expected_ix ON reproductive_event (address_id, expected_birth_date);
CREATE INDEX reproductive_event_previous_ix ON reproductive_event (previous_version_id);
CREATE INDEX reproductive_event_sire_ix ON reproductive_event (sire_animal_id);
CREATE INDEX reproductive_event_server_seq_ix ON reproductive_event (server_seq);
CREATE TRIGGER reproductive_event_sync BEFORE INSERT OR UPDATE ON reproductive_event
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER reproductive_event_append_only BEFORE UPDATE OR DELETE ON reproductive_event
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();

--changeset petlives:070-reproduction-2
-- animal.birth_event_id já existe desde 030-registry.sql; aqui só entra a FK (modelo-dados §6).
ALTER TABLE animal ADD CONSTRAINT animal_birth_event_fk FOREIGN KEY (birth_event_id) REFERENCES reproductive_event (id);
CREATE INDEX animal_birth_event_ix ON animal (birth_event_id) WHERE birth_event_id IS NOT NULL;

--changeset petlives:070-reproduction-3 splitStatements:false
DO $$
BEGIN
    IF to_regclass('encounter') IS NOT NULL THEN
        ALTER TABLE reproductive_event ADD CONSTRAINT reproductive_event_encounter_fk FOREIGN KEY (encounter_id) REFERENCES encounter (id);
        CREATE INDEX reproductive_event_encounter_ix ON reproductive_event (encounter_id);
    END IF;
END
$$;
