# Decisões técnicas (ADRs)

Cada decisão tem contexto, decisão e consequência. Decisões clínicas ficam em `decisoes-veterinarias.md`.

## ADR-001 · Portal web em Vue 3 em vez de Angular (2026-12-06)
- Contexto: a documentação (§9.2) previa Angular. O dono pediu Vue, seguindo a stack da Intranet CIS.
- Decisão: Vue 3 + TypeScript + Vite, componentes em classes (vue-facing-decorator), stores singleton sem Pinia, Vitest.
- Consequência: mesma base de conhecimento da Intranet CIS; a seção 9.2 da documentação passa a valer com Vue no lugar de Angular.

## ADR-002 · App mobile Flutter fica para a fase 2 (2026-12-06)
- Contexto: escopo desta entrega definido pelo dono como backend + portal Vue.
- Decisão: o backend já implementa `/api/mobile/v1` (login, catálogos, sync push/pull idempotente por cursor) para o app consumir depois. O portal também permite registrar atendimento (padrões das telas 1B/1C) para o piloto funcionar sem o app.
- Consequência: o funcionamento offline total (SQLite, outbox no aparelho) só chega com o Flutter.

## ADR-003 · Idioma do código em inglês, interface em português (2026-12-06)
- Contexto: §9.3 manda código em inglês; a Intranet CIS usa nomes em português.
- Decisão: código, tabelas e colunas em inglês (ex.: `reference_range`, `server_seq`, `event_at`). Interface, mensagens de erro ao usuário e documentação em pt-BR.
- Consequência: mapeamento do glossário em `docs/modelo-dados.md`.

## ADR-004 · Aferição em tabela única com JSONB (2026-12-06)
- Decisão: tabela `measurement` com `type`, `numeric_value`, `unit`, `method`, `details JSONB`, `previous_version_id`, `correction_reason`. Segue o modelo aprovado no §9.6.

## ADR-005 · Identificadores UUID v7 gerados no cliente (2026-12-06)
- Decisão: o backend aceita o UUID enviado pelo cliente (validando formato) e gera UUID v7 quando ausente. `server_seq` (sequência global `BIGSERIAL`) é o cursor do pull.

## ADR-006 · Autenticação própria com JWT (2026-12-06)
- Decisão: Spring Security, senha com BCrypt, token de acesso de 24 h, refresh de 8 dias com rotação e revogação em tabela, bloqueio após 5 tentativas falhas por 15 min. Recuperação de senha por e-mail via SMTP (Gmail) configurável por variável de ambiente.

## ADR-007 · Observabilidade e infraestrutura nesta entrega (2026-12-06)
- Decisão: docker compose local (Postgres, backend, frontend), GitHub Actions com build e testes, Actuator health, logs JSON com correlação. ELK, SonarQube, Traefik, Azure, Databricks e IA ficam como itens seguintes; a exportação incremental pseudonimizada (RF-B09) é entregue como job que gera arquivos.

## ADR-008 · Paginação por cursor em todas as listagens (2026-12-06)
- Contexto: §9.4 pede cursor nas listagens grandes; os CRUDs admin poderiam usar página/tamanho. Ter dois estilos duplica componentes no portal.
- Decisão: todas as listagens usam `cursor` opaco + `limit` (padrão 20, máx. 100) + `q`/`sort` declarados por rota, e respondem `Page<T> { items, nextCursor, totalCount }`. O pull do sync é a única exceção: cursor numérico `server_seq`.
- Consequência: um só componente de lista no portal ("carregar mais"). `totalCount` alimenta "Carregar anteriores (43)". Não há salto para uma página arbitrária, o que basta para o volume do piloto.

