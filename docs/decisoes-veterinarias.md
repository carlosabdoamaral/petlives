# Decisões veterinárias provisórias

Todas as decisões deste documento são **provisórias**. Foram tomadas pelo especialista veterinário do projeto, com base em literatura veterinária reconhecida, só para destravar o desenvolvimento. Cada valor entra no banco com `validated=false` e aparece no admin como "pendente de validação veterinária" até a validação formal da Duda (Maria Eduarda) e dos professores da Unisul. O sistema apoia a decisão clínica e nunca a substitui: alertas são sinalizações, não diagnóstico nem prescrição. Valores validados nunca são editados: uma mudança gera nova versão da regra ou da faixa.

Os dados de semente em formato de máquina estão em `docs/semente-clinica.json`, que é a fonte para os changelogs Liquibase. Se este documento e o JSON divergirem, vale o JSON, e a divergência deve ser registrada como defeito.

Aves e coelhos têm **confiança baixa** em quase todos os números. A literatura é escassa, a variação entre espécies de aves é enorme, e a contenção altera muito a FC e a FR. Para essas espécies, os alertas devem ser lidos como orientação grosseira.

## Resumo

| ID | Tema | Decisão (resumo) | Confiança | Fonte principal | Impacto no sistema |
|---|---|---|---|---|---|
| VET-01 | Faixas de sinais vitais em adultos | Tabela 4.4 confirmada, com ajustes: cão com FC por porte, gato com FR 20–40, bovino com FR 10–36, suíno com FC 60–100 e FR 10–25. Coelho e aves (3 portes) adicionados | Média (aves e coelho: baixa) | Feitosa; Merck; Radostits; Pugh; Carpenter | `reference_range` (93 linhas), regras FC/FR/TEMP-REF |
| VET-02 | Faixas por idade e condição | Grupos NEONATE/YOUNG/ADULT por espécie. Condição (exercício, contenção, calor, transporte) não muda a faixa: rebaixa WARNING para INFO | Baixa (neonatos), média (regra de contexto) | Peterson & Kutzler; Knottenbelt; Radostits | colunas de idade em `species`; campo de contexto da aferição (novo) |
| VET-03 | Limites rígidos | Tabela 4.3 mantida; FC até 1000 em aves e FR até 400 em cães (ofegação); peso mínimo e máximo por espécie; PAD, PAM, hidratação %, medidas e temperatura ambiente | Média | Decisão PetLives | `hard_limit` (21 linhas); erro 422 |
| VET-04 | Severidade da temperatura | Fora da faixa = WARNING; limiares CRITICAL de hiper e hipotermia por espécie e idade (ex.: cão ≥ 41,0 / < 36,0 °C) | Média (aves: baixa) | Feitosa; Silverstein & Hopper; Radostits | 26 regras TEMP-<ESP>-NN; filtro por via |
| VET-05 | Alerta de perda de peso | Pets: 5% (WARNING) e 10% (CRITICAL) em 30 dias; coelho e aves: 5% e 10% em 14 dias; grandes animais: 10% e 15% em 30 dias. Só compara pesagens do mesmo método | Média | WSAVA Nutritional Assessment | 18 regras TREND PESO-<ESP>-01/02 no servidor |
| VET-06 | Fórmulas de estimativa de peso | Equino: Carroll & Huntington (÷ 11.900) aprovada. Bovino: Schaeffer métrico (÷ 10.838). Suíno: ÷ 14.400. Uso só como apoio | Média (equino), baixa (bovino e suíno) | Carroll & Huntington 1988 | `weightFormulas`; cálculo informativo |
| VET-07 | Pressão arterial | Campo disponível para todas as espécies; faixas e alertas só para cão e gato (ACVIM 2018 + hipotensão). Grandes animais registram sem alerta | Alta (cão/gato), baixa (grandes) | ACVIM 2018 | `species.bpAlertsEnabled`; 10 regras PA-CAN/FEL |
| VET-08 | FC na cólica equina | FC > 60 bpm em equino adulto = CRITICAL (FC-EQU-02); combinado FC > 60 e TPC ≥ 3 s (COLICA-EQU-01) | Alta | White; Reed, Bayly & Sellon | regras FC-EQU-02 e COLICA-EQU-01 |
| VET-09 | Regra respiratória dos braquicefálicos | Raças marcadas `brachycephalic`. FR acima da faixa = WARNING sem rebaixamento; padrão de esforço ou estridor = CRITICAL; T ≥ 39,5 °C = WARNING | Média | Packer & Tivers 2015; Ladlow 2018 | `breed.brachycephalic`; BRAQ-RESP-01/02, BRAQ-TEMP-01; opções de padrão respiratório |
| VET-10 | Sono, repouso e comportamento | Horas de sono fora do MVP; comportamento geral e repouso relatado entram como campos da anamnese | Alta (decisão de escopo) | Decisão PetLives | só campos da anamnese (BEHAVIOR, REST) |
| VET-11 | Escalas de ECC e extremos | 9 escalas (1–9 para cão, gato e equino; 1–5 para as demais), com ideal e limiares de alerta | Alta (cão, gato, equino, bovino), média (pequenos ruminantes, suíno, coelho), baixa (aves) | Laflamme; Henneke; Edmonson; Russel | `bcs_scale` (9) e 27 regras ECC |
| VET-12 | Medidas corporais por espécie | Lista final de 34 medidas em 9 espécies (inclui FBMI felino, circunferência escrotal, pescoço equino) | Média | Feitosa; Carroll & Huntington | catálogo `bodyMeasurements` (34) |
| VET-13 | Profundidade da genealogia | 3 gerações de ancestrais na tela; dados sem limite de profundidade | Alta | Proposta do requisito | só tela do portal (consulta recursiva limitada a 3 níveis) |
| VET-14 | Predisposições raciais | 25 associações raça → condição → grandeza/regra. Golden reclassificado para displasia/obesidade; pinscher mantido com ressalva | Média | Gough et al.; ACVIM MMVD 2019 | catálogo `breedPredispositions` (25); aviso na ficha |
| VET-15 | Antecedência do alerta de vacina | 15 dias (pets) e 30 dias (produção); vencida = WARNING; atraso > 30 dias = WARNING com orientação de reinício | Média | Decisão PetLives; WSAVA 2024 | `species.vaccineAlertLeadDays`; VAC-AGENDA-01/02/03 (job) |
| VET-16 | Catálogo vacinal no Brasil | 29 vacinas. Aftosa e leishmaniose inativas (sem agenda). Sem vacina para coelhos e aves | Média | WSAVA 2024; AAEP; IN 10/2017; PNCRH | catálogo `vaccines` (29) e cálculo da próxima dose |
| VET-17 | Carência | No MVP só como registro: dias de carência leite/carne na vacinação e data-fim exibida. Sem catálogo oficial de carências | Média | Decisão PetLives | campos de carência na vacinação; selo no cabeçalho |
| VET-18 | Gestação e janela pré-parto | Tabela 4.5.11 validada e coelho (31 d) adicionado; zebuínos com override por raça (Nelore 292 d); janela de alerta e tolerância de atraso por espécie | Alta (médias), média (janelas) | Noakes; Pugh; Johnston | `gestation` (11, com override por raça); PARTO-AGENDA-01/02 |
| VET-19 | Execução do plano alimentar | INFO 4 h após o horário previsto sem marcação; WARNING após 24 h | Média | Decisão PetLives | PLANO-EXEC-01/02 (job) |
| VET-20 | Anamnese estruturada | 9 seções, 37 campos com listas fechadas e texto livre complementar | Média | Feitosa | estrutura `anamnesis` (formulário dinâmico) |
| VET-21 | Avaliação ambiental | 20 itens em 5 grupos; índice 0–100 calculado; 4 itens críticos | Média | Decisão PetLives; Welfare Quality | checklist (20 itens), cálculo do índice, AMB-IDX-01, AMB-CRIT-01 |
| VET-22 | Tratamentos e medicamentos | Módulo completo fora do MVP (V2 prioritária); no MVP, medicação em uso fica na anamnese | Média (decisão de escopo) | Decisão PetLives | só escopo (nenhuma tabela no MVP) |
| VET-23 | Protocolos específicos | Cólica equina "lite" (só regras sobre aferições existentes) entra no MVP; mastite (CMT) fica para depois | Média | Decisão PetLives | só regras já listadas; nenhum formulário novo |
| VET-24 | Campos de completude | 20 campos essenciais (animal, anamnese, aferições, vacinação) | Média | Decisão PetLives | cálculo de completude no backend/relatórios |
| VET-25 | Hidratação | Tabela 4.5.5 confirmada; mapeamento sinal → % definido; choque (> 12%) nunca sugerido automaticamente; alertas ≥ 6% e ≥ 10% | Alta (tabela), média (mapeamento) | DiBartola | `hydrationTable`; HIDR-01/02, TPC-01/02 |
| VET-26 | Motivos de descarte de alerta | Lista padrão com 13 motivos | Alta | Decisão PetLives | lista `dismissReasons` no modal |

