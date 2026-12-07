--liquibase formatted sql

--changeset petlives:040-catalog-1
CREATE TABLE catalog_version (
    id              SMALLINT PRIMARY KEY CHECK (id = 1),
    current_version BIGINT      NOT NULL,
    seed_version    VARCHAR(20),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);
INSERT INTO catalog_version (id, current_version) VALUES (1, 1);

--changeset petlives:040-catalog-2 splitStatements:false
-- Qualquer escrita em catálogo incrementa a versão (por comando, não por linha: o seed não explode o contador).
CREATE OR REPLACE FUNCTION bump_catalog_version() RETURNS trigger AS $$
BEGIN
    UPDATE catalog_version SET current_version = current_version + 1, updated_at = now() WHERE id = 1;
    RETURN NULL;
END;
$$ LANGUAGE plpgsql;

--changeset petlives:040-catalog-3
CREATE TABLE species (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    name                   VARCHAR(80) NOT NULL,
    name_plural            VARCHAR(80),
    scientific_name        VARCHAR(120),
    bcs_scale_code         VARCHAR(60),
    neonate_max_days       INTEGER,
    young_max_days         INTEGER,
    uses_size_class        BOOLEAN     NOT NULL DEFAULT false,
    size_class_rule        JSONB,
    vaccine_alert_lead_days INTEGER,
    bp_alerts_enabled      BOOLEAN     NOT NULL DEFAULT false,
    display_order          INTEGER     NOT NULL DEFAULT 0,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL
);
CREATE UNIQUE INDEX species_code_uk ON species (code);
CREATE INDEX species_server_seq_ix ON species (server_seq);
CREATE TRIGGER species_sync BEFORE INSERT OR UPDATE ON species FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER species_catalog_version AFTER INSERT OR UPDATE OR DELETE ON species FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE breed (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    species_id          UUID          NOT NULL REFERENCES species (id),
    name                VARCHAR(100)  NOT NULL,
    brachycephalic      BOOLEAN       NOT NULL DEFAULT false,
    adult_weight_min_kg NUMERIC(10, 3),
    adult_weight_max_kg NUMERIC(10, 3),
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL
);
CREATE UNIQUE INDEX breed_species_code_uk ON breed (species_id, code);
CREATE INDEX breed_species_ix ON breed (species_id);
CREATE INDEX breed_server_seq_ix ON breed (server_seq);
CREATE TRIGGER breed_sync BEFORE INSERT OR UPDATE ON breed FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER breed_catalog_version AFTER INSERT OR UPDATE OR DELETE ON breed FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE coat_color (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    species_id UUID        NOT NULL REFERENCES species (id),
    name       VARCHAR(80) NOT NULL
);
CREATE UNIQUE INDEX coat_color_species_code_uk ON coat_color (species_id, code);
CREATE INDEX coat_color_server_seq_ix ON coat_color (server_seq);
CREATE TRIGGER coat_color_sync BEFORE INSERT OR UPDATE ON coat_color FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER coat_color_catalog_version AFTER INSERT OR UPDATE OR DELETE ON coat_color FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE vaccine (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    name                  VARCHAR(200) NOT NULL,
    species_id            UUID         NOT NULL REFERENCES species (id),
    core                  BOOLEAN      NOT NULL DEFAULT false,
    generates_schedule    BOOLEAN      NOT NULL DEFAULT true,
    booster_interval_days INTEGER,
    withdrawal_note       VARCHAR(500),
    notes                 TEXT,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL
);
CREATE UNIQUE INDEX vaccine_code_uk ON vaccine (code);
CREATE INDEX vaccine_species_ix ON vaccine (species_id);
CREATE INDEX vaccine_server_seq_ix ON vaccine (server_seq);
CREATE TRIGGER vaccine_sync BEFORE INSERT OR UPDATE ON vaccine FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER vaccine_catalog_version AFTER INSERT OR UPDATE OR DELETE ON vaccine FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE vaccine_dose_protocol (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    vaccine_id                 UUID        NOT NULL REFERENCES vaccine (id),
    dose_number                INTEGER     NOT NULL,
    label                      VARCHAR(80) NOT NULL,
    age_weeks                  INTEGER,
    interval_days_from_previous INTEGER
);
CREATE UNIQUE INDEX vaccine_dose_protocol_code_uk ON vaccine_dose_protocol (code);
CREATE UNIQUE INDEX vaccine_dose_protocol_dose_uk ON vaccine_dose_protocol (vaccine_id, dose_number) WHERE active;
CREATE INDEX vaccine_dose_protocol_server_seq_ix ON vaccine_dose_protocol (server_seq);
CREATE TRIGGER vaccine_dose_protocol_sync BEFORE INSERT OR UPDATE ON vaccine_dose_protocol FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER vaccine_dose_protocol_catalog_version AFTER INSERT OR UPDATE OR DELETE ON vaccine_dose_protocol FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE food (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    name         VARCHAR(150) NOT NULL,
    default_unit VARCHAR(10)  NOT NULL CHECK (default_unit IN ('g', 'kg', 'mL')),
    category     VARCHAR(20) CHECK (category IN ('DRY_FOOD', 'WET_FOOD', 'THERAPEUTIC', 'FORAGE', 'CONCENTRATE', 'SUPPLEMENT', 'OTHER')),
    species_id   UUID REFERENCES species (id)
);
CREATE UNIQUE INDEX food_code_uk ON food (code);
CREATE INDEX food_species_ix ON food (species_id);
CREATE INDEX food_server_seq_ix ON food (server_seq);
CREATE TRIGGER food_sync BEFORE INSERT OR UPDATE ON food FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER food_catalog_version AFTER INSERT OR UPDATE OR DELETE ON food FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE reference_range (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id        UUID          NOT NULL REFERENCES species (id),
    age_group         VARCHAR(8)    NOT NULL CHECK (age_group IN ('NEONATE', 'YOUNG', 'ADULT')),
    size_class        VARCHAR(6)    CHECK (size_class IN ('SMALL', 'MEDIUM', 'LARGE')),
    temperature_route VARCHAR(10)   CHECK (temperature_route IN ('RECTAL', 'CLOACAL')),
    quantity          VARCHAR(30)   NOT NULL,
    min_value         NUMERIC(10, 3),
    max_value         NUMERIC(10, 3),
    unit              VARCHAR(10)   NOT NULL
);
CREATE UNIQUE INDEX reference_range_code_version_uk ON reference_range (code, rule_version);
CREATE UNIQUE INDEX reference_range_code_active_uk ON reference_range (code) WHERE active;
CREATE INDEX reference_range_lookup_ix ON reference_range (species_id, quantity, age_group) WHERE active;
CREATE INDEX reference_range_server_seq_ix ON reference_range (server_seq);
CREATE TRIGGER reference_range_sync BEFORE INSERT OR UPDATE ON reference_range FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER reference_range_catalog_version AFTER INSERT OR UPDATE OR DELETE ON reference_range FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE hard_limit (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id          UUID REFERENCES species (id),
    quantity            VARCHAR(30)   NOT NULL,
    min_value           NUMERIC(10, 3),
    min_exclusive       BOOLEAN       NOT NULL DEFAULT false,
    max_value           NUMERIC(10, 3),
    unit                VARCHAR(10)   NOT NULL,
    suggestion_divisors INTEGER[]     NOT NULL DEFAULT '{10}'
);
CREATE UNIQUE INDEX hard_limit_code_version_uk ON hard_limit (code, rule_version);
CREATE UNIQUE INDEX hard_limit_code_active_uk ON hard_limit (code) WHERE active;
CREATE UNIQUE INDEX hard_limit_species_active_uk ON hard_limit (quantity, species_id) WHERE active AND species_id IS NOT NULL;
CREATE UNIQUE INDEX hard_limit_global_active_uk ON hard_limit (quantity) WHERE active AND species_id IS NULL;
CREATE INDEX hard_limit_server_seq_ix ON hard_limit (server_seq);
CREATE TRIGGER hard_limit_sync BEFORE INSERT OR UPDATE ON hard_limit FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER hard_limit_catalog_version AFTER INSERT OR UPDATE OR DELETE ON hard_limit FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE alert_rule (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    name        VARCHAR(150) NOT NULL,
    type        VARCHAR(10)  NOT NULL CHECK (type IN ('RANGE', 'TREND', 'SCHEDULE')),
    severity    VARCHAR(10)  NOT NULL CHECK (severity IN ('INFO', 'WARNING', 'CRITICAL')),
    species_id  UUID REFERENCES species (id),
    quantity    VARCHAR(30),
    params      JSONB        NOT NULL,
    description VARCHAR(500) NOT NULL
);
CREATE UNIQUE INDEX alert_rule_code_version_uk ON alert_rule (code, rule_version);
CREATE UNIQUE INDEX alert_rule_code_active_uk ON alert_rule (code) WHERE active;
CREATE INDEX alert_rule_species_ix ON alert_rule (species_id);
CREATE INDEX alert_rule_server_seq_ix ON alert_rule (server_seq);
CREATE TRIGGER alert_rule_sync BEFORE INSERT OR UPDATE ON alert_rule FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER alert_rule_catalog_version AFTER INSERT OR UPDATE OR DELETE ON alert_rule FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE bcs_scale (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id   UUID          NOT NULL REFERENCES species (id),
    aptitude     VARCHAR(20),
    name         VARCHAR(120)  NOT NULL,
    min_score    NUMERIC(4, 2) NOT NULL,
    max_score    NUMERIC(4, 2) NOT NULL,
    step         NUMERIC(3, 2) NOT NULL,
    ideal_min    NUMERIC(4, 2) NOT NULL,
    ideal_max    NUMERIC(4, 2) NOT NULL,
    low_warning  NUMERIC(4, 2),
    low_critical NUMERIC(4, 2),
    high_warning NUMERIC(4, 2),
    high_critical NUMERIC(4, 2)
);
CREATE UNIQUE INDEX bcs_scale_code_version_uk ON bcs_scale (code, rule_version);
CREATE UNIQUE INDEX bcs_scale_code_active_uk ON bcs_scale (code) WHERE active;
CREATE UNIQUE INDEX bcs_scale_species_aptitude_uk ON bcs_scale (species_id, COALESCE(aptitude, '')) WHERE active;
CREATE INDEX bcs_scale_server_seq_ix ON bcs_scale (server_seq);
CREATE TRIGGER bcs_scale_sync BEFORE INSERT OR UPDATE ON bcs_scale FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER bcs_scale_catalog_version AFTER INSERT OR UPDATE OR DELETE ON bcs_scale FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE gestation_reference (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id         UUID NOT NULL REFERENCES species (id),
    breed_id           UUID REFERENCES breed (id),
    mean_days          INTEGER NOT NULL,
    min_days           INTEGER,
    max_days           INTEGER,
    alert_days_before  INTEGER,
    overdue_after_days INTEGER,
    postpartum_days    INTEGER,
    notes              VARCHAR(500)
);
CREATE UNIQUE INDEX gestation_reference_code_version_uk ON gestation_reference (code, rule_version);
CREATE UNIQUE INDEX gestation_reference_code_active_uk ON gestation_reference (code) WHERE active;
CREATE UNIQUE INDEX gestation_reference_species_breed_uk ON gestation_reference (species_id, breed_id) WHERE active AND breed_id IS NOT NULL;
CREATE UNIQUE INDEX gestation_reference_species_uk ON gestation_reference (species_id) WHERE active AND breed_id IS NULL;
CREATE INDEX gestation_reference_server_seq_ix ON gestation_reference (server_seq);
CREATE TRIGGER gestation_reference_sync BEFORE INSERT OR UPDATE ON gestation_reference FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER gestation_reference_catalog_version AFTER INSERT OR UPDATE OR DELETE ON gestation_reference FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE body_measurement_type (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    species_id UUID         NOT NULL REFERENCES species (id),
    name       VARCHAR(100) NOT NULL,
    unit       VARCHAR(10)  NOT NULL,
    notes      VARCHAR(300),
    validated  BOOLEAN      NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX body_measurement_type_species_code_uk ON body_measurement_type (species_id, code);
CREATE INDEX body_measurement_type_server_seq_ix ON body_measurement_type (server_seq);
CREATE TRIGGER body_measurement_type_sync BEFORE INSERT OR UPDATE ON body_measurement_type FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER body_measurement_type_catalog_version AFTER INSERT OR UPDATE OR DELETE ON body_measurement_type FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE weight_formula (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id             UUID         NOT NULL REFERENCES species (id),
    expression             VARCHAR(200) NOT NULL,
    unit                   VARCHAR(10)  NOT NULL,
    applicability          VARCHAR(500),
    expected_error_percent NUMERIC(5, 2)
);
CREATE UNIQUE INDEX weight_formula_code_version_uk ON weight_formula (code, rule_version);
CREATE UNIQUE INDEX weight_formula_code_active_uk ON weight_formula (code) WHERE active;
CREATE INDEX weight_formula_server_seq_ix ON weight_formula (server_seq);
CREATE TRIGGER weight_formula_sync BEFORE INSERT OR UPDATE ON weight_formula FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER weight_formula_catalog_version AFTER INSERT OR UPDATE OR DELETE ON weight_formula FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE breed_predisposition (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    breed_id         UUID         NOT NULL REFERENCES breed (id),
    condition        VARCHAR(200) NOT NULL,
    related_quantity VARCHAR(30),
    alert_rule_code  VARCHAR(60)
);
CREATE UNIQUE INDEX breed_predisposition_code_version_uk ON breed_predisposition (code, rule_version);
CREATE UNIQUE INDEX breed_predisposition_code_active_uk ON breed_predisposition (code) WHERE active;
CREATE INDEX breed_predisposition_breed_ix ON breed_predisposition (breed_id);
CREATE INDEX breed_predisposition_server_seq_ix ON breed_predisposition (server_seq);
CREATE TRIGGER breed_predisposition_sync BEFORE INSERT OR UPDATE ON breed_predisposition FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER breed_predisposition_catalog_version AFTER INSERT OR UPDATE OR DELETE ON breed_predisposition FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE anamnesis_template (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    species_id UUID REFERENCES species (id),
    sections   JSONB NOT NULL
);
CREATE UNIQUE INDEX anamnesis_template_code_version_uk ON anamnesis_template (code, rule_version);
CREATE UNIQUE INDEX anamnesis_template_code_active_uk ON anamnesis_template (code) WHERE active;
CREATE INDEX anamnesis_template_server_seq_ix ON anamnesis_template (server_seq);
CREATE TRIGGER anamnesis_template_sync BEFORE INSERT OR UPDATE ON anamnesis_template FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER anamnesis_template_catalog_version AFTER INSERT OR UPDATE OR DELETE ON anamnesis_template FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE environment_checklist_item (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    group_label   VARCHAR(60)  NOT NULL,
    label         VARCHAR(200) NOT NULL,
    critical      BOOLEAN      NOT NULL DEFAULT false,
    display_order INTEGER      NOT NULL,
    validated     BOOLEAN      NOT NULL DEFAULT false
);
CREATE UNIQUE INDEX environment_checklist_item_code_uk ON environment_checklist_item (code);
CREATE INDEX environment_checklist_item_server_seq_ix ON environment_checklist_item (server_seq);
CREATE TRIGGER environment_checklist_item_sync BEFORE INSERT OR UPDATE ON environment_checklist_item FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER environment_checklist_item_catalog_version AFTER INSERT OR UPDATE OR DELETE ON environment_checklist_item FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE dismiss_reason (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    label         VARCHAR(200) NOT NULL,
    requires_note BOOLEAN      NOT NULL DEFAULT false,
    display_order INTEGER      NOT NULL
);
CREATE UNIQUE INDEX dismiss_reason_code_uk ON dismiss_reason (code);
CREATE INDEX dismiss_reason_server_seq_ix ON dismiss_reason (server_seq);
CREATE TRIGGER dismiss_reason_sync BEFORE INSERT OR UPDATE ON dismiss_reason FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER dismiss_reason_catalog_version AFTER INSERT OR UPDATE OR DELETE ON dismiss_reason FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE hydration_reference (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    min_percent NUMERIC(4, 1) NOT NULL,
    max_percent NUMERIC(4, 1),
    signs       VARCHAR(300)  NOT NULL,
    rule        JSONB
);
CREATE UNIQUE INDEX hydration_reference_code_version_uk ON hydration_reference (code, rule_version);
CREATE UNIQUE INDEX hydration_reference_code_active_uk ON hydration_reference (code) WHERE active;
CREATE INDEX hydration_reference_server_seq_ix ON hydration_reference (server_seq);
CREATE TRIGGER hydration_reference_sync BEFORE INSERT OR UPDATE ON hydration_reference FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER hydration_reference_catalog_version AFTER INSERT OR UPDATE OR DELETE ON hydration_reference FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE completeness_field (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    entity     VARCHAR(15)  NOT NULL CHECK (entity IN ('ANIMAL', 'ENCOUNTER', 'ANAMNESIS', 'MEASUREMENT', 'VACCINATION')),
    field_path VARCHAR(100) NOT NULL,
    label      VARCHAR(200) NOT NULL,
    weight     INTEGER      NOT NULL DEFAULT 1
);
CREATE UNIQUE INDEX completeness_field_code_uk ON completeness_field (code);
CREATE INDEX completeness_field_server_seq_ix ON completeness_field (server_seq);
CREATE TRIGGER completeness_field_sync BEFORE INSERT OR UPDATE ON completeness_field FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER completeness_field_catalog_version AFTER INSERT OR UPDATE OR DELETE ON completeness_field FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE clinical_setting (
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
    code          VARCHAR(60) NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT true,
    rule_version  INTEGER     NOT NULL DEFAULT 1,
    retired_at    TIMESTAMPTZ,
    validated     BOOLEAN     NOT NULL DEFAULT false,
    validated_by  UUID REFERENCES app_user (id),
    validated_at  TIMESTAMPTZ,
    source        VARCHAR(300) NOT NULL,
    value       JSONB        NOT NULL,
    description VARCHAR(500)
);
CREATE UNIQUE INDEX clinical_setting_code_version_uk ON clinical_setting (code, rule_version);
CREATE UNIQUE INDEX clinical_setting_code_active_uk ON clinical_setting (code) WHERE active;
CREATE INDEX clinical_setting_server_seq_ix ON clinical_setting (server_seq);
CREATE TRIGGER clinical_setting_sync BEFORE INSERT OR UPDATE ON clinical_setting FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
CREATE TRIGGER clinical_setting_catalog_version AFTER INSERT OR UPDATE OR DELETE ON clinical_setting FOR EACH STATEMENT EXECUTE FUNCTION bump_catalog_version();

CREATE TABLE catalog_suggestion (
    id            UUID PRIMARY KEY,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by    UUID REFERENCES app_user (id),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by    UUID REFERENCES app_user (id),
    source_device VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version       BIGINT       NOT NULL DEFAULT 1,
    deleted_at    TIMESTAMPTZ,
    server_seq    BIGINT       NOT NULL,
    server_txid   XID8         NOT NULL,
    catalog       VARCHAR(30)  NOT NULL CHECK (catalog IN ('SPECIES', 'BREED', 'COAT_COLOR', 'VACCINE', 'FOOD', 'REFERENCE_RANGE', 'HARD_LIMIT', 'ALERT_RULE')),
    target_id     UUID,
    payload       JSONB        NOT NULL,
    justification VARCHAR(1000) NOT NULL,
    status        VARCHAR(10)  NOT NULL CHECK (status IN ('PENDING', 'ACCEPTED', 'REJECTED')),
    reviewed_by   UUID REFERENCES app_user (id),
    reviewed_at   TIMESTAMPTZ,
    review_note   VARCHAR(1000)
);
CREATE INDEX catalog_suggestion_status_ix ON catalog_suggestion (status, created_at);
CREATE INDEX catalog_suggestion_server_seq_ix ON catalog_suggestion (server_seq);
CREATE TRIGGER catalog_suggestion_sync BEFORE INSERT OR UPDATE ON catalog_suggestion
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:040-catalog-4
-- FKs de animal, coat_history e animal_breed_origin para os catálogos (tabelas criadas em 030-registry.sql).
ALTER TABLE animal ADD CONSTRAINT animal_species_fk FOREIGN KEY (species_id) REFERENCES species (id);
ALTER TABLE animal ADD CONSTRAINT animal_breed_fk FOREIGN KEY (breed_id) REFERENCES breed (id);
ALTER TABLE animal ADD CONSTRAINT animal_coat_color_fk FOREIGN KEY (coat_color_id) REFERENCES coat_color (id);
ALTER TABLE coat_history ADD CONSTRAINT coat_history_coat_color_fk FOREIGN KEY (coat_color_id) REFERENCES coat_color (id);
ALTER TABLE animal_breed_origin ADD CONSTRAINT animal_breed_origin_breed_fk FOREIGN KEY (breed_id) REFERENCES breed (id);
CREATE INDEX animal_species_ix ON animal (species_id);
CREATE INDEX animal_breed_ix ON animal (breed_id);
CREATE INDEX animal_coat_color_ix ON animal (coat_color_id);