## ADR-009 · Versão por campo em JSONB nos cadastros (2026-12-06)
- Contexto: §5.3 e regra de ouro 7 pedem LWW por campo com detecção de conflito em `company`, `address`, `tutor` e `animal`.
- Decisão: coluna `field_versions JSONB` com `{campo: {v, at, by}}`, em que `v` é a `version` da linha na última escrita do campo. Uma escrita traz `baseVersion` e os campos alterados. Há conflito quando `field_versions[campo].v > baseVersion` e o valor novo difere do atual. No sync, o servidor aplica os campos sem conflito e grava `sync_conflict` para os demais, mantendo o valor do servidor. No portal (online), responde 409 `field-conflict` sem aplicar nada.
- Consequência: não exige tabela de histórico por campo nem colunas extras por atributo. Conflito só aparece quando o mesmo campo muda dos dois lados.

## ADR-010 · Linha do tempo por visão UNION, sem tabela de projeção (2026-12-06)
- Contexto: a ficha (tela 3A) mostra eventos de várias tabelas clínicas em ordem cronológica, com autoria e versões originais.
- Decisão: a visão `animal_timeline_v` faz `UNION ALL` das versões vigentes (atendimento agrupando suas aferições e anamnese, vacinação, evento reprodutivo, execução e versão de plano, pelagem). A paginação usa a chave `(event_at DESC, record_id DESC)`. O serviço carrega em lote os detalhes e a cadeia `previous_version_id` de cada item.
- Consequência: nada a manter em sincronia e sempre consistente. Se a latência passar de 500 ms (p95), o caminho é materializar a visão.

## ADR-011 · Ocorrências do plano alimentar calculadas, não materializadas (2026-12-06)
- Contexto: cada ocorrência prevista vira um item de checklist (§4.5.12), inclusive offline.
- Decisão: as ocorrências são derivadas de `valid_from..valid_to × schedule_times`; só a execução é gravada. Idempotência por `UNIQUE (plan_item_id, scheduled_at) WHERE previous_version_id IS NULL`.
- Consequência: nova versão do plano não exige regerar linhas, e o app calcula o mesmo checklist offline. Aderência e pendências são consultas sobre a janela.

## ADR-012 · Pull seguro com `server_txid` (2026-12-06)
- Contexto: `server_seq` vem de uma sequência. Uma transação lenta pode gravar uma seq menor e só confirmar depois que o cliente já avançou o cursor, e essa mudança seria pulada.
- Decisão: o gatilho grava também `server_txid = pg_current_xact_id()`. O pull só devolve linhas com `server_txid < pg_snapshot_xmin(pg_current_snapshot())`, ou seja, de transações que já não estão em andamento. O mesmo limite vale como marca d'água da exportação (RF-B09).
- Consequência: nenhuma mudança é perdida no pull, ao custo de uma coluna `xid8` por tabela sincronizável.

## ADR-013 · Tutor pertence a uma empresa (2026-12-06)
- Contexto: o escopo é por endereço, mas o tutor é cadastrado antes do animal e pode ter animais em mais de um endereço.
- Decisão: `tutor.company_id` é obrigatório. VET vê um tutor quando ao menos um animal dele está nos seus endereços. Tutor ainda sem animal fica visível na empresa vinculada, para permitir cadastrar e depois vincular. ADMIN vê todos. O animal só aceita tutor da mesma empresa do seu endereço. O usuário `TUTOR` liga-se ao registro por `app_user.tutor_id` e vê só animais com `tutor_id` igual ao seu, dentro dos seus endereços.
- Consequência: um tutor com animais em duas empresas tem dois registros, um por empresa. Isso é aceitável no piloto e simplifica a anonimização por empresa.

## ADR-014 · Deduplicação de alertas ativos por `dedup_key` (2026-12-06)
- Contexto: as regras de tendência e de agenda rodam em job e após o sync, e não podem gerar alertas repetidos.
- Decisão: cada alerta tem `dedup_key` (faixa: regra+aferição; tendência: regra+animal; agenda: regra+assunto[+ocorrência]) com índice único parcial enquanto `OPEN`/`ACKNOWLEDGED`. O servidor é a fonte de verdade dos alertas: os alertas que o app calcula offline servem só para exibição em campo e são recalculados no push.
- Consequência: reprocessar é idempotente. Depois que o alerta é resolvido ou descartado, a condição pode disparar um novo.

