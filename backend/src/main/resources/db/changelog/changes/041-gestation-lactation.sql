--liquibase formatted sql

--changeset petlives:041-gestation-lactation-1
-- REV-07 (revisão veterinária): duração máxima presumida da lactação, sem desmame registrado. Depois dela o estado
-- reprodutivo derivado volta a EMPTY. Nulo = sem limite. Os valores entram em 901-seed-catalog-rev.sql (validated=false).
ALTER TABLE gestation_reference ADD COLUMN lactation_max_days INTEGER CHECK (lactation_max_days IS NULL OR lactation_max_days > 0);
