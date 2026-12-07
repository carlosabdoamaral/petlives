--liquibase formatted sql

--changeset petlives:080-nutrition-1
-- Plano alimentar: cabeçalho (feeding_plan), versões e itens append-only, execuções clínicas append-only.
-- A guarda guard_append_only_record() é criada em 060-health.sql (roda antes, ordem alfabética).
CREATE TABLE feeding_plan (
    id                 UUID PRIMARY KEY,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by         UUID REFERENCES app_user (id),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by         UUID REFERENCES app_user (id),
    source_device      VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version            BIGINT      NOT NULL DEFAULT 1,
    deleted_at         TIMESTAMPTZ,
    server_seq         BIGINT      NOT NULL,
    server_txid        XID8        NOT NULL,
    animal_id          UUID        NOT NULL REFERENCES animal (id),
    address_id         UUID        NOT NULL REFERENCES address (id),
    status             VARCHAR(10) NOT NULL CHECK (status IN ('ACTIVE', 'ENDED')),
    current_version_id UUID
);
-- Um plano ACTIVE por animal (F1). Um plano cuja versão vigente já terminou é marcado ENDED pela aplicação antes de criar o novo.
CREATE UNIQUE INDEX feeding_plan_active_animal_uk ON feeding_plan (animal_id) WHERE status = 'ACTIVE';
CREATE INDEX feeding_plan_address_ix ON feeding_plan (address_id);
CREATE INDEX feeding_plan_server_seq_ix ON feeding_plan (server_seq);
CREATE TRIGGER feeding_plan_sync BEFORE INSERT OR UPDATE ON feeding_plan
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
-- Só status e current_version_id mudam (modelo-dados §5).
CREATE TRIGGER feeding_plan_append_only BEFORE UPDATE OR DELETE ON feeding_plan
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record('status', 'current_version_id');

CREATE TABLE feeding_plan_version (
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
    plan_id          UUID         NOT NULL REFERENCES feeding_plan (id),
    version_number   INTEGER      NOT NULL,
    valid_from       DATE         NOT NULL,
    valid_to         DATE,
    goal             VARCHAR(20)  NOT NULL CHECK (goal IN ('MAINTENANCE', 'WEIGHT_GAIN', 'WEIGHT_LOSS', 'RECOVERY', 'GROWTH', 'GESTATION_LACTATION', 'OTHER')),
    instructions     TEXT,
    prescribed_by    UUID         NOT NULL REFERENCES app_user (id),
    prescribed_at    TIMESTAMPTZ  NOT NULL,
    recorded_at      TIMESTAMPTZ  NOT NULL,
    recorded_offline BOOLEAN      NOT NULL DEFAULT false,
    change_reason    VARCHAR(500),
    CONSTRAINT feeding_plan_version_number_uk UNIQUE (plan_id, version_number),
    CONSTRAINT feeding_plan_version_period_ck CHECK (valid_to IS NULL OR valid_to >= valid_from),
    CONSTRAINT feeding_plan_version_reason_ck CHECK (version_number = 1 OR change_reason IS NOT NULL)
);
CREATE INDEX feeding_plan_version_prescribed_by_ix ON feeding_plan_version (prescribed_by);
CREATE INDEX feeding_plan_version_server_seq_ix ON feeding_plan_version (server_seq);
CREATE TRIGGER feeding_plan_version_sync BEFORE INSERT OR UPDATE ON feeding_plan_version
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER feeding_plan_version_append_only BEFORE UPDATE OR DELETE ON feeding_plan_version
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();

ALTER TABLE feeding_plan ADD CONSTRAINT feeding_plan_current_version_fk FOREIGN KEY (current_version_id) REFERENCES feeding_plan_version (id);
CREATE INDEX feeding_plan_current_version_ix ON feeding_plan (current_version_id);

