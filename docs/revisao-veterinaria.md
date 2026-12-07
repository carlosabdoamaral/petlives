# Revisão veterinária da implementação clínica

Revisão feita pelo especialista veterinário do projeto sobre `develop` em `136e7ed`. Ela confere se o código aplica as decisões provisórias de `docs/decisoes-veterinarias.md` e da semente `docs/semente-clinica.json`. Nenhum código foi alterado.

As decisões novas, que cobrem lacunas que o desenvolvimento preencheu por conta própria ou revisam decisões minhas, estão em `docs/decisoes-veterinarias.md`, seção "Decisões da revisão de implementação" (REV-01 a REV-18). Todas são provisórias e dependem da validação da Duda.

**Escala de severidade:**
- **Risco clínico alto:** pode esconder um valor perigoso ou gravar no prontuário imutável um achado que não foi observado.
- **Risco clínico médio:** gera alerta falso relevante, deixa alerta falso aberto ou contradiz uma decisão veterinária.
- **Risco clínico baixo:** inconsistência sem efeito clínico direto.
- **Texto:** terminologia ou redação.

**Resumo:** 2 altos, 10 médios, 9 baixos e 7 de texto.

---

## Riscos clínicos altos

### R-01 · FC e FR subestimadas quando "Usar valor" é tocado antes do fim da janela

- **Severidade:** risco clínico alto.
- **Onde:**
  - `frontend/src/utils/contagem.ts:21-22` (`projetarContagem`);
  - `frontend/src/components/atendimento/ContadorBatidas.vue:126`.
- **O que está errado:** o valor é sempre `toques × 60 / janela`, mesmo que a janela não tenha terminado.
  - Exemplo: 6 batidas em 7 s numa janela de 15 s viram 6 × 4 = 24 bpm, quando o correto é 6 × 60 / 7 ≈ 51 bpm. O texto "(parcial)" não corrige o número gravado.
  - Um equino com 72 bpm contado por 8 s sai como cerca de 40 bpm. Assim a FC-EQU-02 (CRITICAL, cólica) e a FC-REF-01 nunca disparam.
  - O detalhe `countSeconds` sai como a janela inteira, e não como o tempo que foi realmente contado.
- **Comportamento correto:** seguir a skill `vet-clinical-rules`, ou seja, contagem × (60 / segundos efetivamente contados).
  - Com a janela incompleta, usar o tempo decorrido e gravar esse tempo em `countSeconds`.
  - Abaixo de 10 s, bloquear "Usar valor".
  - Para FR, oferecer janela de 60 s. Em grandes animais a FR é baixa (8–16 mpm), e 15 s × 4 tem erro de ±4 mpm.
  - Ver REV-01.
- **Validação da Duda:** não para a fórmula, que já é regra. Sim para as janelas padrão (REV-01).

### R-02 · A hidratação grava sinais não observados, inclusive um TPC que não foi medido

- **Severidade:** risco clínico alto (integridade do prontuário).
- **Onde:**
  - `frontend/src/utils/afericao.ts:221-228` (`sinaisPadraoDaFaixa`);
  - `frontend/src/components/atendimento/SeletorHidratacao.vue:122` e `:147`.
- **O que está errado:** o fluxo está invertido em relação ao VET-25.
  - O veterinário escolhe o nível ("Normal", "Leve"…) e a tela preenche turgor, mucosas e enoftalmia a partir da regra da faixa. Esses valores são gravados em `details` como se tivessem sido observados.
  - Na faixa < 5%, a função ainda cria `crtSeconds: 2`, copiado de `crtMaxSeconds`. A tela não tem campo de TPC, então o veterinário não vê nem corrige esse valor.
  - Esse TPC fictício alimenta a grandeza CRT do motor de alertas. Como a regra composta COLICA-EQU-01 usa o TPC vigente mais recente do atendimento, um "2 s" inventado depois de um TPC real de 3,5 s pode impedir o disparo do alerta de cólica.
- **Comportamento correto (VET-25):** o veterinário marca os sinais que observou, e o sistema sugere a faixa (`suggestedPercent`/`hydrationReferenceCode`, que o backend já calcula). O veterinário confirma ou troca o percentual.
  - Nenhum sinal deve ter valor padrão; vale "não avaliado".
  - O TPC só entra se foi medido, em campo próprio e opcional.
  - Ver REV-02.
