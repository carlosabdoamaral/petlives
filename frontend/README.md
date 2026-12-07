# PetLives Web (frontend)

Portal web do PetLives: Vue 3 + TypeScript + Vite, componentes em classes (`vue-facing-decorator`), estado em classes singleton reativas (sem Pinia), `vue-router` em history mode, Vitest.

## Comandos

```bash
npm install        # dependências
npm run dev        # Vite na porta 5173, proxy /api para localhost:8080
npm test           # Vitest (jsdom), apenas tests/**/*.test.ts
npm run typecheck  # vue-tsc --noEmit (strict)
npm run build      # typecheck + build de produção em dist/
```

A CSP de produção é enviada como cabeçalho HTTP pelo nginx (`security-headers.conf`, com `frame-ancestors 'none'`, que não funciona em `<meta>`); o dev do Vite roda sem CSP. Ela não tem `unsafe-eval`: não use templates em string em runtime (`template: '...'`). Use sempre SFC (`.vue`).

## Camadas (dependência num único sentido)

```
data, types, utils (puros)  ->  services  ->  stores  ->  views  ->  components  ->  layouts, App.vue
```

- `services` não importam stores nem views.
- `stores` nunca importam views nem components.
- `components` recebem dados por `@Prop` e emitem ações por `$emit`. Não chamam services nem stores (exceção: `layouts/` e `App.vue`, que ligam as stores aos componentes).
- Toda view é lazy (`() => import(...)`). Título e descrição de cada página vêm de `src/data/paginas.ts`.
- Textos em pt-BR. Cores e medidas só por tokens (`src/styles/tokens.css`). Mobile-first, breakpoint 900 px, foco visível, `prefers-reduced-motion`.
- Nunca só cor: severidade e estado levam ícone + texto + cor.

## Estrutura

```
src/
  styles/      tokens.css (variáveis), base.css (reset, tipografia, utilitários)
  types/       tipos de API (Page, Problem, Perfil...), usuario, alerta, ui
  data/        paginas, menu, catalogos, icones (SVG estáticos)
  utils/       formatacao (pt-BR), permissoes, rotas (voltaSegura), uuid, ids, foco
  services/    api (fetch), auth, armazenamento
  stores/      SessaoStore, LayoutStore
  components/ui/   design system e padrão CRUD
  layouts/     LayoutPrincipal (sidebar 2A, drawer abaixo de 900 px)
  router/      index (rotas, guarda), guarda (decisão pura)
  views/       uma view por rota
tests/         *.test.ts + setup.ts
```

## Serviços

### `services/api.ts`

- Prefixos `/api/web/v1` (`apiWeb`) e `/api/admin/v1` (`apiAdmin`).
- Todo pedido leva `Authorization: Bearer` e `X-Correlation-Id` (UUID).
- 401: renovação de tokens com single-flight (um único refresh para N pedidos) e uma repetição. Se falhar, `aoExpirar` é chamado e o erro é `ProblemaApi` com `slug === SESSAO_ENCERRADA`.
- Respostas descartadas após logout (contador de geração da sessão).
- Erros em RFC 7807 viram `ProblemaApi`: `status`, `tipo`, `slug`, `titulo`, `detalhe`, `correlationId`, `erros` (por campo), `extensoes`, `semResposta`, `errosDoCampo(campo)`, `mensagemDoCampo(campo)`, `sugestao` (limite rígido).
- `mensagemDeErro(e)` devolve texto pt-BR seguro para a tela.

```ts
// AnimalResumo e Animal são tipos ilustrativos: cada módulo define os seus conforme contratos-api.md
const pagina: Page<AnimalResumo> = await apiWeb.listar<AnimalResumo>('/animals', { limit: 20 })
const um = await apiWeb.obter<Animal>(`/animals/${id}`)
await apiWeb.criar('/animals', corpo)
```

### Paginação por cursor

