--liquibase formatted sql

--changeset petlives:125-timeline-view-1
-- Linha do tempo do animal (ADR-010, modelo-dados §4): UNION ALL das versões vigentes de cada tipo de registro.
-- Versão vigente = não preterida em conflito e sem correção posterior não preterida (modelo-dados §2.2).
-- Colunas do contrato mais `created_at` (o "recebido em" de `TimelineItem.receivedAt`).
-- `coat_history.changed_at` é uma data: vira o início do dia em America/Sao_Paulo (`petlives.timezone`).
CREATE VIEW animal_timeline_v AS
SELECT e.animal_id, 'ENCOUNTER'::text AS kind, e.id AS record_id, e.started_at AS event_at, e.recorded_at,
       e.created_by AS author_id, e.source_device, e.recorded_offline, e.address_id, e.created_at
FROM encounter e
WHERE e.deleted_at IS NULL
UNION ALL
SELECT v.animal_id, 'VACCINATION', v.id, v.event_at, v.recorded_at, v.created_by, v.source_device, v.recorded_offline, v.address_id, v.created_at
FROM vaccination v
WHERE v.deleted_at IS NULL AND v.rejected_by_conflict_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM vaccination c WHERE c.previous_version_id = v.id AND c.rejected_by_conflict_id IS NULL)
UNION ALL
SELECT r.animal_id, 'REPRODUCTIVE_EVENT', r.id, r.event_at, r.recorded_at, r.created_by, r.source_device, r.recorded_offline, r.address_id, r.created_at
FROM reproductive_event r
WHERE r.deleted_at IS NULL AND r.rejected_by_conflict_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM reproductive_event c WHERE c.previous_version_id = r.id AND c.rejected_by_conflict_id IS NULL)
UNION ALL
SELECT x.animal_id, 'FEEDING_EXECUTION', x.id, x.event_at, x.recorded_at, x.created_by, x.source_device, x.recorded_offline, x.address_id, x.created_at
FROM feeding_execution x
WHERE x.deleted_at IS NULL AND x.rejected_by_conflict_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM feeding_execution c WHERE c.previous_version_id = x.id AND c.rejected_by_conflict_id IS NULL)
UNION ALL
SELECT p.animal_id, 'FEEDING_PLAN_VERSION', fv.id, fv.prescribed_at, fv.recorded_at, fv.created_by, fv.source_device, fv.recorded_offline, p.address_id, fv.created_at
FROM feeding_plan_version fv JOIN feeding_plan p ON p.id = fv.plan_id
WHERE fv.deleted_at IS NULL
UNION ALL
SELECT h.animal_id, 'COAT_CHANGE', h.id, (h.changed_at::timestamp AT TIME ZONE 'America/Sao_Paulo'), h.created_at, h.created_by, h.source_device, false,
       an.address_id, h.created_at
FROM coat_history h JOIN animal an ON an.id = h.animal_id
WHERE h.deleted_at IS NULL;
