--liquibase formatted sql

-- Novas versões do catálogo clínico (revisão veterinária: docs/revisao-veterinaria.md e REV-01..18 em docs/decisoes-veterinarias.md).
-- Nunca edita o 900: cada linha afetada é aposentada (active=false, retired_at) e ganha uma nova versão (rule_version + 1),
-- com validated=false e a fonte citando o REV-xx. Todas são provisórias, pendentes da validação da Duda.

--changeset petlives:901-seed-catalog-rev-1
-- REV-04: a sugestão do limite rígido de peso testa ÷10, ÷100 e ÷1000 (só sugere com pesagem anterior; ver HardLimitRules).
UPDATE hard_limit SET active = false, retired_at = now() WHERE active AND quantity = 'WEIGHT' AND code LIKE 'HL-WEIGHT-%';
INSERT INTO hard_limit (id, source_device, code, active, rule_version, species_id, quantity, min_value, min_exclusive, max_value, unit, suggestion_divisors, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', o.code, true, o.rule_version + 1, o.species_id, o.quantity, o.min_value, o.min_exclusive, o.max_value, o.unit,
       '{10,100,1000}', false, 'REV-04 (revisão veterinária): divisores 10, 100 e 1000 para peso; decisão PetLives — valor provisório; validar com a Duda'
FROM hard_limit o
WHERE o.quantity = 'WEIGHT' AND o.code LIKE 'HL-WEIGHT-%' AND o.retired_at IS NOT NULL
  AND o.rule_version = (SELECT max(x.rule_version) FROM hard_limit x WHERE x.code = o.code);

--changeset petlives:901-seed-catalog-rev-2
-- REV-06: perda de peso no periparto (cão e gato 30 dias, coelho 14 dias), a partir de parto ou aborto.
UPDATE alert_rule SET active = false, retired_at = now() WHERE active AND code IN ('PESO-CAN-01', 'PESO-CAN-02', 'PESO-FEL-01', 'PESO-FEL-02', 'PESO-COE-01', 'PESO-COE-02');
INSERT INTO alert_rule (id, source_device, code, active, rule_version, name, type, severity, species_id, quantity, params, description, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', o.code, true, o.rule_version + 1, o.name, o.type, o.severity, o.species_id, o.quantity,
       o.params || CASE WHEN o.code LIKE 'PESO-COE-%' THEN CAST('{"excludeDaysAfterParturition": 14}' AS jsonb) ELSE CAST('{"excludeDaysAfterParturition": 30}' AS jsonb) END,
       o.description, false,
       'REV-06 (revisão veterinária): exclusão após parto ou aborto; Johnston, Root Kustritz & Olson, Canine and Feline Theriogenology; WSAVA — provisório; validar com a Duda'
FROM alert_rule o
WHERE o.code IN ('PESO-CAN-01', 'PESO-CAN-02', 'PESO-FEL-01', 'PESO-FEL-02', 'PESO-COE-01', 'PESO-COE-02') AND o.retired_at IS NOT NULL
  AND o.rule_version = (SELECT max(x.rule_version) FROM alert_rule x WHERE x.code = o.code);

--changeset petlives:901-seed-catalog-rev-3
-- REV-12: FC-EQU-02 rebaixa para WARNING no contexto POST_EXERCISE. REV-11: a composta COLICA-EQU-01 substitui a FC-EQU-02 do mesmo atendimento.
UPDATE alert_rule SET active = false, retired_at = now() WHERE active AND code IN ('FC-EQU-02', 'COLICA-EQU-01');
INSERT INTO alert_rule (id, source_device, code, active, rule_version, name, type, severity, species_id, quantity, params, description, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', o.code, true, o.rule_version + 1, o.name, o.type, o.severity, o.species_id, o.quantity,
       CASE o.code
           WHEN 'FC-EQU-02' THEN o.params || CAST('{"downgradeToOnContext": {"severity": "WARNING", "contexts": ["POST_EXERCISE"]}}' AS jsonb)
           ELSE o.params || CAST('{"supersedes": ["FC-EQU-02"]}' AS jsonb)
       END,
       o.description, false,
       CASE o.code
           WHEN 'FC-EQU-02' THEN 'REV-12 (revisão veterinária): rebaixa para WARNING pós-exercício; Reed, Bayly & Sellon — provisório; validar com a Duda'
           ELSE 'REV-11 (revisão veterinária): substitui a FC-EQU-02 no mesmo atendimento; VET-08 — provisório; validar com a Duda'
       END
FROM alert_rule o
WHERE o.code IN ('FC-EQU-02', 'COLICA-EQU-01') AND o.retired_at IS NOT NULL
  AND o.rule_version = (SELECT max(x.rule_version) FROM alert_rule x WHERE x.code = o.code);

--changeset petlives:901-seed-catalog-rev-4
-- REV-13: pressão arterial só para adulto e filhote; com menos de `recommendedReadings` (3) leituras válidas, após descartar a 1ª, o alerta
-- dispara do mesmo jeito e o resumo informa "(n leituras)" (só texto, não é critério de disparo).
UPDATE alert_rule SET active = false, retired_at = now() WHERE active AND (code LIKE 'PA-CAN-0_' OR code LIKE 'PA-FEL-0_');
INSERT INTO alert_rule (id, source_device, code, active, rule_version, name, type, severity, species_id, quantity, params, description, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', o.code, true, o.rule_version + 1, o.name, o.type, o.severity, o.species_id, o.quantity,
       o.params || CAST('{"ageGroups": ["ADULT", "YOUNG"], "recommendedReadings": 3}' AS jsonb),
       o.description, false,
       'REV-13 (revisão veterinária): só adulto e filhote, mínimo de 3 leituras; ACVIM 2018 (Acierno et al.) — provisório; validar com a Duda'
FROM alert_rule o
WHERE (o.code LIKE 'PA-CAN-0_' OR o.code LIKE 'PA-FEL-0_') AND o.retired_at IS NOT NULL
  AND o.rule_version = (SELECT max(x.rule_version) FROM alert_rule x WHERE x.code = o.code);

--changeset petlives:901-seed-catalog-rev-5
-- REV-11: o alerta do estágio seguinte resolve o anterior (`supersedes`): VAC-AGENDA-02 sobre a 01, a 03 sobre a 02, PLANO-EXEC-02 sobre a 01.
UPDATE alert_rule SET active = false, retired_at = now() WHERE active AND code IN ('VAC-AGENDA-02', 'VAC-AGENDA-03', 'PLANO-EXEC-02');
INSERT INTO alert_rule (id, source_device, code, active, rule_version, name, type, severity, species_id, quantity, params, description, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', o.code, true, o.rule_version + 1, o.name, o.type, o.severity, o.species_id, o.quantity,
       o.params || CASE o.code
           WHEN 'VAC-AGENDA-02' THEN CAST('{"supersedes": ["VAC-AGENDA-01"]}' AS jsonb)
           WHEN 'VAC-AGENDA-03' THEN CAST('{"supersedes": ["VAC-AGENDA-02"]}' AS jsonb)
           ELSE CAST('{"supersedes": ["PLANO-EXEC-01"]}' AS jsonb)
       END,
       o.description, false,
       'REV-11 (revisão veterinária): substituição entre estágios; VET-15 e VET-19 — provisório; validar com a Duda'
FROM alert_rule o
WHERE o.code IN ('VAC-AGENDA-02', 'VAC-AGENDA-03', 'PLANO-EXEC-02') AND o.retired_at IS NOT NULL
  AND o.rule_version = (SELECT max(x.rule_version) FROM alert_rule x WHERE x.code = o.code);

--changeset petlives:901-seed-catalog-rev-6
-- REV-07: puerpério (postpartum_days) e duração máxima presumida da lactação (lactation_max_days) por espécie.
UPDATE gestation_reference g SET active = false, retired_at = now()
FROM species s
WHERE s.id = g.species_id AND g.active AND s.code IN ('BOVINE', 'EQUINE', 'OVINE', 'CAPRINE', 'SWINE', 'DOG', 'CAT', 'RABBIT');
INSERT INTO gestation_reference (id, source_device, code, active, rule_version, species_id, breed_id, mean_days, min_days, max_days, alert_days_before,
                                 overdue_after_days, postpartum_days, lactation_max_days, notes, validated, source)
SELECT gen_random_uuid(), 'SYSTEM', g.code, true, g.rule_version + 1, g.species_id, g.breed_id, g.mean_days, g.min_days, g.max_days, g.alert_days_before,
       g.overdue_after_days, v.postpartum_days, v.lactation_max_days, g.notes, false,
       'REV-07 (revisão veterinária): puerpério e lactação presumida; Noakes, Arthur''s Veterinary Reproduction; Pugh & Baird; Johnston — provisório; validar com a Duda'
FROM gestation_reference g
JOIN species s ON s.id = g.species_id
JOIN (VALUES ('BOVINE', 45, 300), ('EQUINE', 30, 180), ('OVINE', 30, 90), ('CAPRINE', 30, 120), ('SWINE', 21, 28), ('DOG', 21, 56), ('CAT', 21, 56), ('RABBIT', 7, 42))
     AS v (species_code, postpartum_days, lactation_max_days) ON v.species_code = s.code
WHERE g.retired_at IS NOT NULL AND g.rule_version = (SELECT max(x.rule_version) FROM gestation_reference x WHERE x.code = g.code);

--changeset petlives:901-seed-catalog-rev-7
-- REV-07: espécies em que a lactação depende de cria viva (parto sem crias vivas vira EMPTY depois do puerpério). Ruminantes seguem lactantes (ordenha).
INSERT INTO clinical_setting (id, source_device, code, active, rule_version, value, description, validated, source)
VALUES (gen_random_uuid(), 'SYSTEM', 'LACTATION_REQUIRES_OFFSPRING', true, 1,
        CAST('{"speciesCodes": ["DOG", "CAT", "RABBIT", "SWINE", "EQUINE"]}' AS jsonb),
        'Espécies em que a lactação depende de cria viva; sem crias vivas o estado volta a EMPTY depois do puerpério.', false,
        'REV-07 (revisão veterinária): Noakes, Arthur''s Veterinary Reproduction; Pugh & Baird; Johnston — provisório; validar com a Duda')
ON CONFLICT DO NOTHING;