`paginadorDe<T>(cliente, caminho, filtros?)` cria um `PaginadorCursor<T>` (`filtros` é uma função que devolve `ParametrosLista`, lida a cada carga). O paginador guarda `itens`, `nextCursor`, `totalCount`, `carregando`, `carregado`, `erro`, `temMais`, `restantes`, `vazio` e expõe `carregarPrimeira()`, `carregarMais()`, `reiniciar()`.

```ts
class MinhaView extends Vue {
  lista = paginadorDe<AnimalResumo>(apiWeb, '/animals')
  mounted() { void this.lista.carregarPrimeira() }
}
```

### `services/auth.ts`

`login`, `renovarTokens`, `logout`, `esqueciSenha`, `redefinirSenha`, `buscarMe`, `avaliarSenha`.

## Stores

### `SessaoStore` (chave `petlives.sessao.v1`)

Só tokens e expirações vão ao storage; o usuário é restaurado por refresh + `/me`. Cada campo lido é validado.

- Getters: `autenticado`, `usuario`, `perfil`, `escopo`, `nome`, `iniciais`, `subtitulo`, `conflitosAbertos`, `ehSomenteLeitura`, `rotaInicial`.
- Métodos: `pode(acao)`, `temPerfil(perfis[])`, `entrar`, `atualizarUsuario`, `sair`, `limpar`, `reconhecerExpiracao`.
- `SessaoStore.instancia` é o singleton; `SessaoStore.recriar()` existe só para testes.

### Permissões

`utils/permissoes.ts` tem a matriz (`PERMISSOES`, `pode(perfil, acao)`), baseada em requisitos §4.1, ADR-016 e no quadro de precedência de `docs/telas.md`. Ações são strings tipadas como `'animal.editar'`, `'alerta.tratar'`, `'catalogo.gerenciar'` (ver `Acao`). Use `sessao.pode('acao')` para mostrar/ocultar botões. Isso é só conforto de interface: o backend sempre valida.

### `LayoutStore`

`mostrarAviso(texto, { rotuloAcao, aoAcionar, duracaoMs })`, `dispensar(id)`, `abrirMenu/fecharMenu/alternarMenu`. O `ToastHost` está no `App.vue`.

## Componentes de interface (`components/ui/`)

Todos recebem dados por props e emitem eventos. Ícones: `<Icone nome="paw" :tamanho="20" />` (nomes em `data/icones.ts`).