- **Validação da Duda:** não. É a aplicação do VET-25.

---

## Riscos clínicos médios

### R-03 · Cada toque no seletor de hidratação cria uma aferição imutável

- **Severidade:** risco clínico médio.
- **Onde:** `frontend/src/views/atendimentos/NovoAtendimentoView.vue:681-699`, chamado a cada `escolher` do `SeletorHidratacao`: nível, faixa e cada sinal.
- **O que está errado:** escolher "Leve" e depois ajustar dois sinais grava três aferições HYDRATION, cada uma com novo `uuidV7`.
  - Um toque errado em "Intensa" deixa no histórico uma aferição de 11% e um alerta HIDR-02 CRITICAL aberto.
  - O ECC tem espera de 700 ms; a hidratação não tem nenhuma.
- **Comportamento correto:** uma aferição por avaliação, gravada só quando o veterinário confirma (botão "Registrar hidratação"). Mudança depois disso é correção, com motivo.
- **Validação da Duda:** não.

### R-04 · A sugestão do limite rígido arredonda para 1 casa e só divide por 10

- **Severidade:** risco clínico médio.
- **Onde:**
  - `backend/src/main/kotlin/com/carlosamaral/petlives/clinical/domain/ClinicalRules.kt:107-114`;
  - `suggestion_divisors` com padrão `{10}` em `040-catalog.sql:246`.
- **O que está errado:**
  - Ave pesada como 4,5 kg (erro de vírgula) recebe a sugestão "0,5 kg" em vez de 0,45 kg, um erro de 11%. Se o veterinário aceita, a tendência de peso (PESO-AVE, janela de 14 dias) fica distorcida.
  - O erro mais comum em aves e filhotes é digitar gramas no campo de kg (35 em vez de 0,035), e esse caso nunca tem sugestão.
  - Num cão com 1234 digitado, a sugestão é 123,4 kg, quando o provável é 12,34 kg.
- **Comportamento correto:** ver REV-04.
  - Manter a precisão da grandeza: 3 casas para peso, 1 para temperatura e TPC, inteiro para FC/FR.
  - No peso, testar ÷10, ÷100 e ÷1000 e só sugerir quando houver pesagem anterior: escolher o resultado mais próximo dela, dentro de ±30%. Sem pesagem anterior, não sugerir.
- **Validação da Duda:** sim (REV-04).

### R-05 · A correção de uma aferição não encerra os alertas de tendência e compostos que ela gerou

- **Severidade:** risco clínico médio.
- **Onde:**
  - `backend/src/main/kotlin/com/carlosamaral/petlives/alerts/adapter/persistence/AlertRepository.kt:105-106`, que só resolve `type = 'RANGE' AND measurement_id = :m`;
  - `AlertEngine.kt:105-107`.
- **O que está errado:**
  - Peso digitado errado (ex.: 2,5 kg em vez de 25 kg) gera PESO-CAN-02 CRITICAL. A correção grava 25 kg, mas o alerta TREND continua aberto. Como a chave de deduplicação é por animal e regra, a reavaliação nem consegue substituí-lo.
  - O mesmo acontece com a COLICA-EQU-01, que é do atendimento e não tem `measurement_id`: se a FC ou o TPC que a dispararam forem corrigidos, o alerta crítico fica aberto.
- **Comportamento correto:** na correção, o sistema resolve todos os alertas ativos derivados da versão anterior, com a nota "Aferição corrigida":
  - RANGE da aferição;
  - TREND com `measurementId` igual ao da versão anterior;
  - COMPOSITE do atendimento que usou a grandeza corrigida.
  - Em seguida, reavalia RANGE, TREND e COMPOSITE com a versão nova.
- **Validação da Duda:** não.

### R-06 · Níveis e percentuais da hidratação não batem com o uso clínico nem com os alertas

- **Severidade:** risco clínico médio.
- **Onde:**
  - `frontend/src/utils/afericao.ts:177-192` (níveis) e `:209-211` (ponto médio);
  - `backend/.../clinical/domain/ClinicalRules.kt:343` (`suggestedPercent` = mínimo da faixa).
