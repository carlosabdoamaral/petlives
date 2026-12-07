--liquibase formatted sql

--changeset petlives:015-auth-rate-limit-1
-- Limite de taxa na autenticação (ADR-021). Os contadores por IP e por e-mail leem `login_attempt` (010), que só tinha índice
-- por usuário; e-mail inexistente e IP não têm `user_id`. Sem colunas STD: não sincroniza e não vai para a exportação.
CREATE INDEX login_attempt_email_ix ON login_attempt (email_hash, attempted_at DESC);
CREATE INDEX login_attempt_ip_ix ON login_attempt (ip_hash, attempted_at DESC) WHERE ip_hash IS NOT NULL;

--changeset petlives:015-auth-rate-limit-2
-- Pedidos de recuperação de senha, só hashes (HMAC com o salt): limite por IP e por e-mail sem guardar dado pessoal.
CREATE TABLE forgot_password_request (
    id           BIGSERIAL PRIMARY KEY,
    email_hash   CHAR(64)    NOT NULL,
    ip_hash      CHAR(64),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX forgot_password_request_ip_ix ON forgot_password_request (ip_hash, requested_at DESC) WHERE ip_hash IS NOT NULL;
CREATE INDEX forgot_password_request_email_ix ON forgot_password_request (email_hash, requested_at DESC);
