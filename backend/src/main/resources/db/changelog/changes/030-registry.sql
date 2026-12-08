--liquibase formatted sql

--changeset petlives:030-registry-1
CREATE TABLE tutor (
    id             UUID PRIMARY KEY,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by     UUID REFERENCES app_user (id),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by     UUID REFERENCES app_user (id),
    source_device  VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version        BIGINT       NOT NULL DEFAULT 1,
    deleted_at     TIMESTAMPTZ,
    server_seq     BIGINT       NOT NULL,
    server_txid    XID8         NOT NULL,
    field_versions JSONB        NOT NULL DEFAULT '{}',
    company_id     UUID         NOT NULL REFERENCES company (id),
    name           VARCHAR(150) NOT NULL,
    phone          VARCHAR(30),
    email          VARCHAR(254),
    anonymized_at  TIMESTAMPTZ,
    anonymized_by  UUID REFERENCES app_user (id)
);
CREATE INDEX tutor_company_ix ON tutor (company_id);
CREATE INDEX tutor_name_trgm_ix ON tutor USING gin (lower(name) gin_trgm_ops);
CREATE INDEX tutor_server_seq_ix ON tutor (server_seq);
CREATE TRIGGER tutor_sync BEFORE INSERT OR UPDATE ON tutor
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

ALTER TABLE app_user ADD CONSTRAINT app_user_tutor_fk FOREIGN KEY (tutor_id) REFERENCES tutor (id);

--changeset petlives:030-registry-2
-- FKs de species_id, breed_id e coat_color_id entram em 040-catalog.sql; birth_event_id entra em 070-reproduction.sql.
CREATE TABLE animal (
    id                       UUID PRIMARY KEY,
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by               UUID REFERENCES app_user (id),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by               UUID REFERENCES app_user (id),
    source_device            VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version                  BIGINT       NOT NULL DEFAULT 1,
    deleted_at               TIMESTAMPTZ,
    server_seq               BIGINT       NOT NULL,
    server_txid              XID8         NOT NULL,
    field_versions           JSONB        NOT NULL DEFAULT '{}',
    name                     VARCHAR(100) NOT NULL,
    species_id               UUID         NOT NULL,
    breed_kind               VARCHAR(12)  NOT NULL CHECK (breed_kind IN ('DEFINED', 'UNDEFINED', 'CROSSBREED')),
    breed_id                 UUID,
    sex                      VARCHAR(8)   NOT NULL CHECK (sex IN ('MALE', 'FEMALE', 'UNKNOWN')),
    birth_date               DATE,
    birth_date_estimated     BOOLEAN      NOT NULL DEFAULT false,
    coat_color_id            UUID,
    coat_pattern             VARCHAR(100),
    hair_type                VARCHAR(50),
    markings_description     TEXT,
    tutor_id                 UUID REFERENCES tutor (id),
    address_id               UUID         NOT NULL REFERENCES address (id),
    mother_id                UUID REFERENCES animal (id),
    father_id                UUID REFERENCES animal (id),
    mother_external_name     VARCHAR(100),
    mother_external_registry VARCHAR(60),
    father_external_name     VARCHAR(100),
    father_external_registry VARCHAR(60),
    birth_event_id           UUID,
    status                   VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE', 'DECEASED')),
    validated_by             UUID REFERENCES app_user (id),
    validated_at             TIMESTAMPTZ,
    CONSTRAINT animal_mother_ck CHECK (mother_id IS NULL OR mother_external_name IS NULL),
    CONSTRAINT animal_father_ck CHECK (father_id IS NULL OR father_external_name IS NULL),
    CONSTRAINT animal_self_parent_ck CHECK ((mother_id IS NULL OR mother_id <> id) AND (father_id IS NULL OR father_id <> id))
);
CREATE INDEX animal_address_species_ix ON animal (address_id, species_id) WHERE deleted_at IS NULL;
CREATE INDEX animal_tutor_ix ON animal (tutor_id);
CREATE INDEX animal_mother_ix ON animal (mother_id);
CREATE INDEX animal_father_ix ON animal (father_id);
CREATE INDEX animal_name_trgm_ix ON animal USING gin (lower(name) gin_trgm_ops);
CREATE INDEX animal_server_seq_ix ON animal (server_seq);
CREATE TRIGGER animal_sync BEFORE INSERT OR UPDATE ON animal
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:030-registry-3
CREATE TABLE animal_identifier (
    id             UUID PRIMARY KEY,
    created_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    created_by     UUID REFERENCES app_user (id),
    updated_at     TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by     UUID REFERENCES app_user (id),
    source_device  VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version        BIGINT      NOT NULL DEFAULT 1,
    deleted_at     TIMESTAMPTZ,
    server_seq     BIGINT      NOT NULL,
    server_txid    XID8        NOT NULL,
    animal_id      UUID        NOT NULL REFERENCES animal (id),
    type           VARCHAR(20) NOT NULL CHECK (type IN ('MICROCHIP', 'EAR_TAG', 'TATTOO', 'PEDIGREE_REGISTRY', 'SISBOV', 'NAME', 'OTHER')),
    value          VARCHAR(60) NOT NULL,
    applied_at     DATE,
    status         VARCHAR(10) NOT NULL CHECK (status IN ('ACTIVE', 'LOST', 'REPLACED')),
    replaced_by_id UUID REFERENCES animal_identifier (id)
);
-- Um microchip ou SISBOV nunca é reutilizado, nem com status LOST/REPLACED.
CREATE UNIQUE INDEX animal_identifier_unique_uk ON animal_identifier (type, value)
    WHERE type IN ('MICROCHIP', 'SISBOV') AND deleted_at IS NULL;
CREATE INDEX animal_identifier_animal_ix ON animal_identifier (animal_id);
CREATE INDEX animal_identifier_value_ix ON animal_identifier (value);
CREATE INDEX animal_identifier_server_seq_ix ON animal_identifier (server_seq);
CREATE TRIGGER animal_identifier_sync BEFORE INSERT OR UPDATE ON animal_identifier
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:030-registry-4
-- coat_color_id ganha a FK em 040-catalog.sql.
CREATE TABLE coat_history (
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
    animal_id            UUID         NOT NULL REFERENCES animal (id),
    coat_color_id        UUID,
    coat_pattern         VARCHAR(100),
    hair_type            VARCHAR(50),
    markings_description TEXT,
    changed_at           DATE         NOT NULL,
    note                 VARCHAR(500)
);
CREATE INDEX coat_history_animal_ix ON coat_history (animal_id, changed_at DESC);
CREATE INDEX coat_history_server_seq_ix ON coat_history (server_seq);
CREATE TRIGGER coat_history_sync BEFORE INSERT OR UPDATE ON coat_history
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

CREATE TABLE animal_breed_origin (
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
    animal_id     UUID        NOT NULL REFERENCES animal (id),
    breed_id      UUID        NOT NULL
);
CREATE UNIQUE INDEX animal_breed_origin_uk ON animal_breed_origin (animal_id, breed_id) WHERE deleted_at IS NULL;
CREATE INDEX animal_breed_origin_breed_ix ON animal_breed_origin (breed_id);
CREATE INDEX animal_breed_origin_server_seq_ix ON animal_breed_origin (server_seq);
CREATE TRIGGER animal_breed_origin_sync BEFORE INSERT OR UPDATE ON animal_breed_origin
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();