- **O que está errado:**
  - A faixa 6–8% é rotulada "Leve", mas HIDR-01 dispara WARNING a partir de 6%. Na literatura em português, 6–8% é desidratação **moderada**.
  - "Intensa" não é termo usual; o usual é "grave".
  - O nível "Normal" grava 2,5% (ponto médio de 0–5) e calcula déficit. Um cão de 20 kg sem desidratação aparece com déficit de 500 mL.
  - O backend sugere o mínimo da faixa e a tela grava o ponto médio, então o "sugerido" e o "confirmado" divergem sem motivo.
- **Comportamento correto:** ver REV-03.
  - Níveis: "Sem desidratação detectável (< 5%)", "Leve (5–6%)", "Moderada (6–8%)", "Grave (8–12%)" e "Choque (> 12%, só por escolha do veterinário)".
  - A faixa < 5% grava 0% e não calcula déficit.
  - Nas demais, sugerido e confirmado usam o mesmo valor: o ponto médio.
- **Validação da Duda:** sim (REV-03).

### R-07 · A sugestão automática de 10–12% sai sem TPC

- **Severidade:** risco clínico médio.
- **Onde:** `backend/.../clinical/domain/ClinicalRules.kt:327` (`.ifEmpty { matching }`).
- **O que está errado:** turgor muito diminuído, enoftalmia e mucosas pegajosas, sem TPC informado, não casam com a faixa 8–10 (que exige mucosas secas). O código então volta para as faixas que exigem TPC e sugere 10–12%, que é o nível CRITICAL de HIDR-02. Isso contraria a regra do VET-25 de que todos os critérios precisam ser atendidos.
- **Comportamento correto:** sem TPC, nunca sugerir faixa que exige TPC. Se nenhuma outra faixa casar, não há sugestão, e a tela pede o TPC ou a escolha do veterinário. Ver REV-03.
- **Validação da Duda:** sim (junto com REV-03).

### R-08 · Perda de peso após o parto em cadelas, gatas e coelhas gera alerta crítico falso

- **Severidade:** risco clínico médio. É lacuna da minha semente, não do desenvolvimento.
- **Onde:**
  - `docs/semente-clinica.json`: PESO-CAN-01/02, PESO-FEL-01/02 e PESO-COE-01/02 não têm `excludeDaysAfterParturition`;
  - `backend/.../alerts/application/AlertEngine.kt:231-243`, que só considera `BIRTH`.
- **O que está errado:**
  - A cadela pesada no fim da gestação e de novo uma semana após o parto perde mais de 10%, o que dispara PESO-CAN-02 CRITICAL. É fisiológico.
  - O aborto tardio também não é considerado.
  - Uma pesagem feita antes do parto pode servir de base para uma pesagem feita depois.
- **Comportamento correto:** ver REV-06.
  - Excluir 30 dias após parto ou aborto em cão e gato, e 14 dias em coelho.
  - Contar a exclusão a partir de BIRTH ou ABORTION em todas as espécies.
  - Nunca usar como base uma pesagem anterior ao último parto ou aborto quando a pesagem nova é posterior a ele.
  - Exige nova versão das regras (changelog 901).
- **Validação da Duda:** sim (REV-06).

### R-09 · Vacina atrasada aparece como "crítico" na interface

- **Severidade:** risco clínico médio. Contradiz o VET-15 e a regra de ouro 6.
- **Onde:**
  - `frontend/src/utils/agenda.ts:6` e `:17` (`LIMITE_ATRASO_CRITICO = 15`);
  - `frontend/src/utils/formatacao.ts:154` (`atraso >= 15 ? 'CRITICAL'`).
- **O que está errado:** a tela classifica como CRITICAL a vacina com 15 dias ou mais de atraso, com valor fixo no código. O VET-15 define severidade máxima WARNING para agenda vacinal (VAC-AGENDA-02/03). Pôr atraso vacinal no mesmo nível de hipotermia ou cólica dilui o significado de "crítico" e alimenta a fadiga de alertas.
- **Comportamento correto:** a vencer = INFO; atrasada = WARNING. Com mais de 30 dias de atraso, continua WARNING, com a orientação da VAC-AGENDA-03. Nunca CRITICAL. A severidade vem da regra do banco, e não do frontend. Ver REV-10.
- **Validação da Duda:** não (aplica o VET-15).

