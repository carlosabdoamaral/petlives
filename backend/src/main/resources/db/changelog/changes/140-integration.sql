--liquibase formatted sql

--changeset petlives:140-integration-1
-- Chaves estrangeiras que só puderam nascer depois do merge dos módulos (ADR-020, item 3).
-- alert -> tabelas de saúde, reprodução, nutrição e ambiente.
ALTER TABLE alert ADD CONSTRAINT alert_vaccination_fk FOREIGN KEY (vaccination_id) REFERENCES vaccination (id);
ALTER TABLE alert ADD CONSTRAINT alert_reproductive_event_fk FOREIGN KEY (reproductive_event_id) REFERENCES reproductive_event (id);
ALTER TABLE alert ADD CONSTRAINT alert_feeding_plan_item_fk FOREIGN KEY (feeding_plan_item_id) REFERENCES feeding_plan_item (id);
ALTER TABLE alert ADD CONSTRAINT alert_environment_assessment_fk FOREIGN KEY (environment_assessment_id) REFERENCES environment_assessment (id);
CREATE INDEX alert_vaccination_ix ON alert (vaccination_id) WHERE vaccination_id IS NOT NULL;
CREATE INDEX alert_reproductive_event_ix ON alert (reproductive_event_id) WHERE reproductive_event_id IS NOT NULL;
CREATE INDEX alert_feeding_plan_item_ix ON alert (feeding_plan_item_id) WHERE feeding_plan_item_id IS NOT NULL;
CREATE INDEX alert_environment_assessment_ix ON alert (environment_assessment_id) WHERE environment_assessment_id IS NOT NULL;

--changeset petlives:140-integration-2
-- Versão preterida na resolução de correção divergente (modelo-dados §2.2): aponta para sync_conflict (110).
ALTER TABLE measurement ADD CONSTRAINT measurement_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
ALTER TABLE anamnesis ADD CONSTRAINT anamnesis_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
ALTER TABLE vaccination ADD CONSTRAINT vaccination_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
ALTER TABLE reproductive_event ADD CONSTRAINT reproductive_event_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
ALTER TABLE feeding_execution ADD CONSTRAINT feeding_execution_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
ALTER TABLE environment_assessment ADD CONSTRAINT environment_assessment_rejected_conflict_fk FOREIGN KEY (rejected_by_conflict_id) REFERENCES sync_conflict (id);
CREATE INDEX measurement_rejected_conflict_ix ON measurement (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
CREATE INDEX anamnesis_rejected_conflict_ix ON anamnesis (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
CREATE INDEX vaccination_rejected_conflict_ix ON vaccination (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
CREATE INDEX reproductive_event_rejected_conflict_ix ON reproductive_event (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
CREATE INDEX feeding_execution_rejected_conflict_ix ON feeding_execution (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
CREATE INDEX environment_assessment_rejected_conflict_ix ON environment_assessment (rejected_by_conflict_id) WHERE rejected_by_conflict_id IS NOT NULL;
