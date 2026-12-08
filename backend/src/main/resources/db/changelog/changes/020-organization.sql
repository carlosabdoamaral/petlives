--liquibase formatted sql

--changeset petlives:020-organization-1
CREATE TABLE company (
    id              UUID PRIMARY KEY,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by      UUID REFERENCES app_user (id),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by      UUID REFERENCES app_user (id),
    source_device   VARCHAR(20)  NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    version         BIGINT       NOT NULL DEFAULT 1,
    deleted_at      TIMESTAMPTZ,
    server_seq      BIGINT       NOT NULL,
    server_txid     XID8         NOT NULL,
    field_versions  JSONB        NOT NULL DEFAULT '{}',
    legal_name      VARCHAR(200) NOT NULL,
    trade_name      VARCHAR(200),
    document_type   VARCHAR(5)   CHECK (document_type IN ('CNPJ', 'CPF', 'OTHER')),
    document_number VARCHAR(30),
    contact_email   VARCHAR(254),
    contact_phone   VARCHAR(30),
    status          VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE UNIQUE INDEX company_document_uk ON company (document_type, document_number)
    WHERE document_number IS NOT NULL AND deleted_at IS NULL;
CREATE INDEX company_server_seq_ix ON company (server_seq);
CREATE TRIGGER company_sync BEFORE INSERT OR UPDATE ON company
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

CREATE TABLE address (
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
    type           VARCHAR(20)  NOT NULL CHECK (type IN ('FARM', 'PRODUCTION_UNIT', 'LABORATORY', 'CLINIC', 'STUD_FARM', 'OTHER')),
    street         VARCHAR(200),
    number         VARCHAR(20),
    complement     VARCHAR(100),
    district       VARCHAR(100),
    city           VARCHAR(100) NOT NULL,
    state          VARCHAR(3)   NOT NULL,
    country        CHAR(2)      NOT NULL DEFAULT 'BR',
    postal_code    VARCHAR(10),
    latitude       NUMERIC(9, 6),
    longitude      NUMERIC(9, 6),
    status         VARCHAR(10)  NOT NULL CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX address_company_ix ON address (company_id);
CREATE INDEX address_server_seq_ix ON address (server_seq);
CREATE TRIGGER address_sync BEFORE INSERT OR UPDATE ON address
    FOR EACH ROW EXECUTE FUNCTION set_sync_columns();

--changeset petlives:020-organization-2
ALTER TABLE user_company_link ADD CONSTRAINT user_company_link_company_fk FOREIGN KEY (company_id) REFERENCES company (id);
ALTER TABLE user_address_link ADD CONSTRAINT user_address_link_address_fk FOREIGN KEY (address_id) REFERENCES address (id);
