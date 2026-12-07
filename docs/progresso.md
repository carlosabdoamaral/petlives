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

Pendências do portal:
- Avaliação ambiental só é alcançável pelo formulário de empresa (ADMIN); falta um ponto de entrada para o Veterinário (lista de endereços do escopo).
- Relatórios (G1) para TUTOR não estão no portal; a área do tutor cobre o que ele vê dos próprios animais.
- Lacunas de contrato da frente de cadastros: histórico de versões de catálogo via K1 `includeRetired`; reativação por PATCH `active`; G2 sem `companyId`; formatos de V2, F2, F5 a confirmar no backend; vocabulário de `index.band` (M2/M3) a fixar.
