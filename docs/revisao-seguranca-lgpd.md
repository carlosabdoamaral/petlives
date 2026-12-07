# Revisão de segurança e LGPD (develop @ 136e7ed)

Revisor: `revisor-seguranca-lgpd`. Escopo: backend (`backend/src/main/kotlin`, changelogs, `application.yml`, SecurityConfig, JWT, refresh, lockout, CORS), CSP (`frontend/vite.config.ts`, `frontend/nginx.conf`), `docker-compose.yml`, `.env.example`, `.gitignore` e sessão do portal (`api.ts`, `auth.ts`, `SessaoStore.ts`). Regras de ouro 1, 2, 3 e 9 e OWASP API Top 10.

Contagem: crítica 0 · alta 1 · média 3 · baixa 2.

## Achados

### 1. ALTA: a exportação para dados leva nome de pessoa e texto livre (regra de ouro 9, RF-B09)
- Arquivo: `backend/src/main/kotlin/com/carlosamaral/petlives/dataexport/domain/ExportRules.kt:33-56`
- Problema: `DROPPED_EVERYWHERE` remove só `note`, `notes`, `dismiss_note`, `resolution_note` e `correction_reason`. As tabelas abaixo são exportadas sem `drop`, e as colunas seguintes saem em claro (schema em `050`–`090-*.sql`):
  - `reproductive_event.technician_name` (VARCHAR 150: nome de uma pessoa física), `sire_external_name`, `sire_external_registry`;
  - `encounter.reason`, `anamnesis.free_text` e `anamnesis.answers` (JSONB com respostas digitadas);
  - `feeding_plan_version.instructions` e `change_reason`, `feeding_execution.not_done_reason`;
  - `environment_assessment.overall_note`, `animal.markings_description`, `coat_history.markings_description`.
  O KDoc do próprio arquivo promete "nenhum texto livre de observação".
- Cenário: o veterinário registra a inseminação com `technicianName = "João da Silva"` e escreve "tutora Maria (48 9xxxx) relatou..." em `anamnesis.free_text`. O job semanal `POST /api/admin/v1/data-exports` grava os dois textos em claro no arquivo pseudonimizado, que vai para o time de dados ou para a IA.
- Correção mínima: incluir `technician_name`, `sire_external_name`, `sire_external_registry`, `reason`, `free_text`, `instructions`, `change_reason`, `not_done_reason`, `overall_note` e `markings_description` em `DROPPED_EVERYWHERE` (ou no `drop` de cada tabela). Exportar de `anamnesis.answers` só as chaves de escolha fechada do template, ou removê-lo. Criar um teste em `ExportRules` que falhe se alguma coluna `TEXT` ou `VARCHAR(>=100)` de tabela exportada não estiver na lista de removidas ou na lista de permitidas.

### 2. MÉDIA: não há limite de taxa em login e forgot-password, e o bloqueio revela quais e-mails existem (API4/API2)
- Arquivos: `backend/src/main/kotlin/com/carlosamaral/petlives/identity/application/AuthService.kt:58-85` e `:144-149`. Não existe rate limit no backend (nenhum filtro ou bucket) nem em `frontend/nginx.conf` (sem `limit_req`).
- Problema:
  - (a) O bloqueio é só por conta: 5 falhas bloqueiam por 15 min, e não há limite por IP. Isso permite password spraying ilimitado (1 tentativa em cada uma de N contas) e travar qualquer conta conhecida a cada 15 min.
  - (b) Um e-mail inexistente sempre responde `invalid-credentials`. Um e-mail existente responde `account-locked` com `lockedUntil` na 5ª falha. Cinco requisições bastam para saber se o e-mail tem conta (enumeração).
  - (c) `forgot-password` não tem limite: dá para inundar a caixa de um usuário com e-mails. O envio SMTP é síncrono só quando o e-mail existe, então o tempo de resposta também revela se a conta existe.
- Cenário: um script testa `Senha@2026` em 500 e-mails da empresa, sem limite. Depois faz 5 tentativas por e-mail para filtrar quais existem e trava as contas dos veterinários durante uma campanha de campo.
- Correção mínima: limite por IP e por `emailHash` em `/auth/login` e `/auth/forgot-password` (ex.: `limit_req_zone` no nginx com 10 r/min por IP para `/api/*/v1/auth/`, mais um contador em `login_attempt` por `ip_hash`, que já é gravado). Para e-mail inexistente, simular a mesma contagem de bloqueio. Enviar o e-mail de redefinição de forma assíncrona (fila ou `@Async`).

### 3. MÉDIA: tokens de acesso (24 h) e refresh (8 dias) ficam no localStorage, e o logout não invalida o token de acesso
- Arquivos: `frontend/src/services/armazenamento.ts:15`, `frontend/src/stores/SessaoStore.ts:184` (`gravar(CHAVE_SESSAO, …)`), `backend/src/main/resources/application.yml:54` (`access-token-hours: 24`), `AuthService.kt` `logout` (só revoga a família do refresh).
- Problema: qualquer XSS ou extensão maliciosa lê o par de tokens. O access JWT continua válido por até 24 h depois do logout, porque o filtro só confere o status do usuário e `pwdAt`. A detecção de reuso do refresh existe e está correta (`revokeFamily`), mas ela não pega o token de acesso já roubado.
- Cenário: uma dependência comprometida no bundle lê `localStorage['petlives.sessao.v1']` e envia os dados para fora. O atacante fica com acesso ADMIN por 24 h, mesmo depois de o usuário clicar em "Sair".
- Correção mínima: reduzir `ACCESS_TOKEN_HOURS` para 1 no padrão e no `.env.example` (o portal já renova sozinho em 401). Guardar o refresh token em `sessionStorage` (ou, idealmente, em cookie `HttpOnly; Secure; SameSite=Strict` no path `/api/web/v1/auth`). Opcional: claim `jti` + `sid` ligado à família do refresh e conferido no `JwtAuthenticationConverter`, para o logout derrubar o access também.