| Componente | Props principais | Eventos / slots |
|---|---|---|
| `Icone` | `nome`, `tamanho` | |
| `BotaoPl` | `variante` (primaria, tonal, neutra, texto, desabilitada, escura), `tamanho` (40, 44, 48, 52), `icone`, `desabilitado`, `carregando`, `cheio`, `para` (vira RouterLink), `tipo` | `click`. Desabilitado usa `aria-disabled` e ignora o clique |
| `SeloSeveridade` | `severidade` (CRITICAL, WARNING, INFO), `tamanho`, `texto` | |
| `SeloEstadoAlerta` | `estado` (OPEN, ACKNOWLEDGED, DISMISSED, RESOLVED) | |
| `SeloCorrigida` | `original` | |
| `SeloPendenteValidacao` | | |
| `ControleSegmentado` | `opcoes`, `modelValue`, `rotulo`, `modo` (radio, abas), `compacto` | `update:modelValue` |
| `Contador` | `modelValue`, `rotulo`, `apoio`, `min`, `max`, `passo`, `tamanho` | `update:modelValue` |
| `IndicadorSincronizacao` | `estado`, `quantidade`, `atual`, `ultima` | |
| `Cartao` | `variante` (secao, cabecalho, resumo), `titulo`, `tag` | slot `acoes` |
| `CartaoResumo` | `rotulo`, `valor`, `apoio`, `icone` | |
| `CampoTexto` | `modelValue`, `rotulo`, `obrigatorio`, `erro`, `apoio`, `desabilitado`, `idCampo`, `tipo`, `placeholder`, `somenteLeitura`, `autocomplete`, `inputmode`, `maxlength`, `nome`, `revelavel` | `update:modelValue`, `blur`, método `focar()` |
| `CampoSelect` | campos comuns + `opcoes`, `placeholder` | `update:modelValue`, `focar()` |
| `CampoArea` | campos comuns + `linhas` | `update:modelValue`, `focar()` |
| `ModalDialogo` | `titulo`, `contexto`, `fecharNoScrim`, `permiteFechar` | `fechar`; slots padrão, `rodape` |
| `PainelLateral` | `titulo`, `contexto`, `permiteFechar` | `fechar`; slots padrão, `abas`, `rodape` |
| `Abas` | `abas`, `modelValue`, `rotulo`, `semPainel` | `update:modelValue` |
| `FaixaAviso` | `tom`, `icone` | slots padrão, `acao` |
| `EstadoVazio` | `titulo`, `apoio`, `icone` | slot `acao` |
| `EstadoErro` | `mensagem`, `correlationId`, `repetivel` | `repetir` |
| `Carregando` | `variante` (linhas, cartao), `quantidade` | |
| `ListaCarregarMais` | `temMais`, `restantes`, `carregando`, `erro`, `rotulo`, `contagem` | `carregar` |
| `ToastHost` | `avisos` | `acionar` |
| `Avatar` | `nome`, `tamanho`, `tom` | |
| `CabecalhoPagina` | `titulo`, `subtitulo`, `migalhas` | slot `acoes` |
| `CartaoAcesso` | moldura das páginas públicas (cartão de 440 px) | slot padrão |

`ModalDialogo` e `PainelLateral` usam `CamadaDialogo` (Teleport para `body`, armadilha de foco, Esc, trava de rolagem, devolve o foco ao fechar).

## Padrão CRUD: `TabelaCrud` + `FormularioCrud`

Cadastros (empresas, usuários, tutores, catálogos) seguem o mesmo desenho: lista paginada por cursor + formulário em painel lateral ou página.

### `TabelaCrud`

- Props: `colunas` (`ColunaCrud[]`), `linhas`, `chaveLinha`, `rotuloTabela`, `campoRotuloLinha`, `carregando`, `erro`, `correlationId`, `placeholderBusca`, `busca`, `permiteInativos`, `mostrarInativos`, `textoVazio`, `apoioVazio`, `temMais`, `restantes`, `carregandoMais`, `erroMais`, `total`, `somenteLeitura`, `acoesExtras`, `comHistorico`, `estaInativa`.
- Eventos: `buscar` (debounce de 300 ms), `update:mostrarInativos`, `editar`, `acao({ chave, linha })`, `carregar-mais`, `repetir`.
- Slots: `filtros`, `celula-<chave>`, `acoes-linha`, `vazio-acao`.
- `somenteLeitura` esconde edição (Observador).

### `FormularioCrud`

- Props: `modelValue`, `secoes` (`SecaoCrud[]` com `CampoCrud[]`), `titulo`, `contexto`, `modo` (`painel` ou `pagina`), `erros` (`FieldError[]`), `erroGeral`, `salvando`, `rotuloSalvar`.
- Eventos: `update:modelValue`, `salvar`, `cancelar`.
- Slots: `campo-<chave>` (campo customizado, recebe `atualizar`), `topo`, `extra`.
- Método `redefinirBase()`: chame depois de salvar para zerar o estado "alterado".
- Tipos de campo: `texto`, `numero`, `select`, `area`, `segmentado`, `sim-nao`.
- Traz resumo de erros com links para os campos e a confirmação "Descartar alterações?" ao cancelar com alterações.

Exemplo mínimo:

```vue
<TabelaCrud
  :colunas="colunas" :linhas="lista.itens" chave-linha="id"
  rotulo-tabela="Empresas" :carregando="lista.carregando && !lista.carregado"
  :erro="lista.erro ? mensagemDeErro(lista.erro) : ''" :tem-mais="lista.temMais" :restantes="lista.restantes"
  :somente-leitura="!sessao.pode('cadastros.gerenciar')"
  @buscar="buscar" @editar="editar" @carregar-mais="lista.carregarMais()" @repetir="recarregar" />

<FormularioCrud
  v-model="valores" :secoes="secoes" titulo="Nova empresa" modo="painel"
  :erros="problema?.erros ?? []" :salvando="salvando"
  @salvar="salvar" @cancelar="fechar" />
```

Erros 422 (`ProblemaApi.erros`) vão direto em `erros`. Limite rígido traz `sugestao`.

## Formatação (`utils/formatacao.ts`)

pt-BR: `formatarNumero`, `formatarMedida`, `lerDecimal`, `formatarData`, `formatarHora`, `formatarDataHora`, `formatarRelativo`, `formatarAtraso`, `classificarPrazo`, `formatarIdade`, `iniciais`, `pluralizar` e outros.

Regras:
- Data pura (`yyyy-MM-dd`) nunca passa por `new Date()`: evita erro de fuso.
- Instantes são exibidos em America/Sao_Paulo.
- "Atrasada N d" é crítico a partir de 15 dias; abaixo disso, atenção.

## Roteamento e acesso

- `router/index.ts` exporta `rotas`, `criarRouter(history)` e `router`. Cada rota tem `meta.pagina` (chave de `data/paginas.ts`), `meta.perfis` (lista de perfis permitidos; vazio = qualquer logado) e `meta.publica`.
- A guarda aguarda `sessao.pronta`. Sem sessão vai a `/entrar?volta=<caminho>`. Sem perfil vai a `/sem-permissao`. `volta` é saneado por `voltaSegura` (só caminho interno).
- Tutor é redirecionado de `/` e `/animais` para `/meus-animais`.
- `document.title` vira `<título> · PetLives`.

## Como adicionar uma página

1. Adicione a chave com título e descrição em `src/data/paginas.ts`.
2. Crie a view em `src/views/<area>/NomeView.vue`. Raiz: `<div class="pagina">`; comece com `<CabecalhoPagina :titulo="PAGINAS.chave.titulo" />`.
3. Registre a rota em `src/router/index.ts` com import lazy, `meta: { pagina: 'chave', perfis: [...] }`.
4. Se aparecer no menu, ajuste `src/data/menu.ts`.
5. Catálogos novos: `src/data/catalogos.ts` (slug de URL para nome na API).
6. Os arquivos compartilhados (router, `paginas.ts`, `menu.ts`, layout, `App.vue`) pertencem ao orquestrador; peça a alteração nele quando for agente de módulo.
7. Teste: acesso por perfil em `tests/layout-router.test.ts` ou teste próprio da view em `tests/`.

## Testes

- `tests/setup.ts` corrige storage no jsdom, stuba `window.scrollTo` e limpa `localStorage` a cada teste.
- Cobertura atual: cliente de API (refresh, erros, paginação), `SessaoStore`, formatação, permissões e menu, componentes de UI, layout e router, views de acesso (login, esqueci/redefinir senha).
- Para testar uma view lazy com o router, use `await vi.waitFor(() => expect(router.currentRoute.value.path).toBe(...))`.
- `tests/helpers/portal.ts`: `simularApi` (stub de `fetch` que registra as chamadas), fixtures (`alerta`, `painel`, `CATALOGO`...), `entrarComo(perfil)` e `criarRoteadorDeTeste`. Modais usam teleport; monte com `attachTo: document.body`.

## Painel, alertas, agenda, atendimentos e conflitos

