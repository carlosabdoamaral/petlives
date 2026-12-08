--liquibase formatted sql

--changeset petlives:121-audit-address-ix-1
-- Filtro por endereço da consulta de auditoria (L1).
CREATE INDEX audit_log_address_ix ON audit_log (address_id, occurred_at DESC) WHERE address_id IS NOT NULL;
