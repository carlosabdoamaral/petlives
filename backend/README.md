# PetLives backend

Kotlin + Spring Boot 4 (Java 21), PostgreSQL 16, Liquibase (changelogs em SQL), Spring Security com JWT.
Monólito modular em `com.carlosamaral.petlives`: `shared`, `identity`, `organization`, `registry`, `catalog`
(os demais módulos entram nas próximas fases). Dentro de cada módulo: `domain` (sem Spring), `application`,
`adapter/web`, `adapter/persistence`.

## Como rodar

1. Copie `.env.example` para `.env` e preencha. `JWT_SECRET` precisa de pelo menos 32 bytes em base64
   (`openssl rand -base64 48`); `DB_PASSWORD` e `PSEUDONYMIZATION_SALT` são aleatórios. O `.env` é ignorado pelo git.
2. Suba o Postgres: `docker compose up -d`. Se a porta 5432 estiver ocupada, defina `DB_PORT` e ajuste `DB_URL` no `.env`.
   Se outro projeto seu usa uma pasta chamada `backend`, passe `-p petlives` para o compose não confundir os projetos.
3. Carregue o `.env` no shell, porque `spring-boot:run` não lê o arquivo:
   `set -a; . ./.env; set +a; ./mvnw spring-boot:run` (porta 8080; troque com `SERVER_PORT`).
4. Com `LIQUIBASE_CONTEXTS=default,dev`, a migração 905 cria o administrador de desenvolvimento
   `admin@petlives.local` com a senha `petlives-dev`. Nunca use o contexto `dev` em produção.

Prefixos: `/api/web/v1`, `/api/mobile/v1`, `/api/admin/v1`. Erros em RFC 7807 (`application/problem+json`).
O cabeçalho `X-Correlation-Id` é aceito, gerado quando falta, devolvido e propagado ao log (JSON).

## Testes

`./mvnw test`. Precisa de Docker (Testcontainers sobe um Postgres 16).

Base de integração: estenda `AbstractIntegrationTest` (`src/test/kotlin/.../support`).
- Todas as classes compartilham um único contexto Spring e um único Postgres (`PostgresTestConfig`, `@ServiceConnection`).
  Por isso: sem propriedades por classe, sem `@DirtiesContext`, sem `@MockitoBean`.
- Sem truncar tabelas. Cada teste cria dados únicos com o `fx` (`TestFixtures`): `fx.admin()`, `fx.vet(companies, addresses)`,
  `fx.observer(...)`, `fx.tutorUser(...)`, `fx.company()`, `fx.address()`, `fx.tutor()`, `fx.animal()`.
- Chamadas: `get`, `post`, `patch`, `put`, `delete` (usuário de teste já traz o token). Resposta `Resp`:
  `expect(status)`, `expectProblem(status, slug)`, `errorCodes()`, `get(campo)`.
- E-mails saem por `CapturingEmailGateway` (`mail.lastTo`, `mail.lastTokenTo`).
- Nomes de teste com crases não podem conter `:`.

## Catálogo clínico (seed)

A migração 900 é gerada por `scripts/gerar_seed_catalogo.py` a partir de `docs/semente-clinica.json`:
`PYTHONUTF8=1 python backend/scripts/gerar_seed_catalogo.py`. Regras de alerta e faixas entram com `validated=false`
até a validação veterinária. Não existe seed de cores de pelagem.

## Regras que o código garante

Escopo = empresa ∩ endereço do vínculo, em toda consulta e escrita (`ScopeService`). Observador nunca recebe dados
pessoais de tutor (o backend omite). Cadastros usam last-write-wins por campo com `baseVersion` (409 `field-conflict`).
Catálogos usam `baseVersion` como trava otimista (409 `version-conflict`). Exclusão lógica (`deleted_at`).
Auditoria mascara campos pessoais como `{"changed": true}`.

## Lacunas conhecidas (fase 1)

- `activeAlerts` sempre 0, `hasActiveAlerts=true` devolve vazio, `reproductiveStatus` nulo, `openConflicts` vazio,
  `openSyncConflicts` 0: dependem dos módulos de alertas, reprodução e sync.
- Documento de empresa valida só a quantidade de dígitos (CNPJ 14, CPF 11), sem dígito verificador.
- `speciesId` de raças, cores e vacinas não é editável por PATCH (integridade).
- Animais criados por ADMIN ou VET contam como validados; N6 devolve 422 `already-validated` para eles.
- Genealogia: ascendentes precisam estar no escopo; nós fora dele voltam com `sex`, `birthDate` e `breedName` nulos.
  Mudar sexo ou nascimento de um ascendente não revalida os descendentes.
- K6 em `coat-colors` e `foods` devolve 400 (`NOT_SUPPORTED`).