Telas: `PainelView` (Hoje), `AgendaView`, `AtendimentosView`, `SincronizacaoView`. Filtros e abas ficam na URL (`?local=&especie=&aba=&periodo=`). Na agenda, nos atendimentos e nas abas, a view só troca a query e um `@Watch('$route.query')` aplica o filtro na store (caminho único, sem requisição dupla).

- Serviços (`services/`): `alertas.ts` (L1 a L6), `painel.ts` (B1), `agenda.ts` (F4 a F8), `conflitos.ts` (S1 e S3), `atendimentos.ts` (E1) e `filtros.ts` (catálogo, motivos de descarte e locais, com cache limpo no logout).
- Stores singleton: `PainelStore` (central de alertas com UI otimista), `ConflitosStore`, `AgendaStore`, `AtendimentosStore`. Os paginadores vivem nas stores.
- Tipos: `types/alertaDto.ts`, `agenda.ts`, `painel.ts`, `conflito.ts`, `atendimento.ts`. Rótulos e status em `utils/rotulos.ts` e `utils/agenda.ts`.
- O alerta é sinal de apoio; a conduta é do veterinário. Severidade e estado sempre com ícone, texto e cor.

### `components/alertas/`

`LinhaAlerta` (uma linha da central de alertas)
- Props: `alerta: AlertDto`, `podeTratar` (padrão `true`; `false` esconde as ações, caso do Observador), `ocupado` (desativa as ações durante a requisição).
- Eventos: `reconhecer`, `resolver(nota: string)` (nota opcional), `descartar` (a view abre o modal).
- Ações só para `OPEN` (Reconhecer, Resolver, Descartar…) e `ACKNOWLEDGED` (Resolver, Descartar…). Alertas resolvidos ou descartados mostram a linha de desfecho.

- `compacta` (padrão `false`): layout empilhado sem o link do animal, usado no aside da ficha (`AlertasAnimal`).

`AlertasAnimal` (aside "Alertas ativos" da ficha) é só uma lista de `LinhaAlerta compacta`.
- Props: `alertas`, `podeTratar`, `carregando`, `erro`, `ocupados: string[]` (ids com requisição em andamento), `colapsavel`. Eventos: `reconhecer(a)`, `resolver(a, nota)`, `descartar(a)`, `repetir`.
- `FichaAnimalView` trata L4 a L6 com interface otimista (Reconhecer marca a linha; Resolver e Descartar retiram; falha desfaz e avisa; 409 recarrega; erro do descarte fica no modal), reutilizando `ModalDescartarAlerta` e `services/alertas.ts` (inclusive `listarAlertasAtivosDoAnimal`). O antigo `ModalAlerta` foi removido.

`ModalDescartarAlerta` (design 2B)
- Props: `alerta: AlertDto`, `motivos: MotivoDescarte[]`, `salvando`, `erro: string | null`.
- Eventos: `confirmar({ reasonCode, note })`, `fechar`.
- A nota só é obrigatória quando o motivo tem `requiresNote`; "Descartar alerta" fica `aria-disabled` até o formulário ser válido. O erro do servidor aparece no modal (`role="alert"`).

### Outros componentes novos

- `filtros/FiltroSelect`: props `rotulo`, `opcoes: {valor, rotulo}[]`, `modelValue`; evento `update:modelValue`.
- `agenda/StatusPrazo`: props `texto`, `severidade`; ícone + texto + cor.
- `listas/TabelaLeitura`: tabela somente leitura (vira cartões abaixo de 900 px). Props `colunas`, `linhas`, `chaveLinha`, `rotuloTabela`, estados de carga/erro/vazio, `temMais`, `restantes`, `carregandoMais`, `erroMais`, `total`. Slots `celula-<chave>`, `acoes-linha`, `vazio-acao`. Eventos `repetir`, `carregar-mais`.

## Correções (R1 a R6) e avaliações ambientais

Registro clínico é append-only: corrigir cria uma nova versão com `previousVersionId` e `correctionReason` (5 a 500 caracteres, `utils/correcao.ts`, regra única). Permissão `registro.corrigir` (ADMIN e VET); no R5 o Tutor também corrige as próprias marcações.