## ADR-015 · Versionamento de correções e de catálogos clínicos (2026-12-06)
- Contexto: a regra 3 vale para todo registro clínico, não só para a aferição (ADR-004). Os catálogos clínicos precisam ser versionados e rastreáveis (regra 6).
- Decisão:
  - As colunas `previous_version_id`, `correction_reason`, `divergent_correction` e `rejected_by_conflict_id` existem em `measurement`, `anamnesis`, `vaccination`, `reproductive_event`, `feeding_execution` e `environment_assessment`.
  - A versão vigente é a folha da cadeia que não foi preterida. Correção divergente é resolvida na central de conflitos escolhendo uma versão; as outras são marcadas, nunca apagadas.
  - Os catálogos clínicos usam `code` estável + `rule_version`: alterar valor cria uma nova linha e retira a anterior. Registros e alertas guardam o id da linha usada.
  - Um gatilho bloqueia UPDATE de conteúdo e DELETE nas tabelas clínicas.
- Consequência: o histórico é completo e auditável, e a precisão de cada versão de regra pode ser medida (§9.7).

## ADR-016 · Resolução das lacunas de permissão do §4.1 (2026-12-06)
- Contexto: a matriz de permissões contradiz as regras gerais em alguns pontos.
- Decisão:
  1. O ADMIN não **cria** registro clínico (atendimento, aferição, anamnese, vacina, evento reprodutivo, prescrição, avaliação ambiental). Pode corrigir (§4.1: "outro veterinário ou o administrador") e marcar execução de plano (§4.5.12).
  2. Correção clínica é permitida a qualquer VET no escopo, autor ou outro, e ao ADMIN. Isso concilia "autor" da matriz com "outro veterinário" das regras.
  3. O TUTOR marca execução do plano alimentar (§4.5.12 e tela 3A, "Portal do tutor").
  4. Reconhecer, resolver e descartar alerta: VET e ADMIN. §4.1 dá acesso total ao admin, e tratar alerta não é registrar dado clínico; o desenho 3.5 prevê o admin.
  5. O TUTOR não acessa alertas nem o painel. O relatório dele é restrito aos próprios animais.
  6. "Exportar os próprios" (VET) significa registros com `created_by` igual a ele.
- Consequência: a matriz fica resolvida para implementação. Os itens 2, 4 e 5 devem ser confirmados com o dono e com a Duda.

## ADR-017 · Rotas de autenticação nos dois prefixos (2026-12-06)
- Contexto: app e portal autenticam com o mesmo mecanismo, mas os prefixos são separados (RF-B01).
- Decisão: `auth/*` e `me` existem com contrato idêntico em `/api/web/v1` e `/api/mobile/v1`, servidos pelo mesmo controlador. O prefixo e os cabeçalhos `X-Device-*` definem `source_device`. `/api/admin/v1` não tem login próprio: usa o token do portal com perfil ADMIN.
- Consequência: não há rota de autenticação compartilhada fora dos prefixos versionados, e a auditoria distingue a origem do login.

## ADR-018 · Catálogo clínico segue o vocabulário da semente veterinária (2026-12-06)
- Contexto: `docs/semente-clinica.json` (v0.1.0) define grandezas, grupos etários, porte, vias e o formato de `params` das regras. O documento `decisoes-veterinarias.md` lista 11 dependências de contrato.
- Decisão:
  1. As tabelas de catálogo espelham a semente: `reference_range` por `age_group`/`size_class`/`temperature_route`; enum `Quantity` igual ao da semente; `alert_rule.params` gravado como veio, com vocabulário fechado e validado.
  2. `alert_rule.type` continua `RANGE|TREND|SCHEDULE`; composição e categoria ficam em `params.kind`.
  3. Novas colunas e tabelas: `measurement.context` (rebaixamento WARNING → INFO, VET-02); `measurement.reference_status = NOT_COMPARABLE` para via não retal; `gestation_reference.breed_id`; colunas de idade, porte, antecedência de vacina e pressão em `species`; `weight_formula`; `clinical_setting` (escala e índice ambiental); carência em `vaccination`.
  4. Quando várias regras disparam na mesma aferição (ou atendimento) e grandeza, só a de maior severidade efetiva vira alerta. No empate, vence `priority=HIGH` (regras de raça). Não há coluna `supersedes`.
  5. Quando a semente não traz código, o gerador do seed cria códigos determinísticos. Os códigos de regra do desenho (TEMP-CAN-01 "acima de 39,2", PESO-VAR-03, VAC-AGENDA-07) são ilustrativos; vale a semente.