### 4. MÉDIA: os cabeçalhos de segurança do nginx somem em `/index.html` e `/assets/`, e o SPA pode ser carregado em iframe (clickjacking)
- Arquivo: `frontend/nginx.conf:8-10` e `:20-21`
- Problema: no nginx, um `add_header` dentro de um `location` anula todos os `add_header` herdados do `server`. `location = /index.html` e `location /assets/` declaram `Cache-Control`, então essas respostas saem sem `X-Frame-Options`, `X-Content-Type-Options` e `Referrer-Policy`. Toda rota do SPA cai em `try_files … /index.html` e é atendida por `location = /index.html`, então a página inteira fica sem `X-Frame-Options`. A CSP vai em `<meta>` (`vite.config.ts:7-16`), e `<meta>` não aceita `frame-ancestors`, então nada impede o enquadramento. Também falta `Strict-Transport-Security`.
- Cenário: um site externo carrega `https://portal/…/usuarios` em iframe transparente e induz o ADMIN logado a clicar em "Anonimizar" ou "Desativar".
- Correção mínima: repetir os três `add_header … always` dentro de cada `location` que define `add_header` (ou usar `include security-headers.conf`). Enviar a CSP como cabeçalho HTTP no nginx, com `frame-ancestors 'none'`, e adicionar `Strict-Transport-Security` quando servido em HTTPS.

### 5. BAIXA: o `.env.example` ativa o contexto `dev`, que cria um ADMIN com senha pública
- Arquivos: `backend/.env.example:16` (`LIQUIBASE_CONTEXTS=default,dev`) e `backend/src/main/resources/db/changelog/changes/905-seed-admin.sql:3-9`, que cria `admin@petlives.local` com a senha documentada no comentário.
- Cenário: quem copia o `.env.example` para o servidor de homologação ou produção sobe a API com um ADMIN global cuja senha está no repositório.
- Correção mínima: deixar `LIQUIBASE_CONTEXTS=default` no `.env.example`, com o `dev` apenas comentado e explicado. Além disso, recusar a subida (`check` no startup) quando o contexto `dev` estiver ativo junto com `APP_URL` diferente de `localhost`.

### 6. BAIXA: o salt de pseudonimização não tem tamanho mínimo validado
- Arquivo: `backend/src/main/kotlin/com/carlosamaral/petlives/shared/security/Pseudonymizer.kt:7` (o KDoc pede hex com 64 caracteres, mas nada valida isso; o `JwtService` valida o segredo dele com `check(bytes.size >= 32)`).
- Cenário: `PSEUDONYMIZATION_SALT=petlives` é aceito. Com um salt curto e previsível, os HMAC de `tutor_id` e `created_by` na exportação, e de e-mail e IP em `login_attempt`, podem ser revertidos por dicionário.
- Correção mínima: `check(props.pseudonymizationSalt.length >= 32)` no `init` do `Pseudonymizer`, com mensagem igual à do JWT, e o comando `openssl rand -hex 32` no `.env.example`.

## Verificado e sem achado
- Escopo (regra 1): todas as leituras e escritas por id passam por `ScopeService` (`requireAnimal`/`requireAddress`/`animalFilter`): encounter (`scopedEncounter`), measurement e anamnesis (correção revalida `previous.animalId`), vaccination, reproduction (`sireAnimalId` checado com `canSeeAddress`, `encounterBelongsToAnimal`), nutrition (`findPlan` com escopo, `planItemId` → `requireAnimal(item.animalId)`), environment, alerts (`scopeFilter`), genealogia (ascendentes fora do escopo só com nome e espécie), histórico (N11), pull do sync (tutor: OBSERVER vazio, TUTOR só o próprio).
- Observador (regra 2): `AnimalService` omite o tutor, `AuthorRefs.byIds(…, isObserver)` omite autores TUTOR, alertas usam `redactTutors`, e `alert.summary` não leva PII.
- Auditoria: `TutorSpecs.masked` e `CompanySpecs.masked` gravam `{"changed": true}`, e `/api/admin/v1/**` é exclusivo de ADMIN no `SecurityConfig`.
- SQL: não há interpolação de entrada do usuário. Ordenação via `SortSpec` em lista branca, cursor parametrizado, LIKE com escape.
- Logs só registram nome de classe de exceção e contagens. `include-stacktrace: never`. Senhas em BCrypt com hash fictício contra timing. JWT HS256 com segredo de no mínimo 32 bytes, `iss`/`aud`, `pwdAt` invalida tokens após troca de senha. Refresh opaco guardado em SHA-256, com rotação e revogação da família no reuso. CORS com origens explícitas e `allowCredentials=false`.
- Anonimização (P2): limpa nome, telefone e e-mail do tutor, inativa e renomeia o usuário TUTOR, e revoga refresh e reset. `.gitignore` cobre `.env`. Nenhum segredo real encontrado no repositório.