### R-10 · O status "Lactante" nunca termina, e o pós-parto dura um dia

- **Severidade:** risco clínico médio. O desenvolvimento preencheu uma lacuna que eu não tinha decidido.
- **Onde:**
  - `backend/.../reproduction/domain/ReproductionRules.kt:64-67`;
  - `postpartum_days` NULL em todas as linhas de `gestation_reference` (`900-seed-catalog.sql:418-428`).
- **O que está errado:**
  - Sem janela de puerpério na semente, o parto vira "Pós-parto" só no próprio dia e "Lactante" daí em diante, sem fim, até alguém registrar desmame.
  - Uma vaca de corte que pariu há dois anos continua "Lactante".
  - O mesmo vale para uma cadela cujos filhotes nasceram todos mortos.
  - Esse status orienta a leitura de peso, ECC e descarte de alertas ("alteração fisiológica").
- **Comportamento correto:** ver REV-07.
  - Puerpério por espécie: bovino 45 d; equino, ovino e caprino 30 d; suíno, cão e gato 21 d; coelho 7 d.
  - Duração máxima presumida da lactação sem registro de desmame. Depois dela, o status é "Vazia", com a nota "lactação presumida encerrada".
  - Parto sem crias vivas em espécies cuja lactação depende da cria (cão, gato, coelho, suíno, equino): depois do puerpério, "Vazia".
  - Exige campo novo (dependência de contrato).
- **Validação da Duda:** sim (REV-07).

### R-11 · FC-EQU-02 CRITICAL logo após o exercício

- **Severidade:** risco clínico médio. É decisão minha (VET-08) e precisa de revisão.
- **Onde:** semente, regra FC-EQU-02 (`downgradeToOnContext: null`).
- **O que está errado:** cavalo de esporte ou de lida aferido logo após o trabalho tem FC acima de 60 bpm de forma fisiológica, por vários minutos. Com o contexto "Pós-exercício" marcado, a regra gera CRITICAL falso com frequência, e isso desgasta justamente o alerta de cólica.
- **Comportamento correto (nova versão proposta, REV-12):**
  - Com contexto `POST_EXERCISE`, FC-EQU-02 rebaixa para WARNING.
  - Nos demais contextos (contenção, calor, transporte), continua CRITICAL.
  - COLICA-EQU-01 (FC > 60 e TPC ≥ 3 s) nunca é rebaixada.
- **Validação da Duda:** sim (REV-12).

### R-12 · A próxima dose por idade pode vencer no próprio dia da aplicação, ou não ser calculada

- **Severidade:** risco clínico médio.
- **Onde:** `backend/.../health/domain/VaccinationRules.kt:27-36`.
- **O que está errado:** quando o passo seguinte do protocolo é por idade (ex.: reforço de 26 semanas da V8/V10 e das felinas), há dois problemas:
  - Em filhote que começou o esquema tarde, a data pela idade já passou. O código usa a própria data de aplicação, então a dose "vence hoje" e no dia seguinte vira VAC-AGENDA-02 (atrasada).
  - Sem data de nascimento, a próxima dose fica nula e o animal some da agenda.
- **Comportamento correto (REV-08):**
  - Próxima dose = o maior valor entre nascimento + idade do passo e aplicação + 14 dias. A WSAVA pede intervalo mínimo de 2 semanas entre doses.
  - Sem nascimento: aplicação + (idade do próximo passo − idade do passo aplicado) semanas, com mínimo de 14 dias.
- **Validação da Duda:** sim (REV-08).

---

## Riscos clínicos baixos