- `components/animal/ModalCorrigirRegistro`: casca genérica. Props `titulo`, `contexto`, `camposValidos`, `salvando`, `erro`; slot padrão com os campos do recurso; campo do motivo e botão "Salvar correção" próprios (desabilitado até o motivo e `camposValidos` serem válidos). Emite `confirmar({ motivo })` e `fechar`.
- Modais por recurso, todos sobre a casca e emitindo o corpo completo (`correctionReason` e `id` estável para reenvio idempotente); quem chama faz o POST: `ModalCorrigirAfericao` (R1, emite `{ valor, motivo }`), `ModalCorrigirVacina` (R3), `ModalCorrigirEvento` (R4, sem `offspring`), `ModalCorrigirExecucao` (R5, usado na ficha e em `MeuAnimalView`). R6 usa a casca com `AvaliacaoChecklist` em `AvaliacaoAmbientalView`.
- Serviços: `corrigirVacinacao`, `corrigirEventoReprodutivo`, `corrigirExecucao` (`services/planoAlimentar.ts`, também usado por `services/tutorArea.ts`) e `ambiente.corrigir`; todos fazem `POST /{recurso}/{id}/corrections`.
- `utils/versoes.ts` (`agruparVersoes`): itens referenciados por `previousVersionId` de outro viram "Versão original, preservada" sob a vigente, sem ação de corrigir. As abas Vacinas, Reprodução e Plano alimentar e a tela da avaliação usam o selo "corrigida" e mostram o motivo.
- `/avaliacoes-ambientais` (`views/cadastros/AvaliacoesAmbientaisView`; ADMIN, VET e OBSERVER, somente leitura): endereços ativos do escopo (W2, com empresa de W1) e a avaliação vigente mais recente de cada um (M2, uma consulta por endereço, 4 em paralelo; falha de uma linha não derruba a lista). Leva à tela do endereço, aberta também ao Observador. Menu "Avaliação ambiental" na seção principal.

### Serviços consolidados

Um único chamador por endpoint: `buscarCatalogos` (`/catalogs`, em `services/catalogos.ts`), `obterAderencia` (F7, em `services/planoAlimentar.ts`), alertas (`services/alertas.ts`), endereços do escopo (`escopoPortal.enderecos`, usado também por `listarLocais`). Tipos compartilhados: `AlertDto`/`MeasurementType` (`types/alertaDto.ts`), `MotivoDescarte` (`types/catalogo.ts`), `AdherenceResponse` e `FeedingExecution*` (`types/agenda.ts`, `types/planoAlimentar.ts`).

### Lacunas de contrato

- R3: `VaccinationDto` não traz `doseProtocolId` nem `encounterId`; a dose da série é reescolhida no catálogo e o `encounterId` fica fora do corpo.
- M2 não documenta a ordem: a avaliação mais recente é escolhida no cliente pela primeira página (até 50 itens).
- As listagens das abas podem não trazer a versão original; nesse caso só o selo e o motivo aparecem.
- `nomeAutor` (`utils/rotulos.ts`) e `nomeDoAutor` (`utils/tutorArea.ts`), e os dois `ROTULO_STATUS_EXECUCAO`, ficaram separados de propósito: saídas e textos diferentes por tela. `listarEnderecos`/`listarEmpresas` em `services/catalogos.ts` continuam para `AnimaisView` e `AnimalFormView`.

Sem endpoint de "desfazer" para L4 a L6 (o toast não tem "Desfazer"); S3 sem campo de observação; conflitos sem horário por lado nem id de dispositivo; sem listagem de usuários (filtros de Veterinário e Autor omitidos); sem exportação CSV da agenda; `PendingExecutionItem` sem responsável; F7 não aceita `speciesId` (o filtro de espécie na aderência é feito no cliente).
