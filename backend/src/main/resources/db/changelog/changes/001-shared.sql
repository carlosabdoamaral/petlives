--liquibase formatted sql

--changeset petlives:001-shared-1
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE SEQUENCE global_server_seq AS BIGINT START WITH 1 INCREMENT BY 1;

--changeset petlives:001-shared-2 splitStatements:false
-- Gatilho comum das tabelas sincronizáveis (modelo-dados §2.1). A aplicação nunca grava
-- server_seq, server_txid nem version; o UPDATE incrementa a versão (lock otimista e baseVersion).
CREATE OR REPLACE FUNCTION set_sync_columns() RETURNS trigger AS $$
BEGIN
    NEW.server_seq := nextval('global_server_seq');
    NEW.server_txid := pg_current_xact_id();
    NEW.updated_at := now();
    IF TG_OP = 'UPDATE' THEN
        NEW.version := OLD.version + 1;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;
