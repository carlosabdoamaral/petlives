# Auditoria de layout do portal

Resumo da auditoria de layout e do que foi aplicado em `feat/sidebar-collapsible`. Estado: aplicado em código com testes de unidade; **não validado visualmente no navegador** (portal exige login e backend).

## Decisões

- Novo breakpoint `--bp-medium: 1200px` (CSS não aceita variável em `@media`: usar `1199px`).
- 900 a 1199 px: menu em trilho (72 px) por padrão (preferência salva em `petlives.layout.v1` vence), padding do `main` 28/32/40.
- Menu lateral: botão recolher/expandir, rodapé colado na base, itens de 40 px em telas baixas (`max-height: 860px`).
- Conteúdo do `main` limitado a 1440 px (`--content-max`), centralizado.
- Barras fixas nunca usam `left: var(--sidebar-width)`: `BarraAcoes` é `sticky` no fluxo. O toast usa `--sidebar-current` (classes `com-menu-lateral` e `menu-recolhido` no `body`; sem o layout, como no login, vale 0).

## Itens

| # | Item | Status |
|---|------|--------|
| 2 | LinhaAlerta: `container-type` em `.central`, ações na 2ª linha (`@container` 860 px) | feito |
| 3 | Ficha: aside abaixo da aba até 1199 px; 280 px entre 1200 e 1399 px | feito |
| 4 | Anel de foco cortado (Abas, LinhaDoTempo, PainelLateral, AnimaisView, AbaVacinas, tabelas, árvore): padding 6 / margem -6 | feito |
| 5 | Sincronização: mestre-detalhe com "Voltar" até 1199 px | feito |
| 6 | Animais: filtros `auto-fit minmax(180px,1fr)`, busca ocupa 2 colunas | feito |
| 7 | Animais: `th.nome` continua `table-cell`, conteúdo flex em `div` | feito |
| 8 | LinhaAfericao: campo visível em repouso (areia, raio, linha inferior, hover pinho) | feito |
| 9 | `.erro-geral` usa `--color-critical` | feito |
| 10 | `MensagemErro.vue` no lugar dos 5 `.erro-campo` locais | feito |
| 11 | `BarraAcoes.vue` (FormularioCrud, AnimalFormView, NovoAtendimentoView); `padding-bottom: 150px` removido | feito |
| 12 | Toast acima da barra de ações, deslocado pelo menu em 900 px ou mais, botão de fechar | feito |
| 13 | Filtros de listagem com `FiltroSelect` (Animais, Relatórios, Auditoria) | feito |
| 14 | TabelaCrud/TabelaLeitura em região rolável (`role=region`, `tabindex=0`, `aria-label`); menu "…" com `position: fixed` | feito |
| 15 | Animais reflui em cartões com `td::before attr(data-rotulo)` | feito |
| 16 | Relatórios/Auditoria: grades `auto-fit minmax(200px,1fr)` | feito |
| 17 | Rodapé do menu sticky; itens 40 px com `max-height: 860px` | feito |
| 18 | `.grade-3`: 2 colunas até 1199 px, último ímpar ocupa a linha | feito |
| 19 | `EstadoErro` com `role=alert` | feito |
| 20 | Menu "…": foco no 1º item, setas/Home/End, Esc devolve o foco | feito |
| 21 | Árvore genealógica: região rolável com aria; 11 px para `--fs-label` | feito |
| 22 | `--card-padding: 28px 32px` em `.secao`; override de `.central` removido; AlertasAnimal usa `Cartao` | feito |
| 23 | Troca de rota foca o `h1` (`tabindex=-1`); sem `h1` cai no `main` | feito |
| 24 | Tokens `--color-on-ink`, `--color-ink-hover`, `--color-sand-light` no lugar de cores soltas | feito |
| 25 | Segmentado compacto de 40 px (44 px no mobile) | feito |
| 26 | Ficha usa `Migalhas.vue` (extraído do CabecalhoPagina) | feito |
| 27 | `margin-top: 68px` virou `calc(var(--tab-height) + var(--space-6))` | feito |
| 28 | GraficoPeso: `aria-expanded`/`aria-controls` em "Ver como tabela" | feito (viewBox responsivo: adiado) |
| 29 | Animais: "Limpar filtros" no vazio e total visível | feito |
| 30 | Painel: esqueleto reservado para os cartões inferiores | feito |
| 31 | Cabeçalho de tabela unificado (`--fs-small`, 700, `--color-ink-3`); bordas `--color-line` | feito |
| 32 | `main` com 1440 px; `--form-max` (720) e `--form-wide` (880, valor que as telas já usavam) | feito |
| 33 | CartaoAnimalTutor clicável inteiro via `::after` | feito |
| 34 | ControleSegmentado em modo abas com `aria-controls` e painel `role=tabpanel` (Painel, Linha do tempo, Sincronização) | feito |

## Pendências

- Conferir no navegador (1100, 1280, 1440 px e mobile): trilho, `@container` do Painel, sticky do rodapé do menu, posição do menu "…".
- GraficoPeso com `viewBox` responsivo (item 28, parte opcional).
