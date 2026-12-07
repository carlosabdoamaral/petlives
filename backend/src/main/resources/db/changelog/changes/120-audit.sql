--liquibase formatted sql

--changeset petlives:120-audit-1
CREATE TABLE audit_log (
    id             BIGSERIAL PRIMARY KEY,
    occurred_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    actor_user_id  UUID,
    actor_profile  VARCHAR(10),
    source_device  VARCHAR(20) NOT NULL CHECK (source_device IN ('APP_ANDROID', 'APP_IOS', 'WEB_PORTAL', 'TUTOR_PORTAL', 'SYSTEM')),
    device_id      VARCHAR(64),
    correlation_id VARCHAR(64),
    action         VARCHAR(20) NOT NULL CHECK (action IN ('CREATE', 'UPDATE', 'DELETE', 'CORRECT', 'STATE_CHANGE', 'LOGIN', 'LOGIN_FAILED', 'LOGOUT',
                                                           'PASSWORD_RESET', 'CONFLICT_RESOLVE', 'EXPORT', 'ANONYMIZE', 'VALIDATE')),
    entity         VARCHAR(40),
    entity_id      UUID,
    address_id     UUID,
    changes        JSONB,
    metadata       JSONB
);
CREATE INDEX audit_log_entity_ix ON audit_log (entity, entity_id, occurred_at DESC);
CREATE INDEX audit_log_actor_ix ON audit_log (actor_user_id, occurred_at DESC);
CREATE INDEX audit_log_occurred_ix ON audit_log (occurred_at DESC);
CREATE INDEX audit_log_action_ix ON audit_log (action);

-- Append-only absoluto: o usuário da aplicação só insere e consulta.
REVOKE UPDATE, DELETE ON audit_log FROM CURRENT_USER;

-- A visão animal_timeline_v (ADR-010) fica em 125-timeline-view.sql, escrita pelo módulo clínico
-- depois que as tabelas clínicas existirem. Este arquivo cria só audit_log.
