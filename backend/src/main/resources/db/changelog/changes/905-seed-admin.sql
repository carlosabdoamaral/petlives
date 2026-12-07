--liquibase formatted sql

--changeset petlives:905-seed-admin-1 context:dev
-- SOMENTE DESENVOLVIMENTO (contexto dev): administrador local para entrar no portal e testar a API.
-- Login: admin@petlives.local  |  senha: petlives-dev  (hash BCrypt abaixo). Nunca habilitar o contexto dev em produção.
INSERT INTO app_user (id, source_device, email, name, password_hash, profile, status, password_changed_at)
VALUES ('00000000-0000-7000-8000-000000000001', 'SYSTEM', 'admin@petlives.local', 'Administrador local',
        '$2a$10$Uyty40PmH96s0resxg7XrukmXsXPpaX.HyIJnTrDB.Vbjs/x60IQy', 'ADMIN', 'ACTIVE', now())
ON CONFLICT DO NOTHING;