---

## VET-01 · Faixas de referência de sinais vitais (adultos em repouso)

Temperatura retal (cloacal em aves), FC e FR.

| Espécie | Porte | Temperatura (°C) | FC (bpm) | FR (mpm) | Mudança em relação à tabela 4.4 |
|---|---|---|---|---|---|
| Cão | Pequeno (< 10 kg) | 37,5–39,2 | 90–160 | 10–30 | FC dividida por porte |
| Cão | Médio (10–25 kg) | 37,5–39,2 | 70–140 | 10–30 | idem |
| Cão | Grande (> 25 kg) | 37,5–39,2 | 60–120 | 10–30 | idem |
| Gato | – | 38,0–39,2 | 140–220 | 20–40 | FR máx. 30 → 40 (estresse de consultório; Feitosa usa 20–40) |
| Coelho | – | 38,5–40,0 | 130–325 | 30–60 | Nova (confiança média/baixa) |
| Ave | Pequena (< 100 g) | 39,5–42,5 | 250–600 | 40–90 | Nova (confiança **baixa**) |
| Ave | Média (100–400 g) | 39,5–42,5 | 200–450 | 25–50 | Nova (confiança **baixa**) |
| Ave | Grande (> 400 g) | 39,5–42,5 | 120–350 | 15–40 | Nova (confiança **baixa**) |
| Equino | – | 37,2–38,3 | 28–44 | 8–16 | Confirmada |
| Bovino | – | 38,0–39,3 | 40–80 | 10–36 | FR máx. 30 → 36 (clima tropical; Radostits/Feitosa) |
| Ovino | – | 38,5–40,0 | 70–90 | 12–25 | Confirmada |
| Caprino | – | 38,5–40,0 | 70–90 | 15–30 | Confirmada |
| Suíno | – | 38,0–39,5 | 60–100 | 10–25 | FC 70–120 → 60–100; FR 10–20 → 10–25 (Merck/Zimmerman, adultos) |

Também entra o TPC (0,5–2,0 s) para todos os mamíferos. Aves ficam de fora, porque o TPC não se aplica a elas da mesma forma.

**Regras de implementação:**
- **Porte do cão:** usa o peso adulto da raça (média de `adultWeightMinKg` e `adultWeightMaxKg`). Para SRD, cruzamento ou raça sem peso cadastrado, usa o peso atual mais recente. Limites: < 10 kg, 10–25 kg, > 25 kg.
- **Porte da ave:** usa o peso atual mais recente. Limites: < 100 g, 100–400 g, > 400 g. Sem peso, usa MEDIUM.
- **Bordas das classes de porte:** o mínimo é inclusivo e o máximo exclusivo. Um cão com exatamente 10 kg é MEDIUM, um com 25 kg é LARGE, e uma ave com 100 g é MEDIUM.
- **Aves:** as faixas cobrem só psitacídeos e passeriformes de companhia. Aves de produção, ratitas e rapinantes ficam fora do escopo. A FC e a FR em ave contida quase sempre passam da faixa, então o veterinário deve marcar o contexto "contenção" (ver VET-02).

**Impacto no sistema:** são 93 linhas em `reference_range`. A busca é feita por espécie, faixa etária e porte, e a linha sem porte (`sizeClass` null) é a padrão.

## VET-02 · Faixas por idade e modificadores de condição

**Grupos etários** (`species.neonateMaxDays` / `youngMaxDays`):

| Espécie | NEONATE | YOUNG | ADULT |
|---|---|---|---|
| Cão, gato | 0–14 dias | até 12 meses | depois disso |
| Coelho | 0–14 dias | até 6 meses | depois disso |
| Equino | 0–7 dias | até 12 meses | depois disso |
| Bovino, ovino, caprino | 0–30 dias | até 12 meses | depois disso |
| Suíno | 0–21 dias | até 6 meses | depois disso |
| Aves | – | – | sempre ADULT |

**Faixas de neonatos e jovens** (todas com confiança baixa ou média):

| Espécie / grupo | T (°C) | FC | FR |
|---|---|---|---|
| Cão neonato | 35,5–37,8 | 180–250 | 15–40 |
| Cão jovem | 37,5–39,2 | 80–200 | 15–40 |
| Gato neonato | 35,5–37,8 | 200–260 | 15–40 |
| Gato jovem | 38,0–39,5 | 140–240 | 20–40 |
| Potro neonato | 37,5–38,9 | 80–120 | 20–40 |
| Potro jovem | 37,5–38,9 | 40–80 | 12–30 |
| Bezerro neonato | 38,5–39,5 | 90–140 | 30–50 |
| Bovino jovem | 38,5–39,5 | 70–110 | 20–40 |
| Cordeiro / cabrito neonato | 39,0–40,0 | 100–160 | 20–40 |
| Ovino / caprino jovem | 38,5–40,0 | 80–120 | 20–40 |
| Leitão lactente | 38,5–40,0 | 120–200 | 25–50 |
| Suíno jovem | 38,5–40,0 | 80–120 | 20–40 |

Coelho jovem usa a faixa adulta. Coelho neonato fica sem faixa.

