# Andamento

## Backend fundação

Entregue pelo dev-backend-kotlin: módulos `shared`, `identity` (A1 a A6, U1 a U6), `organization` (C1 a C5, D1 a D5, W1, W2),
`registry` (T1 a T5, N1 a N11, histórico) e `catalog` (K1 a K8, W3, W4, Y1), migrações Liquibase 001, 010, 020, 030, 040, 120,
900 (seed) e 905 (administrador de desenvolvimento), testes unitários e de integração com Testcontainers, e `backend/README.md`.
Verificado: a aplicação sobe contra o Postgres do docker compose e o login do administrador semeado responde 200.

Lacunas e desvios a decidir (ver também `backend/README.md`):
- Alertas, reprodução e sync ainda não existem: `activeAlerts` 0, `hasActiveAlerts=true` vazio, `reproductiveStatus` nulo,
  `openConflicts` vazio, `openSyncConflicts` 0.
- Documento de empresa sem dígito verificador.
- Cores de pelagem não têm seed; faltam na semente clínica.
- Animais criados por ADMIN ou VET são validados por definição; N6 só serve a animais criados por TUTOR.
- `completeness` usa os rótulos crus do seed (por exemplo `animal.species`).
- `speciesId` de raças, cores e vacinas não é editável por PATCH.
- Filtro `tutorId` em N1 devolve 400 para OBSERVER.
- Docker (resolvido): os composes fixam `name: petlives-dev` (backend) e `name: petlives` (raiz), sem colidir com o projeto `backend` da Intranet CIS.

## Portal: frentes mescladas

- Painel, alertas, agenda, conflitos e lista de atendimentos (14 lacunas de contrato no `frontend/README.md`).
- Cadastros, catálogos, auditoria, LGPD, relatórios e área do tutor.
- Ajustes do orquestrador: paginador tolerante a página malformada absorvido em `services/api.ts`; Tutores liberado ao Veterinário (contrato T1–T5).

Integração das frentes (portal):
- Alertas da ficha do animal consolidados em `LinhaAlerta`, `ModalDescartarAlerta` e `services/alertas.ts` (`ModalAlerta` removido), com interface otimista.
- Correções R3 a R6 no portal (vacina, evento reprodutivo, execução alimentar, avaliação ambiental) sobre a casca `ModalCorrigirRegistro`; motivo de 5 a 500 caracteres em uma só regra.
- Ponto de entrada da avaliação ambiental: `/avaliacoes-ambientais` (ADMIN, VET, OBSERVER) e item de menu "Avaliação ambiental"; a tela do endereço passou a abrir ao Observador (somente leitura).
- Helpers duplicados entre as três frentes removidos (F7, `/catalogs`, W2, tipos de alerta e execução).
- Lacunas: `VaccinationDto` sem `doseProtocolId` e `encounterId` (R3 reescolhe a dose no catálogo e omite o encontro); M2 sem ordem documentada (mais recente escolhida no cliente); listagens das abas podem não trazer a versão original.

Pendências do portal:
- Relatórios (G1) para TUTOR não estão no portal; a área do tutor cobre o que ele vê dos próprios animais.
- Lacunas de contrato da frente de cadastros: histórico de versões de catálogo via K1 `includeRetired`; reativação por PATCH `active`; G2 sem `companyId`; formatos de V2, F2, F5 a confirmar no backend; vocabulário de `index.band` (M2/M3) a fixar.

## Portal: correções da revisão veterinária (frontend)

Aplicadas no portal: R-01, R-02, R-03, R-06, R-07, R-09, R-15 (parte do frontend), R-18 (parte do frontend) e T-02, T-03, T-04 (ver `docs/revisao-veterinaria.md` e REV-01, 02, 03, 10, 14, 17).

Dependências do backend (lacunas de contrato, não resolvidas no frontend):
- Hidratação: o portal agora envia em `details` só os sinais que o veterinário marcou (`skinTurgor`, `mucousMembranes`, `enophthalmos`, `crtSeconds`); sem sinal marcado, `details` vai vazio. O backend (`ClinicalRules.kt`, validação de `HYDRATION`) ainda exige os três primeiros (400 `REQUIRED`); precisa aceitá-los como opcionais ("não avaliado") para a escolha só do nível funcionar.
- Hidratação: o portal grava 0% na faixa < 5% e o ponto médio nas demais (REV-03); `HydrationRules.suggestedPercent` (mínimo da faixa) e o déficit de 0% precisam acompanhar.
- Contador: `countSeconds` agora leva os segundos efetivamente contados (decimal com 1 casa, por exemplo 7 ou 12,3), e janelas de 15, 30 e 60 s.
- Execução do plano e adesão: o portal já aplica a tolerância de 60 min e a cor INFO até 24 h sobre `state`/`lateMinutes`; a adesão exibida é a `adherencePercent` da API (a regra PARCIAL = 0,5 é do backend, REV-14).
- Ficam no backend: T-01, T-05, T-06, T-07 e o resumo textual de R-15 (gravar datas, não "há N dias").
