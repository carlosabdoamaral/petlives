---
name: vet-clinical-rules
description: Regras clínicas do PetLives: limites rígidos, faixas de referência por espécie, alertas, ECC, hidratação, vacinação, gestação. Usar ao implementar validação, motor de alertas ou telas clínicas.
version: 1.0.0
---
# Regras clínicas

Fonte dos valores: `docs/requisitos.md` §4 e `docs/decisoes-veterinarias.md`. NUNCA fixar valor clínico no código: tudo vem das tabelas `reference_range`, `hard_limit`, `alert_rule`, `bcs_scale`, `vaccine_protocol`, `gestation_reference`, com `validated` e `source`.

## Validação em dois níveis
1. Limite rígido (`hard_limit`): valor fisicamente impossível → bloqueia com 422 e mensagem com a faixa aceita e sugestão (ex.: 398 → "Você quis dizer 39,8 °C?" quando dividir por 10 cai na faixa).
2. Faixa de referência (`reference_range` por espécie, faixa etária, grandeza): fora da faixa → cria alerta, nunca bloqueia.

## Motor de alertas
- Severidades: INFO, WARNING, CRITICAL. Estados: OPEN → ACKNOWLEDGED → RESOLVED, ou DISMISSED (motivo obrigatório). Nunca apagado.
- Tipos: faixa (na gravação), tendência (perda de peso X% em Y dias, após gravação/sync), agenda (vacina a vencer/atrasada, parto previsto, execução de plano pendente; job agendado).
- Todo alerta grava `rule_id` e `rule_version`. Código de regra legível (ex.: TEMP-CAN-01, FC-EQU-02, PESO-VAR-03, VAC-AGENDA-07).

## Cálculos de apoio (informativos, nunca prescrição)
- Hidratação: sugestão de % pelos sinais; déficit (mL) = peso kg × % × 10.
- Peso equino estimado = perímetro torácico² × comprimento ÷ 11.900 (provisório).
- Contagem FC/FR: contagem × (60 / segundos).
- Previsão de parto = data de cobertura + gestação média da espécie.
- Pressão: média das leituras descartando a primeira.

## Aviso
Valores com `validated=false` aparecem marcados como "pendente de validação veterinária" no admin.