- Consequência: o seed `900` é gerado do JSON sem perda de informação, e uma nova versão da semente entra como changelog novo. A faixa de peso do filhote do gráfico 3A não é reproduzida no MVP: a semente só tem o peso adulto por raça, e curvas de crescimento são pós-MVP.

## ADR-019 · Master do Liquibase com includeAll (2026-12-06)
- Contexto: o modelo de dados sugeria includes explícitos; a construção acontece em paralelo por vários agentes, cada um com sua faixa de numeração.
- Decisão: o master usa `includeAll` na pasta `changes/`, em ordem alfabética garantida pelos três dígitos. Arquivos fora do padrão `NNN-nome.sql` são proibidos na pasta.
- Consequência: nenhum agente precisa tocar o master; a revisão de PR confere que só entram arquivos da faixa do módulo.

## ADR-020. Portas de integração entre módulos e ordem das migrações clínicas

**Contexto.** Os módulos clínicos (clinical, health, reproduction, nutrition, environment), alerts e sync são construídos em paralelo, cada um num worktree que não tem as tabelas nem as classes dos outros. Alertas dependem de fatos de todos os módulos; o sync aplica e lê entidades de todos.

**Decisão.**
1. As dependências entre módulos passam por interfaces em `shared/integration/ModulePorts.kt`: `AlertEvaluationPort` (alerts), `ScheduleCandidateSource` (health, reproduction, nutrition), `SyncConflictRecorder` (sync), `DivergentCorrectionResolver`, `SyncEntityHandler` e `SyncPullSource` (cada dono de entidade). Quem chama injeta `ObjectProvider<…>` ou `List<…>` e funciona sem implementação presente. Nenhum módulo importa classes de outro módulo de domínio; leituras cruzadas simples (nome do animal, endereço) usam SQL sobre tabelas já existentes em `develop`.
2. O motor de alertas avalia RANGE, TREND e COMPOSITE lendo `measurement`. Para ambiente, o evento leva os fatos já calculados. Regras SCHEDULE são avaliadas por um job do módulo alerts sobre os `ScheduleCandidate` fornecidos pelos donos dos dados (vacinas, partos previstos, ocorrências do plano alimentar).
3. Faixas de changelog: clinical 050–059; health 060–069; reproduction 070–079; nutrition 080–089; environment 090–099; alerts 100–109; sync 110–119; audit 120–129 (125 é a visão `animal_timeline_v`); dataexport 130–139; 140–149 integração pós-merge (FKs de `alert` para tabelas de outros módulos: `vaccination_id`, `reproductive_event_id`, `feeding_plan_item_id`, `environment_assessment_id`). A tabela `alert` (100) nasce com essas colunas sem FK; a FK para `measurement` e `encounter` fica em 100, porque clinical e alerts estão no mesmo pacote de trabalho.
4. Linha do tempo (H1), séries (H2), painel (B1), relatórios (G1, G2) e a semente de demonstração (910) são feitos depois do merge dos módulos, porque leem todas as tabelas.

**Consequência.** Cada módulo testa sozinho com um bean falso da porta no `@TestConfiguration` quando precisa do efeito; a verificação ponta a ponta acontece depois do merge.


## ADR-021. Limite de taxa na autenticação, sessão do token de acesso e cabeçalhos do portal

**Contexto.** A revisão de segurança (`docs/revisao-seguranca-lgpd.md`) achou: login e "esqueci a senha" sem limite por IP; bloqueio que revelava quais e-mails têm conta; token de acesso de 24 h que sobrevivia ao logout; cabeçalhos do nginx que sumiam em `/index.html` e `/assets/`; `.env.example` ativando o contexto `dev` (ADMIN com senha pública); salt de pseudonimização sem tamanho mínimo.