### R-13 · Vacinas inativas e lote vencido bloqueiam o registro

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/.../health/application/VaccinationService.kt:156` (vacina inativa) e `:166-171` (lote vencido).
- **O que está errado:**
  - O VET-16 manteve leishmaniose e aftosa "só para registro histórico". O código recusa o registro dessas vacinas.
  - Saber que o cão foi vacinado contra leishmaniose importa na interpretação de sorologia.
  - Recusar uma aplicação feita com lote vencido apaga um fato que o prontuário precisa guardar.
- **Comportamento correto (REV-09):**
  - Vacina inativa é aceita sem gerar agenda, com aviso "vacina inativa no catálogo".
  - Lote vencido é aceito com aviso forte e observação obrigatória.
- **Validação da Duda:** sim, para o lote vencido.

### R-14 · A substituição de alertas não foi implementada fora das regras de faixa

- **Severidade:** risco clínico baixo.
- **Onde:**
  - `backend/.../alerts/application/AlertScheduleService.kt:89-115`;
  - `AlertEngine.kt:162-185`.
- **O que está errado:** as regras que deveriam se substituir ficam abertas ao mesmo tempo:
  - VAC-AGENDA-01 (INFO), 02 e 03: uma vacina com 40 dias de atraso tem três alertas abertos;
  - PLANO-EXEC-01 e 02 (o VET-19 diz "substituindo a INFO");
  - COLICA-EQU-01 e FC-EQU-02 (o VET-08 diz que a composta substitui a FC-EQU-02 no mesmo atendimento).
- **Comportamento correto (REV-11):** o alerta do estágio seguinte resolve pelo sistema o do estágio anterior, para o mesmo sujeito ou atendimento, com a nota "Substituído por <código>".
- **Validação da Duda:** não.

### R-15 · Texto de agenda com tempo relativo congelado

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/.../alerts/domain/AlertText.kt:65` e `:69`.
- **O que está errado:** o `summary` é gravado no disparo. Por isso, "vacina atrasada há 1 dia" continua assim 30 dias depois, e "vence em 15 dias" continua aberto quando a dose já venceu (ver R-14).
- **Comportamento correto:** gravar só datas ("prevista para 12/10/2026") e calcular "há N dias" na exibição.
- **Validação da Duda:** não.

### R-16 · Pressão arterial em neonatos e com leitura única

- **Severidade:** risco clínico baixo.
- **Onde:**
  - semente, regras PA-CAN e PA-FEL (sem `ageGroups`);
  - `backend/.../clinical/domain/ClinicalRules.kt:189-194`;
  - `alerts/domain/AlertRules.kt:85-93`.
- **O que está errado:**
  - Neonatos têm PAS fisiologicamente menor e recebem PA-04/05 (hipotensão).
  - Com uma leitura só, a média é essa leitura, e o efeito do jaleco branco vira alerta. O ACVIM recomenda pelo menos 3 leituras válidas, idealmente 5 a 7.
- **Comportamento correto (REV-13):**
  - Regras de PA só para ADULT e YOUNG.
  - Com menos de 3 leituras válidas após o descarte, o alerta dispara do mesmo jeito (critério conservador), mas o `summary` informa "(n leituras)".
- **Validação da Duda:** sim (REV-13).

### R-17 · O TPC informado na hidratação duplica os alertas de TPC

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/.../alerts/domain/AlertRules.kt:74-78`.
- **O que está errado:** a mesma perfusão avaliada na linha TPC e no TPC da hidratação gera dois alertas TPC-01/02 no mesmo atendimento.
- **Comportamento correto:** o alerta de TPC vem da aferição CRT. O `crtSeconds` da hidratação só entra na sugestão de faixa e na composta COLICA, quando não houver aferição CRT no atendimento.
- **Validação da Duda:** não.

### R-18 · A execução do plano fica "atrasada" desde o primeiro minuto, e a adesão conta a parcial como inteira

- **Severidade:** risco clínico baixo.
- **Onde:**
  - `backend/.../nutrition/domain/FeedingRules.kt:53-57` e `:60-61`;
  - `frontend/src/utils/agenda.ts:28-30`.
- **O que está errado:**
  - Um minuto depois do horário, a ocorrência aparece como atrasada, com cor WARNING. O VET-19 só prevê INFO depois de 4 h e WARNING depois de 24 h.
  - Na adesão, "parcial" vale como execução completa.
- **Comportamento correto (REV-14):**
  - Tolerância de 60 min antes de mostrar "atrasada".
  - Cor INFO até 24 h e WARNING depois.
  - Na adesão, parcial vale 0,5.
- **Validação da Duda:** sim (REV-14).

### R-19 · O peso fora da faixa adulta da raça aparece como "fora da referência"

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/.../clinical/application/ReferenceResolver.kt:57-60`; no frontend, o cartão "Sinalização de apoio" com "Reaferir".
- **O que está errado:**
  - A faixa de peso da raça é aproximada e não diferencia sexo.
  - A avaliação clínica de sobrepeso é feita pelo ECC.
  - Mostrar "Acima da referência" e pedir para reaferir sugere uma anormalidade que não está definida.