**Fallback:**
- YOUNG sem faixa usa ADULT.
- NEONATE sem faixa não dispara regra de faixa. Valem só o limite rígido e as regras críticas específicas de neonato.
- Animal sem data de nascimento é tratado como ADULT.

**Condição (exercício, contenção, calor, transporte): decisão para o MVP.** As faixas não são multiplicadas nem trocadas por condição, porque a literatura não sustenta fatores confiáveis. A aferição ganha um campo de contexto: `REST` (padrão), `POST_EXERCISE`, `RESTRAINT_STRESS`, `HOT_ENVIRONMENT`, `POST_TRANSPORT`. Quando o contexto não é repouso:
- as regras `*-REF-01` (acima da faixa) **rebaixam de WARNING para INFO**;
- as regras CRITICAL e as regras de braquicefálicos **nunca são rebaixadas**.

Isso reduz falsos positivos sem esconder valores perigosos.

**Impacto no sistema:** exige um novo campo de contexto da aferição. Ver "Dependências de contrato".

## VET-03 · Limites rígidos (bloqueio por erro de digitação)

| Grandeza | Espécie | Mín. | Máx. |
|---|---|---|---|
| Temperatura | todas | 30,0 °C | 45,0 °C |
| FC | todas | 10 bpm | 400 bpm |
| FC | Ave | 40 bpm | 1000 bpm |
| FR | todas | 2 mpm | 200 mpm |
| FR | Cão | 2 mpm | 400 mpm (ofegação) |
| PAS | todas | 30 mmHg | 350 mmHg |
| PAD | todas | 10 mmHg | 250 mmHg |
| PAM | todas | 20 mmHg | 300 mmHg |
| TPC | todas | 0 s | 15 s |
| Desidratação | todas | 0% | 15% |
| Medida corporal | todas | 1 cm | 400 cm |
| Temperatura ambiente | todas | −10 °C | 55 °C |
| Peso | Cão | 0,05 kg | 130 kg |
| Peso | Gato | 0,05 kg | 20 kg |
| Peso | Coelho | 0,02 kg | 15 kg |
| Peso | Ave | 0,001 kg | 3,0 kg |
| Peso | Equino | 5 kg | 1.500 kg |
| Peso | Bovino | 10 kg | 1.800 kg |
| Peso | Ovino | 0,5 kg | 200 kg |
| Peso | Caprino | 0,5 kg | 180 kg |
| Peso | Suíno | 0,3 kg | 450 kg |

O ECC é validado pela própria escala da espécie: mínimo, máximo e passo (`step`) de `bcsScales`.

**Precedência:** a linha da espécie substitui a linha global da mesma grandeza. Quando o valor dividido por 10 cair dentro da faixa, a sugestão de correção é mostrada (ex.: 398 → 39,8 °C).

**Impacto no sistema:** 21 linhas em `hard_limit`. O erro de bloqueio é 422.

## VET-04 · Severidade da temperatura

- Acima ou abaixo da faixa: WARNING (`TEMP-REF-01` / `TEMP-REF-02`).
- Limiares CRITICAL por espécie (regras `TEMP-<ESP>-NN`):

| Espécie / idade | Hipertermia crítica | Hipotermia crítica |
|---|---|---|
| Cão e gato adultos/jovens | ≥ 41,0 °C | < 36,0 °C |
| Cão e gato neonatos | ≥ 40,0 °C | < 34,5 °C (neonato "frio" não mama) |
| Coelho | ≥ 41,0 °C | < 37,0 °C |
| Ave | ≥ 43,5 °C | < 38,0 °C (**baixa**) |
| Equino adulto/jovem | ≥ 40,0 °C | < 36,5 °C |
| Potro neonato | ≥ 40,0 °C | < 37,0 °C |
| Bovino adulto/jovem | ≥ 40,5 °C | < 37,0 °C (hipocalcemia puerperal) |
| Bezerro neonato | ≥ 40,5 °C | < 37,5 °C |
| Ovino, caprino | ≥ 41,0 °C | < 37,5 °C |
| Suíno | ≥ 41,0 °C | < 37,0 °C |

**Via de aferição:** as faixas e os limiares valem para via retal (cloacal em aves). Leitura auricular ou por outra via não dispara alerta de faixa nem crítico. A tela mostra o aviso "via não comparável com a faixa de referência".

**Impacto no sistema:** 26 regras críticas de temperatura. Uma regra CRITICAL substitui a WARNING da mesma aferição, e o sistema gera um alerta só.

## VET-05 · Alerta de perda de peso

| Grupo | WARNING | CRITICAL | Janela |
|---|---|---|---|
| Cão, gato | ≥ 5% | ≥ 10% | 30 dias |
| Coelho, aves | ≥ 5% | ≥ 10% | 14 dias (escondem doença e descompensam rápido) |
| Equino, bovino, ovino, caprino, suíno | ≥ 10% | ≥ 15% | 30 dias |

**Como calcular:**
- A comparação é entre o peso novo e o **maior peso** dentro da janela. São necessárias pelo menos 2 pesagens.
- Só são comparadas pesagens do **mesmo método** (balança com balança, fita com fita).
- Estimativa visual nunca entra no cálculo.
- Neonatos ficam excluídos.
- Ruminantes e suínos ficam excluídos até 60 dias após o parto, e éguas até 30 dias: a perda é fisiológica no início da lactação.

**Justificativa:** a proposta de 10% em 30 dias é tardia para pets. A WSAVA considera significativa uma perda não intencional acima de 5%. Para grandes animais, a fita tem erro de ±5–10%, e por isso o limiar é maior.

**Impacto no sistema:** 18 regras de tendência (`PESO-<ESP>-01/02`), avaliadas no servidor após a gravação ou a sincronização. A comparação com curvas de crescimento esperadas continua **pós-MVP**.

## VET-06 · Fórmulas de estimativa de peso

| Código | Espécie | Fórmula (cm → kg) | Restrições | Confiança |
|---|---|---|---|---|
| EQU-CARROLL-HUNTINGTON | Equino | PT² × CC ÷ 11.900 | Adultos ≥ 1 ano; não usar em potros, pôneis/minis e éguas no terço final da gestação | Média |
| BOV-SCHAEFFER | Bovino | PT² × CC ÷ 10.838 | Conversão métrica da fórmula de Schaeffer (lb = pol² × pol ÷ 300) | Baixa |
| SUI-PT-CC | Suíno | PT² × CC ÷ 14.400 | Terminação/adultos | Baixa |

Legenda: PT = perímetro torácico; CC = comprimento corporal (ponta do ombro à ponta da nádega no equino; ponta do ombro ao ísquio no bovino).

O peso estimado é gravado com método "fita/medidas" e nunca substitui a balança. Tabelas de fita por raça bovina ficam para depois do MVP.

**Impacto no sistema:** cálculo informativo no frontend e no backend a partir das medidas. A fórmula fica no banco (`weightFormulas`), não no código.

## VET-07 · Pressão arterial

- **Cão e gato:** classificação ACVIM 2018. As regras usam a média das leituras, descartando a primeira:

| PAS | Classificação | Severidade | Regra |
|---|---|---|---|
| 140–159 | Pré-hipertenso | INFO | PA-CAN-01 / PA-FEL-01 |
| 160–179 | Hipertenso | WARNING | -02 |
| ≥ 180 | Hipertensão severa | CRITICAL | -03 |
| < 90 | Hipotensão | WARNING | -04 |
| < 70 | Hipotensão grave | CRITICAL | -05 |

  Galgos e outros sighthounds podem ter PAS fisiológica de até ~150 mmHg. O veterinário descarta o alerta com o motivo "normal para a raça".
- **Grandes animais:** o campo fica disponível, mas sem faixa e sem alerta no MVP. Como orientação, sem seed: no equino, a PAS indireta na artéria coccígea fica em torno de 110–130 mmHg. O valor varia com a altura da cauda em relação ao coração e com o manguito. Confiança baixa.
- **Coelho e aves:** o campo fica disponível, sem alerta. O Doppler é pouco confiável nessas espécies.

**Impacto no sistema:** `species.bpAlertsEnabled` define se há alerta de pressão.

## VET-08 · FC na cólica equina

- **FC-EQU-02:** FC > 60 bpm em equino **adulto** = CRITICAL, sem rebaixamento por contexto. A literatura de abdome agudo associa FC > 60 a dor intensa, lesão estrangulante ou endotoxemia.
- **COLICA-EQU-01** (composta): no mesmo atendimento, FC > 60 e TPC ≥ 3 s = CRITICAL, com a mensagem "múltiplos sinais de comprometimento circulatório". Quando dispara, substitui FC-EQU-02 no mesmo atendimento.
- FC de 45 a 60 bpm cai em `FC-REF-01` (WARNING).
- Potros usam as próprias faixas de jovem/neonato e não disparam FC-EQU-02.

## VET-09 · Regra respiratória dos braquicefálicos

**Raças marcadas `brachycephalic=true`:**
- Cães: pug, buldogue francês, buldogue inglês, shih tzu, lhasa apso, boston terrier, boxer, cavalier.
- Gatos: persa, himalaio, exótico.

**Regras:**
- **BRAQ-RESP-01** (WARNING, prioridade alta): FR acima da faixa. Substitui FR-REF-01 e não é rebaixada por contexto.
- **BRAQ-RESP-02** (CRITICAL): padrão respiratório de dispneia, respiração abdominal ou boca aberta, ou ruído do tipo estridor. Substitui FR-PAD-01.
- **BRAQ-TEMP-01** (WARNING): temperatura retal ≥ 39,5 °C. Indica risco de intermação e não é rebaixada por calor ambiente, porque o calor é justamente o risco.
- **Prioridade:** alertas de braquicefálicos aparecem no topo da lista do veterinário. A mesma ordenação vale para CRITICAL.

## VET-10 · Sono, repouso e comportamento

As horas de sono **não entram no MVP**: não há como medir com confiabilidade em campo sem sensor, e hardware está fora do escopo. Entram como campos da anamnese:
- "Comportamento geral": normal, apático, agitado, agressivo, prostrado;
- "Repouso/sono (relato)": normal, reduzido, aumentado, inquieto à noite, não observado.

Medir sono por sensor (acelerômetro/colar) fica para a V2.

## VET-11 · Escalas de ECC e alertas de extremos

| Escala | Espécie | Faixa (passo) | Ideal | WARNING baixo | CRITICAL baixo | WARNING alto |
|---|---|---|---|---|---|---|
| DOG_1_9 (Laflamme/WSAVA) | Cão | 1–9 (1) | 4–5 | ≤ 3 | ≤ 1 | ≥ 7 |
| CAT_1_9 (Laflamme/WSAVA) | Gato | 1–9 (1) | 4–5 | ≤ 3 | ≤ 1 | ≥ 7 |
| EQUINE_HENNEKE_1_9 | Equino | 1–9 (1) | 4–6 | ≤ 3 | ≤ 1 | ≥ 8 (risco de laminite/EMS) |
| BOVINE_1_5 (Edmonson; Embrapa) | Bovino de leite e de corte | 1–5 (0,25) | 2,75–3,5 | ≤ 2,0 | ≤ 1,5 | ≥ 4,0 |
| OVINE_1_5 (Russel) | Ovino | 1–5 (0,5) | 2,5–3,5 | ≤ 2,0 | ≤ 1,0 | ≥ 4,0 |
| CAPRINE_1_5 (Villaquiran) | Caprino | 1–5 (0,5) | 2,5–3,5 | ≤ 2,0 | ≤ 1,0 | ≥ 4,0 |
| SWINE_1_5 (Coffey) | Suíno | 1–5 (0,5) | 2,5–3,5 | ≤ 2,0 | ≤ 1,0 | ≥ 4,5 |
| RABBIT_1_5 (PFMA) | Coelho | 1–5 (1) | 3 | ≤ 2 | ≤ 1 | ≥ 4 |
| BIRD_1_5 (quilha/peitoral) | Aves | 1–5 (1) | 3 | ≤ 2 | ≤ 1 | ≥ 4 |

**Bovino de corte:** no MVP usa a mesma escala 1–5, que a Embrapa também usa para corte. A escala NRC 1–9 fica como opção pós-MVP, e o campo `aptitude` já existe para isso. O ideal muda com a fase (vaca leiteira ao parto: 3,25–3,75), mas o MVP usa uma faixa única.

**Impacto no sistema:** 27 regras (`ECC-<ESP>-01/02/03`).

## VET-12 · Medidas corporais por espécie (lista final)

| Espécie | Medidas (todas em cm) |
|---|---|
| Cão | Altura na cernelha, comprimento corporal, perímetro torácico, circunferência abdominal |
| Gato | Perímetro torácico (9ª costela), comprimento do membro pélvico (LIM, usado no FBMI), comprimento corporal, circunferência abdominal |
| Coelho | Comprimento corporal, perímetro torácico |
| Ave | Corda da asa, comprimento do tarso, comprimento total |
| Equino | Altura na cernelha, perímetro torácico, comprimento corporal, circunferência da canela, circunferência do pescoço |
| Bovino | Altura na cernelha, altura na garupa, perímetro torácico, comprimento corporal, circunferência escrotal |
| Ovino, caprino | Altura na cernelha, perímetro torácico, comprimento corporal, circunferência escrotal |
| Suíno | Perímetro torácico, comprimento corporal, altura na cernelha |

"Outras configuráveis" continua possível via catálogo.

## VET-13 · Genealogia

A árvore do portal mostra **3 gerações de ancestrais**: pais, avós e bisavós. O armazenamento não tem limite de profundidade. As regras de consistência do 4.5.9 continuam valendo. O coeficiente de consanguinidade fica pós-MVP.

## VET-14 · Predisposições raciais (catálogo MVP)

O catálogo completo, com 25 linhas, está em `breedPredispositions`. Os destaques:

| Raça | Condição | Grandeza | Regra |
|---|---|---|---|
| Pug, buldogues, shih tzu, boston, persa | BOAS / braquicefalia | FR | BRAQ-RESP-01 |
| Pug | Intolerância ao calor | Temperatura | BRAQ-TEMP-01 |
| Golden retriever | Displasia coxofemoral/cotovelo; obesidade e hipotireoidismo | ECC | ECC-CAN-03 |
| Labrador | Obesidade (POMC) | ECC | ECC-CAN-03 |
| Dachshund | Doença do disco intervertebral | – | – |
| Cavalier, poodle, pinscher | Doença valvar mitral | FC | – |
| Boxer / Dobermann | Cardiomiopatia arritmogênica / dilatada | FC | – |
| Yorkshire | Colapso de traqueia | FR | – |
| Persa | Doença renal policística → hipertensão | PAS | PA-FEL-02 |
| Maine coon | Cardiomiopatia hipertrófica | FC | – |
| Mini lop, anão holandês | Doença dentária → perda de peso | Peso | PESO-COE-01 |
| Quarto de milha | HYPP, PSSM | – | – |
| Pônei / mini horse | Síndrome metabólica e laminite | ECC | ECC-EQU-03 |
| Holandesa | Hipocalcemia puerperal | Temperatura | TEMP-BOV-02 |
| Pietrain | Síndrome do estresse suíno / hipertermia maligna | Temperatura | TEMP-SUI-01 |

**Divergências em relação aos exemplos da Duda (para ela confirmar):**
- **"Coluna em golden retriever":** a literatura associa a raça principalmente a displasia coxofemoral e de cotovelo. A doença de coluna (disco intervertebral) é clássica do dachshund. O golden foi reclassificado para displasia, e o dachshund foi incluído para coluna.
- **"Cardíaco em pinscher":** a doença valvar mitral é predisposição de raças pequenas em geral, mas a evidência específica para o pinscher é fraca. A associação foi mantida, com essa ressalva no `source`. Cavalier e poodle, que têm evidência forte, foram incluídos.

Quando `alertRuleCode` é nulo, a predisposição não cria regra nova. Ela aparece como aviso informativo na ficha do animal ("atenção a ...").

## VET-15 · Antecedência do alerta de vacina

- **VAC-AGENDA-01** (INFO): N dias antes da próxima dose, com `species.vaccineAlertLeadDays` = 15 para pets e 30 para animais de produção, por causa da logística de manejo de lote.
- **VAC-AGENDA-02** (WARNING): dose vencida (a partir de 1 dia de atraso).
- **VAC-AGENDA-03** (WARNING): atraso maior que 30 dias, com a orientação de que, em séries de filhotes com intervalo maior que 6 semanas entre doses, o veterinário avalie reiniciar o esquema.

## VET-16 · Catálogo vacinal (Brasil)

O catálogo completo, com idades e intervalos, está em `vaccines`. Resumo:

- **Cão:**
  - V8/V10: 6, 9, 12 e 16 semanas, mais reforço a partir de 26 semanas (WSAVA 2024), depois anual.
  - Antirrábica: 12 semanas, anual.
  - Tosse dos canis: não essencial, anual.
  - Leishmaniose: **inativa**. A Leish-Tec teve fabricação e venda suspensas pelo MAPA em maio de 2023, sem reversão confirmada. Fica só para registro histórico e não gera agenda.
- **Gato:**
  - V3, V4 e V5: 8, 12 e 16 semanas, mais reforço a partir de 26 semanas, depois anual. A WSAVA admite reforço trienal em gatos de baixo risco, e o veterinário ajusta.
  - FeLV: 8 e 12 semanas, anual, com teste negativo antes.
  - Antirrábica: 12 semanas, anual.
- **Coelho:** nenhuma vacina no catálogo. **Não confirmei** registro no MAPA de vacina contra mixomatose ou doença hemorrágica viral; as que encontrei são europeias. Confiança baixa: verificar no sistema do MAPA.
- **Aves de companhia:** sem vacinas de rotina.
- **Equino:**
  - Influenza: a partir de 6 meses, 2ª dose 30 dias depois. Reforço **semestral** para animais de esporte (regra FEI) e anual para baixo risco; o padrão do sistema é 180 dias.
  - Tétano e encefalomielite: 4–6 meses, 2ª dose 30 dias depois, anual.
  - Antirrábica: PNCRH (ver bovinos).
  - Herpesvírus EHV-1/4: éguas no 5º, 7º e 9º mês de gestação. Não essencial; a agenda é ligada à gestação, por isso a vacina não gera agenda automática por idade (`generatesSchedule=false`).
- **Bovino:**
  - **Febre aftosa: inativa.** O Brasil foi reconhecido pela OMSA como livre de aftosa sem vacinação em 29/05/2025, e a vacinação está suspensa.
  - Brucelose B19: dose única em fêmeas de 3 a 8 meses, obrigatória, aplicada por veterinário cadastrado, proibida em machos e em fêmeas acima de 8 meses (IN SDA 10/2017). A Portaria SDA/MAPA 1.633, de 12/06/2026, instituiu a Campanha Nacional de Vacinação de Bezerras e manteve a janela de 3 a 8 meses. **Não li o texto integral.** Além disso, material do MAPA indica que Santa Catarina (local do piloto), classificada como risco A, fica excluída da vacinação obrigatória. As duas informações precisam de confirmação (CIDASC/Duda).
  - Brucelose RB51: substitui a B19 em bovinos (não em búfalos). Também é usada em fêmeas acima de 8 meses conforme a norma estadual.
  - Clostridioses: 2–4 meses, reforço em 30 dias, anual.
  - Antirrábica: a partir de 3 meses, reforço 30 dias após a primovacinação, anual (IN 05/2002, alterada pela IN 41/2020).
  - Reprodutiva (IBR/BVD/leptospirose): não essencial, semestral.
- **Ovino e caprino:** clostridioses (anual em ovinos, **semestral** em caprinos), antirrábica e linfadenite caseosa (não essencial).
- **Suíno:** PCV2 e Mycoplasma em leitões (dose única) e parvovirose/leptospirose/erisipela em matrizes, a cada ciclo.

A dose de brucelose e a dose única de leitões não têm reforço (`boosterIntervalDays` null). O cálculo da próxima dose usa o intervalo da série (`intervalDaysFromPrevious`) e, depois da última dose, `boosterIntervalDays`. O veterinário pode ajustar a data.

## VET-17 · Carência

**Entra no MVP de forma mínima.** Os campos opcionais "carência leite (dias)" e "carência carne (dias)" ficam no registro de vacinação de espécies de produção. O sistema calcula a data-fim e mostra "Em carência até dd/mm" no cabeçalho do animal. Não há catálogo oficial de carências, porque o valor depende da bula de cada produto, e não há regra de alerta. O cálculo completo, com medicamentos, vem com o módulo de tratamentos (VET-22).

## VET-18 · Gestação e janela pré-parto

| Espécie | Média (dias) | Variação | Alerta antes (INFO) | Atraso após (WARNING) |
|---|---|---|---|---|
| Bovino taurino / mestiço | 283 | 279–290 | 21 | 14 |
| Bovino Nelore | 292 | 285–300 | 21 | 14 |
| Bovino Gir | 290 | 285–298 | 21 | 14 |
| Bovino Girolando | 286 | 280–293 | 21 | 14 |
| Equino | 340 | 320–365 | 30 | 30 |
| Ovino | 147 | 142–152 | 10 | 7 |
| Caprino | 150 | 145–155 | 10 | 7 |
| Suíno | 114 | 111–117 | 7 | 3 |
| Cão | 63 | 57–72 | 7 | 5 |
| Gato | 65 | 61–70 | 7 | 5 |
| Coelho | 31 | 29–35 | 4 | 3 |

