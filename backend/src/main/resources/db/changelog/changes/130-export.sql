--liquibase formatted sql

--changeset petlives:130-export-1
-- Execuções da exportação incremental pseudonimizada (RF-B09, ADR-007). Sem colunas STD: não sincroniza.
CREATE TABLE data_export_run (
    id              UUID PRIMARY KEY,
    trigger         VARCHAR(10)   NOT NULL CHECK (trigger IN ('SCHEDULED', 'MANUAL')),
    triggered_by    UUID REFERENCES app_user (id),
    status          VARCHAR(10)   NOT NULL CHECK (status IN ('RUNNING', 'SUCCEEDED', 'FAILED')),
    from_server_seq BIGINT        NOT NULL,
    to_server_seq   BIGINT,
    started_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    row_counts      JSONB,
    files           JSONB,
    error_message   VARCHAR(2000)
);
-- Uma execução por vez.
CREATE UNIQUE INDEX data_export_run_running_uk ON data_export_run (status) WHERE status = 'RUNNING';
CREATE INDEX data_export_run_started_ix ON data_export_run (started_at DESC);
CREATE INDEX data_export_run_status_ix ON data_export_run (status, to_server_seq);