- **Comportamento correto (REV-15):** exibir só como informação ("Fora da faixa de peso adulto da raça"), sem o cartão de reaferição e sem alerta.
- **Validação da Duda:** sim (REV-15).

### R-20 · Uma única data de carência para leite e carne

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/.../health/domain/VaccinationRules.kt:39-43`.
- **O que está errado:** `withdrawalEnd` usa a maior das duas carências. Isso é seguro, mas impede a venda de leite quando só a carência de carne está vigente.
- **Comportamento correto:** duas datas, "Carência leite até dd/mm" e "Carência carne até dd/mm". Ver REV-16.
- **Validação da Duda:** não.

### R-21 · O alimento "Pastagem (acesso)" ficou fora da semente

- **Severidade:** risco clínico baixo.
- **Onde:** `backend/scripts/gerar_seed_catalogo.py:349-350`, seção food de `900-seed-catalog.sql`.
- **O que está errado:** a unidade "h" (horas de acesso) não é aceita em `food.default_unit`, e o item foi descartado. O gerador registrou isso como lacuna.
- **Comportamento correto:** registrar o pasto como item do plano medido em horas, ou como observação do plano. A decisão é de produto e fica com o orquestrador.
- **Validação da Duda:** não.

---

## Texto (terminologia pt-BR)

| ID | Onde | Problema | Correção proposta |
|---|---|---|---|
| T-01 | `alerts/domain/AlertText.kt:29` | STERTOR → "estertor". Em português, "estertor" costuma significar crepitação de vias aéreas baixas, o oposto do *stertor*, que é ruído de vias aéreas altas | STERTOR = "ronco (estertor de vias aéreas superiores)"; CRACKLES = "crepitação (estertores crepitantes)" |
| T-02 | `alerts/domain/AlertText.kt:19`; `frontend/src/utils/afericao.ts:37-38`; `utils/contagem.ts` | Alerta diz "mpm" e tela diz "rpm" para a mesma FR | Usar "mpm" (movimentos por minuto, como em Feitosa) em todo lugar |
| T-03 | `frontend/src/utils/afericao.ts:171` | "Estimado" confunde estimativa visual com fita e fórmula | "Estimativa visual"; FORMULA = "Fórmula (medidas)" |
| T-04 | `frontend/src/utils/reproducao.ts:20` | "Coberta, aguardando diagnóstico" também aparece após IA | "Coberta ou inseminada, aguardando diagnóstico" |
| T-05 | `alerts/application/AlertEngine.kt:287-290` | Rótulos dos itens críticos fixos no código; "descarte de carcaças" diverge do catálogo ("destino de carcaças") | Ler o rótulo de `environment_checklist_item` |
| T-06 | `alerts/domain/AlertText.kt:62`; `health/adapter/persistence/VaccinationRepository.kt:211` | O texto lê `doseLabel`, mas o candidato envia `lastDoseLabel` (rótulo da dose já aplicada). Hoje o nome da dose some; trocar só a chave mostraria a dose errada | Enviar o rótulo da dose que vence (próximo passo do protocolo ou "Reforço") |
| T-07 | `alerts/domain/AlertText.kt:14` e `:35` | "escore de condição corporal (ECC) 3" sem escala: 3 em 1–9 é magro, 3 em 1–5 é ideal | "ECC 3/9" ou "ECC 3/5", com `scaleMax` |

---

## O que está correto

- **Grupos etários:**
  - NEONATE se a idade for ≤ `neonateMaxDays`; YOUNG se for ≤ `youngMaxDays`; ADULT nos demais casos.
  - Sem nascimento, ou em aves, o animal é ADULT.
  - Faixa YOUNG ausente cai para ADULT; faixa NEONATE ausente fica sem referência (`ClinicalRules.kt:24-32`, `:78-82`).
- **Porte:** peso adulto da raça, ou peso atual quando falta; ave sempre pelo peso atual. Mínimo inclusivo, máximo exclusivo; sem peso, MEDIUM.
- **Via de temperatura:**
  - Só retal ou cloacal é comparada com a faixa; auricular ou outra fica `NOT_COMPARABLE`.
  - Nenhuma regra de temperatura dispara nessas vias, nem as críticas.
- **Limite rígido:**
  - A linha da espécie substitui a global e o bloqueio é 422.
  - O ECC é validado pela escala (mínimo, máximo e passo).
  - A mensagem mostra a faixa aceita.
- **Pressão arterial:** média das leituras descartando a primeira, tanto na gravação quanto no motor (`discardFirstReading` vem da regra). Alertas só para cão e gato.
- **Rebaixamento por contexto:** só diminui, nunca aumenta. As regras CRITICAL e as de braquicefálicos têm `downgradeToOnContext` nulo e nunca rebaixam.
- **Substituição nas regras de faixa:**
  - Por grandeza, vence a maior severidade efetiva.
  - No empate, vence a prioridade HIGH (braquicefálicos).
  - Isso cobre TEMP-REF × TEMP-<ESP>, FR-REF × BRAQ-RESP-01 e FR-PAD-01 × BRAQ-RESP-02.
- **Tendência de peso:**
  - Compara com o maior peso da janela, com pelo menos 2 pesagens e só do mesmo método.
  - Estimativa visual e neonatos ficam fora.
  - Ruminantes e suínos têm 60 dias de exclusão pós-parto, e éguas 30.
  - WARNING e CRITICAL não se sobrepõem, graças ao `below`.
- **Agenda:**
  - "Antes" vale de `due − N` até `due`; "depois" vale a partir de `due + N`.
  - VAC-AGENDA-02 dispara com 1 dia de atraso e a 03 com 31 dias, ou seja, mais de 30.
  - PARTO-AGENDA-01 e 02 usam a antecedência e a tolerância da gestação.
  - Alerta descartado por pessoa não é recriado.
- **Reprodução:**
  - Data prevista = cobertura ou IA + média; no diagnóstico positivo, data do exame + média − idade gestacional, ou herdada da cobertura.
  - A raça tem precedência na gestação (Nelore, Gir, Girolando).
  - O alerta de atraso fecha com parto, aborto, diagnóstico negativo ou nova cobertura.
- **Avaliação ambiental:**
  - Índice = 100 × Σ pontos ÷ (2 × itens avaliados); "não se aplica" fica fora.
  - Exige pelo menos 8 itens.
  - Faixas: ≥ 80 Bom, ≥ 50 Regular, abaixo disso Crítico.
  - AMB-IDX-01 dispara com índice < 50 e AMB-CRIT-01 com os 4 itens críticos. Tudo é lido de `clinical_setting`.
- **Hidratação (backend):**
  - A faixa de choque nunca é sugerida.
  - Déficit = peso × % × 10, a partir do percentual confirmado.
  - HIDR-01 vale de 6 a < 10% e HIDR-02 a partir de 10%.
  - TPC-01/02 não se aplicam a aves.
- **Semente SQL × JSON:**
  - As 93 faixas, 21 limites, 106 regras (inclusive `params`), 9 escalas, 11 gestações, 6 faixas de hidratação, 9 espécies, 63 raças (braquicefalia e peso adulto), 29 vacinas e 58 doses, 25 predisposições, 4 itens críticos e 13 motivos de descarte conferem com o JSON.
  - As fórmulas de peso estão certas (Carroll & Huntington ÷ 11.900, Schaeffer ÷ 10.838, suíno ÷ 14.400).
  - `validated=false` em todas as tabelas.
  - Única diferença: o alimento de R-21.
- **Enquadramento como apoio:**
  - "Sinalização de apoio. A conduta é sua e o registro não é bloqueado." (`AvisoForaDaFaixa.vue`).
  - "Alertas são sinalizações de apoio; a conduta é do veterinário." (`AlertasAnimal.vue`).
  - Selo "pendente de validação" quando a regra não foi validada e aviso de "severidade rebaixada pelo contexto".
  - Os `summary` descrevem o valor observado, sem diagnóstico nem conduta. A composta usa "múltiplos sinais no mesmo atendimento", mais neutra que a frase do VET-08, e pode ficar assim.
- **Outros pontos:** anamnese validada contra o modelo, com opções fechadas; motivo "Outro" exige texto; regras de faixa usam `ageGroups`; FC-EQU-02 e COLICA só para equino adulto.