O rebanho brasileiro é majoritariamente zebuíno, e um valor bovino único atrasaria a previsão em cerca de 9 dias. Por isso a tabela `gestation` aceita `breedName` opcional: a linha da raça tem precedência, e sem raça vale a linha da espécie. As médias da tabela 4.5.11 foram confirmadas.

Regras: PARTO-AGENDA-01 (alerta antes) e PARTO-AGENDA-02 (atraso). A regra de atraso não dispara se houver parto, aborto ou diagnóstico negativo registrado.

## VET-19 · Execução do plano alimentar não registrada

- **PLANO-EXEC-01** (INFO): 4 h após o horário previsto sem marcação.
- **PLANO-EXEC-02** (WARNING): 24 h após o horário, substituindo a INFO.

O alerta é de rastreabilidade, não clínico. Por isso a severidade máxima é WARNING.

## VET-20 · Anamnese estruturada (roteiro final)

São 9 seções:
1. Queixa principal (motivo, queixa, duração, evolução, sinais relatados);
2. Histórico clínico;
3. Alimentação atual;
4. Vacinação e vermifugação declaradas;
5. Histórico reprodutivo;
6. Ambiente e contato com outros animais;
7. Comportamento, fezes e urina (inclui repouso, ver VET-10);
8. Medicações em uso (inclui carência declarada);
9. Observações.

Os campos e as listas de opções estão em `anamnesis`. Todas as seções são opcionais, e o atendimento exige ao menos uma aferição, anamnese ou observação (regra 4.3).

## VET-21 · Avaliação ambiental

São 20 itens em 5 grupos: Água, Instalações, Ambiência, Pragas e vetores, Manejo. Escala: adequado (2), parcialmente adequado (1), inadequado (0), não se aplica (excluído do cálculo).

**Índice consolidado: sim.**
- Fórmula: índice = 100 × soma dos pontos ÷ (2 × itens avaliados).
- Só é calculado com pelo menos 8 itens avaliados.
- Faixas: ≥ 80 Bom; 50–79 Regular; < 50 Crítico.

**Regras:**
- **AMB-IDX-01** (WARNING): índice < 50.
- **AMB-CRIT-01** (WARNING): algum item crítico inadequado. Os itens críticos são qualidade da água, disponibilidade de água, isolamento de doentes e destino de carcaças.

O índice é por endereço e data, nunca por animal.

## VET-22 · Tratamentos e medicamentos

O **módulo completo fica fora do MVP**, porque não está no escopo 1.4. Ele é o primeiro item recomendado para a V2, por causa da carência em animais de produção. No MVP, a medicação em uso fica na anamnese e a carência de vacinas segue o VET-17. Esta é uma decisão de escopo que também cabe ao dono do produto confirmar.

## VET-23 · Protocolos específicos no MVP

- **Cólica equina (MVP "lite"):** só as regras FC-EQU-02 e COLICA-EQU-01 sobre aferições já existentes, mais a opção "Cólica" nos sinais relatados da anamnese. A motilidade por quadrante, o escore de dor e o refluxo ficam pós-MVP.
- **Mastite bovina (CMT por teto):** pós-MVP. No MVP é registrada em observação.
- **Predisposições raciais:** entram via VET-09 e VET-14.

## VET-24 · Campos para medir completude do registro

São 20 campos (lista em `completenessFields`):
- Animal: espécie, raça, sexo, nascimento, endereço, tutor, ≥ 1 identificação ativa, pelagem.
- Atendimento: motivo.
- Anamnese: queixa, apetite, comportamento, vacinas declaradas.
- Aferições: peso com método, ECC, temperatura com via, FC, FR, hidratação.
- Vacinação: ≥ 1 registro, nas espécies com protocolo.

A completude é o percentual de campos preenchidos sobre os aplicáveis.

## VET-25 · Hidratação

A tabela 4.5.5 foi confirmada. O mapeamento automático escolhe a **linha mais grave cujos critérios foram todos atendidos**:

| % | Critério |
|---|---|
| < 5 | Mucosas úmidas, turgor normal, TPC ≤ 2 s, sem enoftalmia |
| 5–6 | Mucosas pegajosas, turgor normal |
| 6–8 | Turgor diminuído e TPC entre 2 e 3 s |
| 8–10 | Turgor muito diminuído, enoftalmia e mucosas secas |
| 10–12 | Turgor muito diminuído, enoftalmia e TPC > 3 s |
| > 12 | Choque. Nunca sugerido automaticamente, porque os campos atuais não captam pulso nem consciência; só por escolha do veterinário |

**Cuidados na interpretação:**
- O turgor é pouco confiável em animais idosos, caquéticos ou obesos.
- Em grandes animais, a prega de pele é avaliada no pescoço ou na pálpebra superior.

**Alertas:**
- **HIDR-01** (WARNING): ≥ 6%.
- **HIDR-02** (CRITICAL): ≥ 10%.
- **TPC-01** (WARNING): TPC > 2 s.
- **TPC-02** (CRITICAL): TPC > 3 s.
- Aves ficam excluídas das regras de TPC.

O déficit (mL) = peso × % × 10 é informativo.

## VET-26 · Motivos de descarte de alerta

Os 13 motivos estão em `dismissReasons`:
- falso positivo por agitação, por exercício/transporte ou por calor;
- erro de aferição ou de digitação;
- normal para raça, idade ou indivíduo;
- condição crônica conhecida;
- alteração fisiológica (gestação, lactação, pós-parto);
- efeito de medicação ou sedação;
- conduta já tomada;
- alerta duplicado;
- vacina aplicada fora do sistema;
- animal vendido, transferido ou em óbito;
- outro (texto obrigatório).

O motivo escolhido alimenta a métrica de precisão das regras.

---

## Dependências de contrato para o orquestrador

`docs/modelo-dados.md` e `docs/contratos-api.md` ainda não existem. Os itens abaixo precisam de campo ou semântica nos contratos e **não foram inventados como definitivos**: o orquestrador decide.

1. **Contexto da aferição** (`REST`, `POST_EXERCISE`, `RESTRAINT_STRESS`, `HOT_ENVIRONMENT`, `POST_TRANSPORT`) em `measurement.details`. A regra de rebaixamento do VET-02 depende dele.
2. **Opções de padrão respiratório e ruído.**
   - O requisito lista 4 padrões. A proposta é: `NORMAL`, `TACHYPNEA`, `DYSPNEA`, `ABDOMINAL`, `OPEN_MOUTH` (boca aberta), `PANTING` (ofegação).
   - Ruídos propostos: `NONE`, `STRIDOR`, `STERTOR`, `WHEEZE`, `CRACKLES`.
   - BRAQ-RESP-02 e FR-PAD-01 usam esses valores.