**Decisão.**
1. **Limite de taxa em duas camadas.** nginx: `limit_req` de 10 requisições por minuto por IP, rajada de 5, em `/api/(web|mobile)/v1/auth/`, com 429. Backend, por `ip_hash` (HMAC do IP, nunca em claro): 20 falhas de login do mesmo IP em 15 min bloqueiam novas tentativas (429 `too-many-requests`, `Retry-After`), mesmo com a senha certa; a tentativa barrada não é gravada, então a janela não se estende. Sucesso não conta. "Esqueci a senha": 10 pedidos por IP em 1 h (429) e, para o mesmo e-mail, no máximo 3 e-mails por hora (os demais respondem 202 e são ignorados). Contadores em `login_attempt` e na nova `forgot_password_request` (changelog 015). Limite por IP em NAT corporativo pode barrar usuários legítimos; os valores são constantes em `AuthRateLimit` e o nginx e o backend se ajustam em conjunto.
2. **Sem enumeração.** E-mail sem conta conta falhas por `email_hash` e responde `account-locked` na 5ª falha com a mesma regra e o mesmo `lockedUntil` (`LockoutPolicy.simulatedLock`, reproduz o contador de uma conta real sobre as últimas 24 h de falhas). Resíduo aceito: uma conta real acumula falhas sem janela, e a simulação olha 24 h. O e-mail de redefinição sai por um executor próprio (2 threads, fila de 200): busca do usuário, token e SMTP rodam fora da requisição, e o tempo de resposta não revela se a conta existe.
3. **Tokens.** O acesso continua em 24 h (requisito, ADR-006) e os tokens continuam no `localStorage`. Risco aceito e documentado: um XSS lê o par de tokens. Mitigações: CSP sem `unsafe-eval` e sem scripts de terceiros (agora também como cabeçalho HTTP), dependências revisadas, e o encerramento real da sessão: o JWT leva `sid` = família do refresh token e o `JwtAuthenticationConverter` recusa (401 `unauthorized`) o token cuja família não tem mais refresh ativo. Logout, reuso detectado, redefinição de senha e anonimização revogam a família, então o token de acesso morre junto. Token sem `sid` é recusado. Recomendação para a fase 2: refresh token em cookie `HttpOnly; Secure; SameSite=Strict` no path `/api/web/v1/auth` e token de acesso só em memória.
4. **Cabeçalhos do nginx** num snippet (`frontend/security-headers.conf`, copiado para `/etc/nginx/`) incluído no `server` e em cada `location` com `add_header`, já que um `add_header` no `location` anula os herdados. A CSP passa a ser cabeçalho HTTP, com `frame-ancestors 'none'`, mais `Strict-Transport-Security`. O `<meta>` de CSP do build do Vite foi removido (o dev não usa CSP).
5. **Contexto `dev`.** `.env.example` traz `LIQUIBASE_CONTEXTS=default`. Se o contexto `dev` estiver ativo e `petlives.app-url` não for `localhost`, `127.0.0.1` ou `[::1]`, a API recusa subir (`DevContextGuard`, roda antes do Liquibase). O salt de pseudonimização exige 32 caracteres ou mais.
6. **Exportação.** Todas as colunas de texto das tabelas exportadas estão removidas ou justificadas, e o teste `ExportColumnGuardIntegrationTest` falha se aparecer coluna `text`, `varchar(>=100)` ou `jsonb` sem classificação.

**Consequência.** Rotas `/auth/` têm 429 em dois pontos (nginx e backend). Toda mudança em `login_attempt` ou na simulação de bloqueio precisa manter a forma da resposta idêntica entre e-mail existente e inexistente. Os testes de integração usam um IP de cliente próprio por chamada, para não acumular falhas na tabela compartilhada. Falta o job de retenção de `login_attempt` e `forgot_password_request` (já previsto no modelo de dados).