CREATE TABLE feeding_plan_item (
    id              UUID PRIMARY KEY,
    created_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by      UUID REFERENCES app_user (id),
    updated_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by      UUID REFERENCES app_user (id),
    source_device   VARCHAR(20)   NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version         BIGINT        NOT NULL DEFAULT 1,
    deleted_at      TIMESTAMPTZ,
    server_seq      BIGINT        NOT NULL,
    server_txid     XID8          NOT NULL,
    plan_version_id UUID          NOT NULL REFERENCES feeding_plan_version (id),
    food_id         UUID          NOT NULL REFERENCES food (id),
    quantity        NUMERIC(10,3) NOT NULL CHECK (quantity > 0),
    unit            VARCHAR(10)   NOT NULL CHECK (unit IN ('g', 'kg', 'mL')),
    schedule_times  TIME[]        NOT NULL CHECK (cardinality(schedule_times) >= 1),
    notes           VARCHAR(500)
);
CREATE INDEX feeding_plan_item_version_ix ON feeding_plan_item (plan_version_id);
CREATE INDEX feeding_plan_item_food_ix ON feeding_plan_item (food_id);
CREATE INDEX feeding_plan_item_server_seq_ix ON feeding_plan_item (server_seq);
CREATE TRIGGER feeding_plan_item_sync BEFORE INSERT OR UPDATE ON feeding_plan_item
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER feeding_plan_item_append_only BEFORE UPDATE OR DELETE ON feeding_plan_item
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();

--changeset petlives:080-nutrition-2
CREATE TABLE feeding_execution (
    id                      UUID PRIMARY KEY,
    created_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    created_by              UUID REFERENCES app_user (id),
    updated_at              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by              UUID REFERENCES app_user (id),
    source_device           VARCHAR(20)   NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                 BIGINT        NOT NULL DEFAULT 1,
    deleted_at              TIMESTAMPTZ,
    server_seq              BIGINT        NOT NULL,
    server_txid             XID8          NOT NULL,
    event_at                TIMESTAMPTZ   NOT NULL,
    recorded_at             TIMESTAMPTZ   NOT NULL,
    recorded_offline        BOOLEAN       NOT NULL DEFAULT false,
    previous_version_id     UUID REFERENCES feeding_execution (id),
    correction_reason       VARCHAR(500),
    divergent_correction    BOOLEAN       NOT NULL DEFAULT false,
    rejected_by_conflict_id UUID,
    plan_item_id            UUID          NOT NULL REFERENCES feeding_plan_item (id),
    plan_version_id         UUID          NOT NULL REFERENCES feeding_plan_version (id),
    animal_id               UUID          NOT NULL REFERENCES animal (id),
    address_id              UUID          NOT NULL REFERENCES address (id),
    scheduled_at            TIMESTAMPTZ   NOT NULL,
    status                  VARCHAR(10)   NOT NULL CHECK (status IN ('DONE', 'PARTIAL', 'NOT_DONE')),
    actual_quantity         NUMERIC(10,3) CHECK (actual_quantity >= 0),
    not_done_reason         VARCHAR(300),
    CONSTRAINT feeding_execution_correction_reason_ck CHECK (previous_version_id IS NULL OR correction_reason IS NOT NULL),
    CONSTRAINT feeding_execution_partial_ck CHECK (status <> 'PARTIAL' OR actual_quantity IS NOT NULL),
    CONSTRAINT feeding_execution_not_done_ck CHECK (status <> 'NOT_DONE' OR not_done_reason IS NOT NULL)
);
-- Idempotência offline (ADR-011): uma marcação original por ocorrência.
CREATE UNIQUE INDEX feeding_execution_slot_uk ON feeding_execution (plan_item_id, scheduled_at) WHERE previous_version_id IS NULL;
CREATE INDEX feeding_execution_animal_ix ON feeding_execution (animal_id, scheduled_at DESC);
CREATE INDEX feeding_execution_address_ix ON feeding_execution (address_id, scheduled_at);
CREATE INDEX feeding_execution_plan_version_ix ON feeding_execution (plan_version_id);
CREATE INDEX feeding_execution_previous_ix ON feeding_execution (previous_version_id);
CREATE INDEX feeding_execution_server_seq_ix ON feeding_execution (server_seq);
CREATE TRIGGER feeding_execution_sync BEFORE INSERT OR UPDATE ON feeding_execution
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER feeding_execution_append_only BEFORE UPDATE OR DELETE ON feeding_execution
    FOR EACH ROW EXECUTE FUNCTION guard_append_only_record();