3. **Tipos de regra além de RANGE/TREND/SCHEDULE:**
   - `COMPOSITE`: todas as condições em `params.all` no mesmo atendimento (`window: SAME_ATTENDANCE`). Também cobre o índice ambiental.
   - `CATEGORICAL`: o valor de um campo categórico está em `params.anyOf`.
   - **No JSON**, `type` só assume RANGE, TREND ou SCHEDULE, como pede o esquema. As regras compostas e categóricas usam `type: RANGE` com `params.kind` = `COMPOSITE` ou `CATEGORICAL`; sem `kind`, a regra é numérica. Se o contrato aceitar um tipo próprio, basta promover `params.kind`.
   - `anyOf` tem sempre a forma `[{field, values}]`.
4. **Semântica comum de `params`:**
   - `operator` / `threshold` / `below` / `above`: limites inclusivos ou exclusivos, conforme o operador.
   - `comparison: ABOVE_REFERENCE | BELOW_REFERENCE`: compara com `reference_range`.
   - `ageGroups`: grupos etários aos quais a regra se aplica.
   - `temperatureRoutes`: vias de temperatura aceitas.
   - `breedFlag`: filtra por raça (ex.: braquicefálica).
   - `downgradeToOnContext`: rebaixamento de severidade por contexto (VET-02).
   - `priority`: ordenação na lista de alertas.
   - **Substituição:** quando uma regra CRITICAL e uma WARNING disparam na mesma aferição e grandeza, só a mais grave vira alerta. O mesmo vale para as regras de braquicefálicos, que substituem as genéricas. Proposta: um campo `supersedes` ou a ordem por severidade.
5. **ECC:** `bcs_scale` precisa de `code`, `step`, `aptitude`, `idealMin/Max` e dos limiares. A espécie aponta para a escala pela coluna `bcsScaleCode`.
6. **Gestação por raça:** coluna opcional `breed_id` em `gestation_reference`, com precedência sobre a linha da espécie.
7. **Via da temperatura:** as regras filtram por `temperatureRoutes`, e leitura auricular não gera alerta (VET-04).
8. **Espécie:** precisa das colunas `neonateMaxDays`, `youngMaxDays`, `usesSizeClass`/`sizeClassRule`, `vaccineAlertLeadDays` e `bpAlertsEnabled`.
9. **Vacina:** precisa de `active`, `generatesSchedule`, `core`, de `intervalDaysFromPrevious` por dose e de campos de carência na aplicação (VET-17).
10. **Fórmulas de peso** (`weightFormulas`): tabela nova ou catálogo em JSON.
11. **Fora do domínio clínico:** a leitura de QR/brinco (4.6) é decisão de produto/infra e volta ao orquestrador.

## Pendências que continuam abertas

- Curvas de crescimento esperadas (4.5.1): pós-MVP.
- Escala de ECC 1–9 para bovino de corte, tabelas de fita por raça, protocolo completo de cólica e de mastite, módulo de tratamentos e medição de sono por sensor: pós-MVP.
- Confirmar no MAPA a existência de vacina registrada para coelhos e a situação atual da vacina de leishmaniose.
- Normas estaduais de brucelose (RB51) e de raiva variam: a Duda deve confirmar as de Santa Catarina. Verificar também o texto integral da Portaria SDA/MAPA 1.633/2026 e se Santa Catarina continua excluída da vacinação obrigatória contra brucelose.

## Fontes principais

- Feitosa, F. L. F. *Semiologia Veterinária: a arte do diagnóstico*, 4ª ed.
- Merck Veterinary Manual: tabelas de temperatura, FC e FR.
- Radostits et al. / Constable et al. *Veterinary Medicine*; Pugh & Baird, *Sheep and Goat Medicine*; Zimmerman et al., *Diseases of Swine*.
- Quesenberry & Carpenter, *Ferrets, Rabbits and Rodents*; *Carpenter's Exotic Animal Formulary*; Harrison & Lightfoot, *Clinical Avian Medicine*.
- WSAVA 2024 Guidelines for the Vaccination of Dogs and Cats; WSAVA Global Nutrition Guidelines 2011; AAEP Vaccination Guidelines.
- ACVIM 2018, consenso de hipertensão (Acierno et al.); ACVIM 2019, consenso de MMVD (Keene et al.).
- Henneke et al. 1983; Laflamme 1997; Edmonson et al. 1989; Russel et al. 1969; Carroll & Huntington 1988.
- MAPA: IN SDA 10/2017 (PNCEBT); IN 05/2002 alterada pela IN 41/2020 (PNCRH); OMSA, maio de 2025 (status de aftosa); suspensão da Leish-Tec (maio de 2023).
- DiBartola, *Fluid, Electrolyte and Acid-Base Disorders*, 4ª ed.

---

## Decisões da revisão de implementação

Decisões tomadas na revisão de `develop` em `136e7ed` (ver `docs/revisao-veterinaria.md`). Todas são **provisórias**, pendentes de validação da Duda, e entram com `validated=false`.

Elas cobrem dois casos:
- lacunas que o desenvolvimento preencheu sem decisão veterinária;
- novas versões propostas de decisões anteriores.

As linhas VET-xx acima não foram reescritas: onde houver conflito, vale a nova versão proposta aqui depois de validada. Mudança de regra ou de semente exige novo changelog (901-...), nunca edição do 900.

| ID | Tema | Decisão | Valores | Fonte | Confiança | Impacto no sistema |
|---|---|---|---|---|---|---|
| REV-01 | Contador de FC/FR | Valor = toques × 60 ÷ segundos efetivamente contados. `countSeconds` grava o tempo real. "Usar valor" fica bloqueado com menos de 10 s | Janelas de 15, 30 e 60 s. Padrão: FC 15 s; FR 30 s em pets e 60 s em equino, bovino, ovino, caprino e suíno | Feitosa (semiologia: contagem em 1 min ou fração); skill vet-clinical-rules | Alta (fórmula), média (janelas) | `utils/contagem.ts`, `ContadorBatidas.vue` |
| REV-02 | Fluxo da hidratação | Fluxo: o veterinário marca os sinais observados, o sistema sugere a faixa e o veterinário confirma o percentual. Nenhum sinal tem valor padrão ("não avaliado"). TPC só se medido, em campo próprio e opcional. Uma aferição por avaliação, gravada na confirmação | – | VET-25; DiBartola | Alta | `SeletorHidratacao.vue`, `afericao.ts`, `NovoAtendimentoView.vue` |
| REV-03 | Níveis e percentual da hidratação (nova versão do VET-25) | Níveis: "Sem desidratação detectável" (< 5%), "Leve" (5–6%), "Moderada" (6–8%), "Grave" (8–12%), "Choque" (> 12%, só manual). A faixa < 5% grava 0% e não tem déficit. Nas demais, sugerido e confirmado usam o ponto médio. Sem TPC informado, faixa que exige TPC nunca é sugerida; se nada casar, não há sugestão | 0; 5,5; 7; 9; 11; 13,5 % | DiBartola, 4ª ed.; Feitosa | Média | `HydrationRules.suggest/suggestedPercent`; `afericao.ts` |
| REV-04 | Sugestão do limite rígido | Precisão da grandeza: peso com 3 casas; temperatura e TPC com 1 casa; FC e FR inteiras. Temperatura, TPC, FC e FR testam ÷10. Peso testa ÷10, ÷100 e ÷1000 e só sugere com pesagem anterior: o resultado mais próximo dela, dentro de ±30%. Sem pesagem anterior, peso não tem sugestão | `suggestion_divisors`: TEMPERATURE/CRT/HEART_RATE/RESPIRATORY_RATE {10}; WEIGHT {10,100,1000} | Decisão PetLives | Média | `HardLimitRules.suggestion`; semente 901 de `hard_limit` |
| REV-05 | Correção e alertas derivados | Correção de aferição resolve pelo sistema todos os alertas ativos derivados da versão anterior: RANGE, TREND da pesagem e COMPOSITE do atendimento que usou a grandeza. Depois reavalia com a versão nova | – | Regra de ouro 3; VET-05/08 | Alta | `AlertRepository`, `AlertEngine.onMeasurement` |
| REV-06 | Perda de peso no periparto (nova versão do VET-05) | Exclusão a partir do último BIRTH **ou ABORTION**. Cão e gato: 30 dias. Coelho: 14 dias. Ruminantes e suínos: 60 dias. Égua: 30 dias. Pesagem anterior ao último parto ou aborto nunca é base para pesagem posterior a ele | `excludeDaysAfterParturition`: CAN 30, FEL 30, COE 14 (demais mantidos) | Johnston, Root Kustritz & Olson, *Canine and Feline Theriogenology*; WSAVA | Média | Regras PESO-CAN/FEL/COE v2; `AlertEngine.daysSinceParturition` |
| REV-07 | Puerpério e lactação | Puerpério (`postpartum_days`): bovino 45; equino, ovino e caprino 30; suíno, cão e gato 21; coelho 7. Lactação presumida máxima sem desmame registrado: bovino 300, equino 180, ovino 90, caprino 120, suíno 28, cão e gato 56, coelho 42 dias; depois, status "Vazia" com a nota "lactação presumida encerrada". Parto sem crias vivas em cão, gato, coelho, suíno e equino: "Vazia" após o puerpério. Ruminantes seguem lactantes (ordenha) | Ver decisão | Noakes, *Arthur's Veterinary Reproduction*; Pugh & Baird; Johnston | Média (puerpério), baixa (durações de lactação) | `gestation_reference.postpartum_days`; campo novo `lactation_max_days` (dependência de contrato, orquestrador) |
| REV-08 | Próxima dose de série por idade | Próxima dose = o maior valor entre nascimento + idade do passo e aplicação + 14 dias. Sem nascimento: aplicação + (idade do próximo passo − idade do passo aplicado) semanas, com mínimo de 14 dias | Intervalo mínimo entre doses: 14 dias | WSAVA 2024 | Média | `VaccinationRules.nextDoseDate` |
| REV-09 | Vacina inativa e lote vencido | Vacina inativa: registro aceito, sem agenda, com aviso "vacina inativa no catálogo" (aplica o VET-16). Lote vencido: registro aceito com aviso e observação obrigatória, porque o prontuário guarda o fato | – | VET-16; decisão PetLives | Média | `VaccinationService` (hoje bloqueia) |
| REV-10 | Severidade da agenda vacinal na interface | A vencer = INFO; atrasada = WARNING; mais de 30 dias = WARNING com a orientação da VAC-AGENDA-03. Nunca CRITICAL. A severidade vem da regra do banco | – | VET-15; regra de ouro 6 | Alta | `utils/agenda.ts`, `utils/formatacao.ts` |
| REV-11 | Substituição entre estágios | O alerta do estágio seguinte resolve pelo sistema o anterior, no mesmo sujeito ou atendimento, com a nota "Substituído por <código>": VAC-AGENDA-02 resolve a 01; a 03 resolve a 02; PLANO-EXEC-02 resolve a 01; COLICA-EQU-01 resolve a FC-EQU-02 do mesmo atendimento | – | VET-08; VET-15; VET-19 | Alta | `AlertScheduleService`, `AlertEngine` |
| REV-12 | FC-EQU-02 e exercício (nova versão do VET-08) | Com contexto POST_EXERCISE, FC-EQU-02 rebaixa para WARNING. Nos outros contextos continua CRITICAL. COLICA-EQU-01 nunca rebaixa | `downgradeToOnContext: {severity: WARNING, contexts: [POST_EXERCISE]}` | Reed, Bayly & Sellon (recuperação da FC pós-exercício) | Média | Regra FC-EQU-02 v2 |
| REV-13 | Pressão arterial: idade e número de leituras (complementa o VET-07) | Regras PA-CAN e PA-FEL só para ADULT e YOUNG. Com menos de 3 leituras válidas após o descarte, o alerta dispara (critério conservador) e o `summary` informa "(n leituras)" | `ageGroups: [ADULT, YOUNG]`; mínimo recomendado de 3 leituras | ACVIM 2018 (Acierno et al.) | Média | Regras PA v2; `AlertText` |
| REV-14 | Execução do plano: atraso e adesão (complementa o VET-19) | "Atrasada" só depois de 60 min de tolerância. Cor INFO até 24 h e WARNING depois. Na adesão, PARCIAL vale 0,5 | Tolerância de 60 min; PARCIAL = 0,5 | Decisão PetLives | Média | `FeedingRules.state/adherencePercent`; `utils/agenda.ts` |
| REV-15 | Peso × faixa adulta da raça | A comparação com a faixa da raça é só informativa ("Fora da faixa de peso adulto da raça"). Não usa o cartão "Sinalização de apoio" nem gera alerta. Sobrepeso e magreza são avaliados pelo ECC | – | WSAVA Nutritional Assessment | Média | `ReferenceResolver` (status do peso) e tela do atendimento |
| REV-16 | Carência leite × carne (complementa o VET-17) | Exibir duas datas separadas: "Carência leite até dd/mm" e "Carência carne até dd/mm" | – | Decisão PetLives | Alta | `VaccinationRules.withdrawalEnd`; cabeçalho do animal |
| REV-17 | Terminologia | Ruídos: STRIDOR = estridor; STERTOR = ronco (estertor de vias aéreas superiores); WHEEZE = sibilo; CRACKLES = crepitação (estertores crepitantes). FR em "mpm" em todo lugar. Peso: VISUAL_ESTIMATE = "Estimativa visual"; FORMULA = "Fórmula (medidas)". Reprodução: "Coberta ou inseminada, aguardando diagnóstico". ECC sempre com a escala ("3/9") | – | Feitosa | Alta | `AlertText.kt`, `afericao.ts`, `reproducao.ts` |
| REV-18 | TPC da hidratação | O alerta TPC-01/02 vem da aferição CRT. O `crtSeconds` da hidratação só alimenta a sugestão de faixa e a COLICA-EQU-01, quando não houver aferição CRT no atendimento. Evita alerta duplicado | – | Decisão PetLives | Média | `MeasurementFact.valueOf("CRT")` |
