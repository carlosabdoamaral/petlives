# PetLives · Especificação de telas do portal (Vue)

> **Precedência:** quando esta especificação divergir de `docs/contratos-api.md`, `docs/modelo-dados.md` ou `docs/decisoes.md` (ADR-016), os contratos valem. Divergências conhecidas, resolvidas a favor dos contratos:
> - Abrir atendimento (3.9) e registrar avaliação ambiental (3.16) são só do Veterinário; o Admin corrige, não cria registro clínico.
> - Fora do MVP (não implementar): CPF, endereço e consentimento do tutor; "castrado"; CRMV; IP na auditoria; fotos; "Salvar rascunho"; "Reenviar convite" e "Redefinir senha" pelo admin; lista de solicitações LGPD com link de 24 h; "Diagnósticos de gestação pendentes".
> - Listas usam "Carregar mais" com cursor (ADR-008), não páginas numeradas.
> - Observador não exporta CSV (3.17).
> - Tutor não desmarca execução: corrigir gera nova versão (append-only).
> - A central de conflitos (3.13) mostra conflitos de campos de cadastro, edição de registro excluído e correções divergentes; valor clínico novo nunca conflita.
> - Códigos de regra seguem a semente (`TEMP-REF-01`, `PESO-CAN-01`, `VAC-AGENDA-01`), não os textos ilustrativos do desenho.


Fonte: `docs/requisitos.md` (4.1, 7.2, 18), `docs/design/telas/*.png` e `docs/design/html/*.dc.html` (valores abaixo extraídos do HTML). Telas desenhadas: 2A, 2B, 3A, 3B (portal) e 1A/1B/1C (mobile, reaproveitadas no atendimento do portal). Demais telas seguem os padrões daqui. Nomes e valores clínicos nos exemplos são fictícios.

---

## 1. Design tokens

### 1.1 CSS custom properties (colar em `src/styles/tokens.css`)

```css
:root {
  /* Cores base */
  --color-ground: #F5F1E8;        /* fundo geral */
  --color-surface: #FFFFFF;       /* cartões, painéis */
  --color-sand: #EFEAE0;          /* campos, botões neutros, segmentado, stepper */
  --color-line: #DCD4C4;          /* divisores de lista, contorno de swatch */
  --color-line-strong: #B9AF9B;   /* borda do selo Descartado, alça de sheet */
  --color-ink: #1B2A26;           /* texto principal, botão escuro, aba ativa */
  --color-ink-2: #43514B;         /* texto secundário */
  --color-ink-3: #5B6862;         /* apoio, legendas, labels */
  --color-scrim: #4B5A54;         /* fundo de modal/sheet */

  /* Ação */
  --color-pine: #1E5D4A;          /* primário */
  --color-pine-dark: #144536;     /* menu lateral, texto em tonal, links */
  --color-pine-light: #DDEBE3;    /* tonal, sincronizado, resolvido */
  --color-pine-line: #9CC2B0;     /* borda do selo Resolvido */
  --color-on-pine-dark: #E8F1EC;  /* texto do menu */
  --color-on-pine-dark-2: #C9DDD3;/* apoio no menu */
  --color-terracotta: #B4532A;    /* contador de pendências */

  /* Semânticas (texto / fundo) */
  --color-critical: #9B1C1C;      --color-critical-bg: #FCE9E7;
  --color-warning: #6E4400;       --color-warning-bg: #FFEFC2;
  --color-info: #164E75;          --color-info-bg: #E1EFF8;
  --color-offline: #1F4560;       --color-offline-bg: #E3EBF1;
  --color-corrected: #7E3616;     --color-corrected-bg: #F6E2D6; /* selo "corrigida", avatar */

  /* Tipografia */
  --font-display: 'Bricolage Grotesque', 'Atkinson Hyperlegible', system-ui, sans-serif; /* opsz 12..96, wght 500..800 */
  --font-body: 'Atkinson Hyperlegible', system-ui, sans-serif;                          /* 400, 700 */
  --display-tracking: -0.01em;
  --display-weight: 600;
  --fs-h1: 52px;        /* título de página ("Hoje", "Thor"); line-height 1.05 */
  --fs-kpi: 52px;       /* número de cartão de resumo; 56px na aderência */
  --fs-modal-title: 30px;
  --fs-h2: 24px;        /* título de cartão/seção */
  --fs-value-lg: 40px;  /* valor de sinal vital na linha de aferição */
  --fs-value-md: 26px;  /* valor na linha do tempo */
  --fs-value-xl: 72px;  /* campo de valor em edição (bloqueio) */
  --fs-brand: 26px;
  --fs-lead: 17px;      /* subtítulo de página, nome em lista de alertas, rótulo de linha */
  --fs-body: 16px;
  --fs-button: 15px;    /* 14px em botões 40px; 16px em botões 52px */
  --fs-support: 14px;
  --fs-small: 13px;
  --fs-label: 12px;     /* rótulo acima de campo/valor */
  --lh-body: 1.5;

  /* Raios */
  --radius-card: 28px;       /* cartões de seção */
  --radius-kpi: 24px;        /* cartões de resumo, faixa de conflito, banner */
  --radius-modal: 32px;
  --radius-sync: 22px;
  --radius-field: 16px;      /* select/textarea de formulário */
  --radius-nav: 14px;        /* item do menu */
  --radius-icon: 12px;       /* quadrado de ícone 36/40px */
  --radius-badge-severity: 999px;
  --radius-badge-state: 8px;
  --radius-pill: 999px;      /* botões = altura/2 */

  /* Sombras */
  --shadow-card: 0 1px 2px rgba(27,42,38,.06), 0 10px 30px rgba(27,42,38,.05);
  --shadow-modal: 0 30px 80px rgba(20,40,32,.35);
  --shadow-hairline: inset 0 0 0 1px #DCD4C4;

  /* Espaçamento (base 4) */
  --space-1: 4px;  --space-2: 8px;  --space-3: 12px; --space-4: 16px;
  --space-5: 20px; --space-6: 24px; --space-7: 28px; --space-8: 32px;
  --space-10: 40px; --space-12: 48px; --space-14: 56px;
  --page-padding: 36px 48px 48px;  /* main do portal */
  --page-gap: 28px;                /* entre blocos do main */
  --grid-gap: 24px;

  /* Layout */
  --sidebar-width: 248px;
  --aside-width: 320px;            /* coluna lateral da ficha */
  --bp-narrow: 900px;
}
```

Fontes: `https://fonts.googleapis.com/css2?family=Atkinson+Hyperlegible:wght@400;700&family=Bricolage+Grotesque:opsz,wght@12..96,500..800&display=swap`. Ícones: Lucide (stroke), 16–20 px em selos/botões, `flex:none`.

### 1.2 Componentes

**Botões (pílula, `border:0`, `font-weight:700`, `gap:8px`, ícone opcional à esquerda)**

| Tamanho | Altura | Padding | Fonte | Uso |
|---|---|---|---|---|
| sm | 40 | 0 18px | 14 | ações em linha (Reconhecer, Resolver, Descartar) |
| md | 44 | 0 19px | 14–15 | toolbar, "Revisar", "Ver histórico completo", abas |
| lg | 48 | 0 21px | 15 | padrão (ex. "Novo atendimento", Reaferir) |
| xl | 52 | 0 23px | 16 | rodapé de modal |

| Variante | Fundo | Texto |
|---|---|---|
| Primária | `--color-pine` | #fff |
| Escura (confirmar em modal, "Revisar") | `--color-ink` | #fff |
| Tonal | `--color-pine-light` | `--color-pine-dark` |
| Neutra | `--color-sand` | `--color-ink` |
| Texto | transparent | `--color-pine-dark` |
| Desabilitada | `--color-sand` | `--color-ink-3` + `aria-disabled` |

Uma única primária por tela. Ação destrutiva/irreversível = botão Escuro com verbo explícito ("Descartar alerta", "Anonimizar tutor"), nunca vermelho.

**Selo de severidade** (pílula 999px, `padding:4px 10px`, 13–14px/700, `gap:6px`, ícone obrigatório)

| Severidade | Fundo / texto | Ícone Lucide |
|---|---|---|
| Crítico | #FCE9E7 / #9B1C1C | `octagon-alert` |
| Atenção | #FFEFC2 / #6E4400 | `triangle-alert` |
| Informativo | #E1EFF8 / #164E75 | `info` |
| corrigida / Versão original, preservada | #F6E2D6 / #7E3616 | `history` |
| Offline | #E3EBF1 / #1F4560 | `cloud-off` |
| Acima/Abaixo da ref. (na linha do tempo) | #E3EBF1 / #1F4560, 12px | `arrow-up`/`arrow-down` |

**Selo de estado do alerta** (raio 8px, `padding:4px 10px`, borda 1.5px, 13px/700)

| Estado | Fundo | Texto | Borda | Ícone |
|---|---|---|---|---|
| Aberto | #1B2A26 | #fff | #1B2A26 | círculo com ponto |
| Reconhecido | #fff | #1B2A26 | #1B2A26 | `eye` |
| Descartado | #EFEAE0 | #43514B | #B9AF9B | `x` |
| Resolvido | #DDEBE3 | #144536 | #9CC2B0 | `circle-check` |

**Controle segmentado**: trilho `background:#EFEAE0; padding:4px; gap:2px; border-radius:24px` (22px na versão 36). Opção `flex:1; height:40px` (36 compacta); ativa = `#fff`, `--shadow-card`, texto ink 700; inativa = transparente, `#43514B` 400. `role="radiogroup"`/`radio` (escolha de valor) ou `tablist` (filtro de lista).

**Abas da ficha**: botões `height:44px; padding:0 18px; border-radius:22px; 15px`; ativa `#1B2A26`/#fff/700; inativa transparente/`#43514B`/400; `gap:6px`, rolagem horizontal em telas estreitas.

**Stepper (+/−)**: rótulo 17/700 + apoio 13px (`Ideal: 4 a 5 de 9`) à esquerda; à direita botões circulares 56×56 `#EFEAE0`, valor central em display 40px, `gap:14px`. No portal pode reduzir para 48×48. Botões com `aria-label="Diminuir/Aumentar condição corporal"`; valor com `aria-live="polite"`.

**Indicador de sincronização** (`padding:12px 16px; border-radius:22px; min-height:68px; gap:12px`; título 15/700, apoio 13px "Última sincronização hoje, 07:42")

| Estado | Fundo / texto | Ícone | Título |
|---|---|---|---|
| Offline | #E3EBF1 / #1F4560 | `cloud-off` | Offline · N registros pendentes de envio |
| Sincronizando | #DDEBE3 / #144536 | `refresh-cw` (gira; parado se reduced-motion) | Sincronizando 2 de 3 registros |
| Sincronizado | #DDEBE3 / #144536 | `circle-check` | Tudo sincronizado |
| Conflito | #FFEFC2 / #6E4400 | `triangle-alert` | N registro(s) em conflito precisa(m) de revisão |

Nunca vermelho. No portal (online por padrão) aparece no subtítulo da página ("sincronizado às 09:14") e o estado Conflito vira a faixa de conflitos do Painel.

**Menu lateral**: `width:248px; background:#144536; color:#E8F1EC; padding:28px 16px; gap:32px`. Marca: quadrado 40×40 raio 12 branco com logo pinho + "PetLives" display 26/600 #fff. Item: `height:46px; padding:0 14px; border-radius:14px; gap:12px; 16px`; ativo `#fff` fundo, `#144536` texto, 700, `aria-current="page"`; inativo transparente 400. Contador: `min-width:24px; height:22px; padding:0 7px; border-radius:11px; #B4532A; #fff; 12px/700`. Rodapé: cartão usuário `padding:12px; border-radius:16px; background:rgba(255,255,255,.08)`, avatar 40 circular #F6E2D6/#7E3616 com iniciais, nome 14/700 #fff, "Perfil · Empresa" 13px #C9DDD3; linha "Idioma: Português (Brasil)" 13px #C9DDD3.

**Cartões**: seção `#fff; radius 28; --shadow-card; padding 24px 28px 16px` (ficha cabeçalho `padding:32px`); cartão de resumo `radius 24; padding 22px 24px; gap 6px`, ícone 36×36 raio 12 #DDEBE3/#144536 + rótulo 15px #43514B, número display 52, apoio 14px #5B6862. Sem bordas; separação por sombra. Linhas de lista: `padding:12px 0` (18px na central de alertas) e `border-bottom:1px solid #DCD4C4` (exceto a última).

**Campos**: filtro de toolbar = select `height:44px; padding:0 16px; radius 22; #fff; --shadow-card; min-width:180px`, label 12px #5B6862 `padding-left:14px` acima. Campo de formulário = `height:52px; padding:0 16px; radius 16; background:#EFEAE0; 16px`; textarea `padding:14px 16px; radius 16`; label 14/700 acima, `gap:6px`; "(obrigatório)" no próprio label. Erro: borda inferior 3px #9B1C1C + mensagem 15/700 #9B1C1C com ícone, ligada por `aria-describedby`.

**Linha de aferição** (atendimento): `min-height:80px; padding:12px 20px; radius 20`, separadores `inset 0 -1px 0 #DCD4C4`. Esquerda: nome 17/700 + "ref. 60 a 140 bpm" 13px #5B6862. Direita: valor display 40 + unidade 16px #43514B. Estados: fora da faixa = fundo #FFEFC2, apoio 13/700 #6E4400 "Acima da referência (ref. 37,5 a 39,2 °C)" com ícone, valor #6E4400; contando = fundo #DDEBE3, "Contando…" #144536; vazio = "--".

**Modal**: scrim #4B5A54 (opacidade 0.6 sobre a página no portal); caixa `width:560px; radius 32; padding 32; gap 20; --shadow-modal`; título display 30; contexto 15px #43514B; rodapé botões xl alinhados à direita (Cancelar neutro + confirmação escura). Foco preso, Esc fecha, foco volta ao gatilho.

**Painel lateral (drawer)**: para criar/editar em Cadastros; largura 560px, à direita, mesmo estilo do modal com raio 32 só à esquerda. <900px vira página inteira.

**Banner/faixa**: `padding:16px 24px; radius 24; gap 14px`, cor semântica, texto 16/700, ação md à direita.

---

## 2. Navegação e arquitetura de informação

Layout: menu lateral fixo + `main` (`padding:36px 48px 48px; gap:28px`). Cabeçalho de página: H1 display 52 + subtítulo 17px #43514B; filtros/ação primária alinhados à direita (`align-items:flex-end`). Breadcrumb 14px #5B6862 ("Animais › Thor") em páginas de detalhe.

| Item (ícone Lucide) | Rota | Admin | Vet | Observador | Tutor |
|---|---|---|---|---|---|
| Painel (`layout-dashboard`) | `/` | ✅ | ✅ | ✅ leitura | → `/meus-animais` |
| Animais (`paw-print`) | `/animais` | ✅ | ✅ | ✅ leitura, sem tutor | ✅ só os seus ("Meus animais") |
| Atendimentos (`stethoscope`) | `/atendimentos` | ✅ | ✅ | ✅ leitura | ❌ |
| Agenda (`calendar`) | `/agenda` | ✅ | ✅ | ✅ leitura | ❌ (vê na ficha) |
| Sincronização (`refresh-cw`) + contador terracota | `/sincronizacao` | ✅ resolve | ✅ vê os seus | ❌ | ❌ |
| Relatórios (`file-bar-chart`) | `/relatorios` | ✅ | ✅ | ✅ sem dados de tutor | ❌ |
| **Cadastros** (grupo, rótulo 12px #C9DDD3 maiúsculas) | | só Admin | | | |
| Empresas e endereços (`building-2`) | `/cadastros/empresas` | ✅ | | | |
| Usuários e vínculos (`users`) | `/cadastros/usuarios` | ✅ | | | |
| Tutores (`contact`) | `/cadastros/tutores` | ✅ (Vet cadastra pelo form do animal) | | | |
| Catálogos (`library`) → Espécies, Raças, Vacinas, Alimentos, Faixas de referência, Limites rígidos, Regras de alerta | `/cadastros/catalogos/:tipo` | ✅ (Vet: botão "Sugerir", ver 3.15) | | | |
| Auditoria (`scroll-text`) | `/auditoria` | ✅ | | | |
| Privacidade/LGPD (`shield`) | `/privacidade` | ✅ | | | |

- Contador de Sincronização = conflitos abertos visíveis ao usuário; some quando 0; `aria-label="Sincronização, 3 conflitos"`.
- **Observador**: mesmos itens de leitura; nenhum botão de escrita renderizado (não só desabilitado); tutor exibido como "Tutor vinculado" sem nome/contato; selo de perfil "Somente leitura" no cartão do usuário.
- **Tutor**: menu reduzido a "Meus animais" e "Minha conta"; sem alertas clínicos internos, sem auditoria.
- Rotas sem permissão: guarda de rota redireciona para `/sem-permissao` (estado padrão 3.0). API sempre revalida; a UI só esconde.
- **<900px**: menu vira barra superior 64px (#144536) com marca + botão "Menu" (`aria-expanded`) que abre gaveta à esquerda 280px com os mesmos itens; `main` `padding:20px 16px`.

---

## 3. Telas

### 3.0 Estados padrão (aplicam-se a todas)

| Estado | Visual | Texto |
|---|---|---|
| Carregando | skeleton nos cartões (blocos #EFEAE0, sem shimmer se reduced-motion); `aria-busy="true"` | — |
| Vazio | cartão com ícone 40 #5B6862, título 17/700, apoio 14, ação tonal opcional | "Nenhum animal encontrado com esses filtros." · "Limpar filtros" |
| Erro | banner atenção (#FFEFC2) no topo do cartão, ícone `triangle-alert` | "Não foi possível carregar os dados. Verifique a conexão e tente de novo." · "Tentar de novo" |
| Sem permissão | página com ícone `lock`, H1 26 | "Você não tem acesso a esta área." · "Voltar ao início" |
| Salvo | toast inferior 16px, fundo #1B2A26/#fff, 5 s, `role="status"` | "Atendimento salvo." |
| Sessão expirada | modal | "Sua sessão expirou. Entre de novo para continuar." |

Datas `dd/mm/aaaa`, horas `HH:mm`, decimais com vírgula ("32,4 kg"), unidades com espaço ("39,8 °C").

### 3.1 Login — `/entrar` (público)
- Layout: fundo ground, cartão central 440px (radius 28, padding 32), logo vertical no topo, tagline "SAÚDE ANIMAL EM CAMPO" 12px #5B6862.
- Campos: E-mail, Senha (botão "Mostrar senha"). Ação: primária lg largura total "Entrar"; texto "Esqueci a senha".
- Estados: erro genérico "E-mail ou senha incorretos." (não revela qual); bloqueio por tentativas "Muitas tentativas. Tente de novo em 15 minutos."; carregando = botão com spinner e texto "Entrando…".
- Após login: Tutor → `/meus-animais`; demais → `/`.
- <900px: cartão ocupa largura com margem 16.

### 3.2 Esqueci a senha — `/esqueci-senha`
- Campo E-mail; primária "Enviar link". Confirmação sempre igual: "Se este e-mail estiver cadastrado, você receberá um link em alguns minutos." Link "Voltar para entrar".

### 3.3 Redefinir senha — `/redefinir-senha?token=`
- Campos Nova senha, Confirmar senha; regras listadas abaixo com ícone check/x + texto (mín. 10 caracteres etc.). Primária "Salvar nova senha".
- Token inválido/expirado: "Este link expirou. Peça um novo." + "Pedir novo link".

### 3.4 Painel "Hoje" (2A) — `/` · Admin, Vet, Observador
- Cabeçalho: H1 "Hoje"; subtítulo "Quarta-feira, 30 de setembro · sincronizado às 09:14"; filtros Local e Espécie (selects de toolbar; aplicam a toda a página; persistem na URL `?local=&especie=`).
- Seções (ordem):
  1. Grade 3 cartões de resumo: "Animais ativos" (248 · "131 cães · 54 gatos · 22 equinos"), "Atendimentos da semana" (37 · "12 hoje"), "Alertas abertos" (12 · "2 críticos · 6 atenção · 4 informativos").
  2. Faixa de conflitos (só se >0; Admin/Vet): fundo atenção, "3 itens em conflito de sincronização exigem revisão" + botão escuro md "Revisar" → `/sincronizacao`.
  3. Central de alertas (cartão `padding:16px 32px 24px`): H2 + segmentado compacto "Em andamento | Descartados | Resolvidos". Linha em grade `120px | 1fr | 128px | 320px`: selo severidade · "Estrela · FC 72 bpm" (nome 17/700 + valor 400 #43514B) e regra 13px "Regra FC-EQU-02 · equinos adultos: acima de 60 bpm em repouso" · selo estado · ações (Reconhecer tonal sm, Resolver texto sm, Descartar texto sm). Nome do animal é link para a ficha. Ordenação: severidade, depois data. Rodapé 13px: "Alertas são sinalizações de apoio; a conduta é do veterinário. Descartar exige motivo e fica na auditoria."
  4. Grade 3 cartões: Agenda sanitária (nome 16/700, vacina 13px; à direita "Atrasada 18 d" crítico >14 d, "Atrasada 10 d" atenção, "em 18 dias" info — sempre com texto, cor reforça), Partos previstos ("Coelha · dia 24 de 31", data "07/10"), Plano alimentar ("86%" display 56 + "aderência nos últimos 7 dias", lista "6 execuções pendentes hoje", "pendente" / "atrasada 40 min" atenção). Cada cartão tem link texto "Ver agenda" → `/agenda`.
- Ações de alerta:
  - **Reconhecer**: imediato, estado → Reconhecido, toast "Alerta reconhecido." com "Desfazer" 5 s.
  - **Resolver**: popover com campo opcional "Como foi resolvido" + "Marcar como resolvido"; estado → Resolvido; sai da aba Em andamento.
  - **Descartar**: abre 2B.
  - Observador: coluna de ações oculta.
- Estados: vazio da central "Nenhum alerta em andamento." ; agenda vazia "Nenhuma vacina atrasada ou a vencer em 30 dias."
- <900px: cartões de resumo em 1 coluna (ou carrossel 2 col ≥600); linha de alerta empilha: selos lado a lado, texto, ações em linha com quebra; grade inferior 1 coluna; filtros viram linha rolável abaixo do H1 (H1 40px).

### 3.5 Descartar alerta (2B) — modal sobre o Painel/ficha · Admin, Vet
- Título "Descartar alerta"; contexto "Thor · temperatura 39,8 °C, acima da referência (regra TEMP-CAN-01)".
- "Motivo (obrigatório)": select — Falso positivo: animal agitado na aferição · Erro de aferição · Já tratado em outro atendimento · Outro (exige observação).
- "Observação": textarea (obrigatória se Outro).
- Nota 13px: "O alerta não é apagado: o descarte fica na auditoria com seu nome, motivo e horário."
- Rodapé: "Cancelar" (neutra xl) · "Descartar alerta" (escura xl, desabilitada até motivo).
- <900px: vira sheet inferior (radius 32 32 0 0, alça 40×5 #B9AF9B), botões largura total.

### 3.6 Animais — lista `/animais` · Admin, Vet, Observador (leitura); Tutor vê 3.20
- Cabeçalho: H1 "Animais"; primária "Cadastrar animal" (Admin/Vet).
- Toolbar: busca (nome, identificação/microchip, tutor — tutor não pesquisável por Observador), filtros Local, Espécie, Situação (Ativos/Inativos/Óbito).
- Tabela em cartão: avatar circular 40 (foto ou iniciais #DDEBE3), Nome (link), Espécie · raça, Sexo, Idade ("4 anos" ou "~4 anos" se estimada), Local, Último atendimento, Alertas (selo severidade mais alto + contagem). Paginação 25/página, ordenação por coluna (`aria-sort`).
- Vazio sem cadastro: "Nenhum animal cadastrado ainda." + "Cadastrar animal".
- <900px: tabela vira lista de cartões (nome, espécie · raça, local, selo).

### 3.7 Animais — cadastrar/editar `/animais/novo`, `/animais/:id/editar` · Admin, Vet (Tutor: cadastrar os seus)
- Página com cartão de formulário em seções (H2 24), coluna única 720px máx., barra de ações fixa no rodapé ("Cancelar" neutra, "Salvar animal" primária).
- Seções e campos:
  1. **Identificação básica**: Nome*, Espécie* (catálogo), Raça* (combobox filtrado pela espécie; opções fixas "SRD (sem raça definida)" e "Cruzamento" → abre "Raças do cruzamento" multi-seleção 2+), Sexo* (segmentado Macho | Fêmea | Indefinido), Castrado (sim/não/desconhecido).
  2. **Nascimento**: segmentado "Data real | Estimada"; real = data; estimada = idade aproximada (anos + meses) e o sistema grava data estimada com selo "estimada".
  3. **Aparência**: Pelagem, Resenha (textarea: marcas, manchas), Foto (upload opcional).
  4. **Identificações** (lista repetível): Tipo (Microchip, Tatuagem, Brinco, Registro de associação, Outro) + Número; "Adicionar identificação"; remover por linha. Validação de duplicidade: "Este microchip já está no animal Luna."
  5. **Genitores**: Mãe e Pai, cada um segmentado "Animal cadastrado | Externo"; interno = busca de animal (filtra sexo e espécie); externo = nome + raça + registro opcional. Impede ciclo ("Um animal não pode ser genitor de si mesmo ou de um ancestral.").
  6. **Tutor e local**: Tutor* (busca; "Cadastrar novo tutor" abre drawer de Tutor) — Observador nunca vê; Empresa e Endereço* (endereço filtrado pelos vínculos do usuário).
- Erros por campo abaixo do campo; resumo de erros no topo com links ("Corrija 2 campos para salvar.").
- Edição de campos clínicos não acontece aqui (correção é por 3.10). Edição de cadastro grava histórico.
- <900px: campos em largura total; barra de ações fixa com botões 50/50.

### 3.8 Ficha do animal (3A/3B) — `/animais/:id` · Admin, Vet, Observador (leitura), Tutor (3.20)
- Breadcrumb "Animais › Thor".
- **Cabeçalho** (cartão padding 32, gap 28): avatar 120 circular; H1 "Thor"; "Golden retriever · 4 anos · Macho"; selos de alerta ativos; primária lg "Novo atendimento" (Admin/Vet) e texto "Editar cadastro". Grade 5 colunas de dados (label 12px, valor 15px): Nascimento, Pelagem e resenha, Identificação, Tutor (oculto p/ Observador), Local.
- Abas (componente 1.2), sincronizadas com `?aba=historico|vacinas|reproducao|plano|genealogia`. Layout: coluna principal + aside 320px "Alertas ativos" (selo, título 16/700, regra · data, ações Reconhecer/Resolver/Descartar).
- **Histórico**
  - Cartão "Evolução do peso": valor atual display 30 "32,4 kg" + "30/09/2026 · dentro da faixa"; legenda "Faixa verde: referência da raça. Anel laranja: valor corrigido."; gráfico de linha (pinho) sobre banda da raça (#DDEBE3); ponto corrigido com anel #B4532A. Seletor de métrica segmentado "Peso | Temperatura | ECC"; período (6 m, 1 a, Tudo). SVG com `<title>`/`<desc>` e botão "Ver como tabela".
  - Cartão "Linha do tempo": nota "Registros são imutáveis: uma correção cria nova versão e mantém a original." Item: data/hora à esquerda (88px, 13px), marcador 12px pinho + trilho 2px #DCD4C4, título 18/700, valores display 26 com rótulos 12px, selos ("Acima da ref."), linha de autoria 13px "Autor: … · Evento: 30/09 08:52 · Registro: 30/09 09:12 · Dispositivo: App Android". Registro corrigido: valor original riscado (display 22 #5B6862, `<s>`) com selo "Versão original, preservada", "Motivo da correção: …" 14px #7E3616, e autoria da correção. Ação por item (Admin/Vet autorizado): texto sm "Corrigir" → 3.10. Filtros por tipo (Aferições, Vacinas, Reprodução, Plano, Observações). Rodapé "Ver histórico completo" (neutra md) / paginação incremental.
- **Vacinas**: tabela Vacina, Dose, Data, Lote, Aplicador, Próxima dose (com status em texto: "Atrasada 18 d", "em 18 dias", "Em dia"); primária "Registrar vacina" (drawer: vacina do catálogo, dose, data, lote, validade, próxima dose sugerida editável).
- **Reprodução** (fêmeas; machos mostram só eventos como pai): cartão de status derivado (display 26: "Gestante · dia 51 de 65", "Parto previsto 14/10/2026", "Vazia", "Em cio"), com nota "Status calculado a partir dos eventos.". Lista de eventos (cio, cobertura/inseminação com reprodutor interno/externo, diagnóstico de gestação, parto com nº de filhotes vivos/natimortos, aborto). "Registrar evento" (drawer com campos por tipo). Parto pode criar filhotes ("Cadastrar filhotes" pré-preenche genitores).
- **Plano alimentar**: versão vigente (cartão: alimento, quantidade, horários, início, prescritor, "Versão 3 · desde 01/09/2026"; link "Versões anteriores"); aderência display 56 "86%" + "nos últimos 7 dias" e barras diárias; checklist de execuções do dia (checkbox 24px com rótulo "Ração terapêutica · 12:00", estado em texto "feito 12:04 por Rafael (tutor)", "pendente", "atrasada 40 min"). "Nova versão do plano" (Admin/Vet) cria versão; não edita a vigente.
- **Genealogia**: árvore 3 gerações (animal → pais → avós → bisavós) horizontal, nós cartão 200×64 (nome 15/700, raça 13px), externos com selo "externo" e borda tracejada #B9AF9B, desconhecidos "Não informado". Nós internos são links. Alternativa acessível: lista aninhada (`role="tree"`).
- <900px (3B): avatar 72, H1 40, dados em 2 colunas, abas roláveis horizontalmente, aside "Alertas ativos" sobe para antes das abas (colapsável), gráfico 100% largura com altura 220, linha do tempo com data acima do título (sem coluna de 88px).

### 3.9 Novo atendimento — `/animais/:id/atendimentos/novo` · Admin, Vet
Adaptação desktop de 1A/1B/1C. Grade 2 colunas (≥1200): esquerda aferições, direita contador e avaliação; <1200 uma coluna 720px.
- Topo: breadcrumb, H1 "Novo atendimento", contexto "Thor · Golden retriever · 4 anos · Macho" + "Rafael Menegazzo · Clínica-escola Unisul, Pedra Branca"; data/hora do evento (padrão agora, editável).
- **Sinais vitais** (cartão, linhas de aferição 1.2): Temperatura (°C), Frequência cardíaca (bpm), Frequência respiratória (rpm), TPC (s), Peso (kg). Clicar na linha foca input inline (display 40, `inputmode="decimal"`, aceita vírgula). Referência sempre visível ("ref. 60 a 140 bpm", "ref. da raça 29 a 34 kg").
- **Contador FC/FR** (cartão): segmentado "FC · batimentos | FR · respirações"; cronômetro display 52 tabular "00:09"; botão circular 168 pinho "Toque a cada batida/respiração" com contagem display 64 — no portal também tecla Espaço; janela 15 s com resultado "6 × 4 = 24 rpm (parcial)"; "Usar valor" preenche a linha; "Zerar".
- **Peso**: valor + segmentado "Balança | Fita | Estimado" (método obrigatório).
- **Hidratação**: segmentado "Normal | Leve | Moderada | Intensa".
- **Condição corporal**: stepper 1–9, "Ideal: 4 a 5 de 9".
- **Anamnese** (formulário estruturado): Queixa principal; Apetite (segmentado Normal/Reduzido/Ausente/Aumentado); Ingestão de água; Fezes; Urina; Vômito (sim/não + detalhes); Comportamento; Medicações em uso; campo livre.
- **Observações**: textarea.
- **Fora da faixa (1B)**: linha fica âmbar com "Acima da referência (ref. 37,5 a 39,2 °C)"; abaixo, cartão atenção radius 24: "**Sinalização de apoio.** A conduta é sua e o registro não é bloqueado." + "Reaferir" (neutra lg, limpa e foca o campo) / "Manter e anotar" (texto lg, abre nota curta obrigatória vinculada à aferição). Salvar continua habilitado.
- **Limite rígido (1C)**: valor fora do limite físico → sublinhado 3px #9B1C1C, valor em crítico, mensagem "Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação." e botão tonal "Você quis dizer 39,8 °C? Usar este valor" (quando houver sugestão por vírgula/dígito). "Finalizar atendimento" fica desabilitado com `aria-describedby` apontando o erro. É o único bloqueio.
- Rodapé fixo: "Cancelar" (neutra; confirma descarte se houver dados: "Descartar este atendimento? Os dados digitados serão perdidos.") · "Salvar rascunho" (texto) · "Finalizar atendimento" (primária). Ao finalizar: toast "Atendimento salvo." e volta à ficha com o item no topo da linha do tempo; alertas gerados aparecem no aside.
- <900px: uma coluna, linhas idênticas ao mobile 1A, botão contador 168, rodapé fixo com 2 botões (Finalizar ocupa 1.4fr).

### 3.10 Corrigir registro — modal · Admin; Vet (autor ou [pendente])
- Título "Corrigir registro"; contexto "Peso · 12/09/2026 10:20 · registrado por Dra. Helena Bortolini".
- Mostra "Valor atual" (display 26, leitura) e "Valor novo*" (mesmas validações de limite rígido/faixa do 3.9).
- "Motivo da correção (obrigatório)" textarea, mín. 10 caracteres.
- Nota: "A versão original é preservada e continua visível na linha do tempo."
- Rodapé: "Cancelar" · "Salvar correção" (escura, desabilitada até valor diferente + motivo).
- Sem permissão: ação "Corrigir" não aparece.

### 3.11 Atendimentos — lista `/atendimentos` · Admin, Vet, Observador
- H1 "Atendimentos"; filtros Período (padrão 7 dias), Local, Espécie, Veterinário, "Com alertas".
- Tabela: Data/hora do evento, Animal (link ficha), Espécie, Local, Autor, Origem (selo "App" / "Portal"), Alertas (selo), Sincronização (selo "Pendente" offline-style se veio com atraso, "Corrigido" se houver nova versão). Linha abre detalhe do atendimento (drawer leitura com aferições e autoria; ação "Corrigir" por campo).
- Vazio: "Nenhum atendimento no período."
- <900px: cartões.

### 3.12 Agenda — `/agenda` · Admin, Vet, Observador
- H1 "Agenda"; filtros Local, Espécie, Período; abas (segmentado) "Sanitária | Reprodutiva | Plano alimentar".
- **Sanitária**: dois grupos — "Atrasadas" (ordem por dias de atraso; status "Atrasada 18 d" crítico ≥15 d, atenção <15 d) e "A vencer" (30 dias; "em 18 dias" info). Colunas: Animal, Vacina · dose, Data prevista, Status, Local, ação "Registrar vacina" (Admin/Vet). Exportar CSV.
- **Reprodutiva**: Partos previstos (Animal, "Égua · dia 331 de 340", Data prevista, Local) ordenados por data; seção "Diagnósticos de gestação pendentes".
- **Plano alimentar**: execuções pendentes/atrasadas de hoje e dos últimos 7 dias (Animal, Item · horário, Status "pendente"/"atrasada 40 min", Responsável); aderência por animal (% com texto).
- Vazios: "Nenhuma vacina atrasada ou a vencer.", "Nenhum parto previsto nos próximos 60 dias.", "Nenhuma execução pendente."
- <900px: listas em cartão, abas roláveis.

### 3.13 Central de conflitos de sincronização — `/sincronizacao` · Admin (resolve), Vet (vê os seus, resolve se autor e permitido) — **novo desenho**
Objetivo: revisar registros em que servidor e dispositivo divergem e escolher o valor válido, sem perder nenhum dos dois.
- Cabeçalho: H1 "Sincronização"; subtítulo "3 conflitos aguardando revisão · última sincronização recebida hoje, 09:14". Indicador de sincronização (estado Conflito) no topo.
- Segmentado: "Em aberto (3) | Resolvidos". Filtros: Entidade (Animal, Atendimento, Vacina, Plano, Evento reprodutivo), Local, Dispositivo, Autor.
- **Lista (esquerda, 400px)**: item com ícone `triangle-alert` + selo "Conflito" (atenção, texto + ícone), "Thor · Atendimento 30/09", "2 campos divergentes", "App Android · Dra. Helena · 09:12". Item selecionado com fundo #EFEAE0 e `aria-current`.
- **Detalhe (direita)**: cartão por campo divergente, tabela de 2 colunas lado a lado:

  | | Servidor | Dispositivo |
  |---|---|---|
  | Valor | 32,1 kg | 32,4 kg |
  | Autor | Dr. Marcos Lemos | Dra. Helena Bortolini |
  | Origem | Portal | App Android (ID A1B2) |
  | Registrado em | 30/09 08:58 | 30/09 09:12 (evento 08:52) |

  Escolha por radio grande (cartão clicável inteiro, 52px+): "Manter valor do servidor" / "Usar valor do dispositivo"; selecionado = borda 2px #1E5D4A + ícone `circle-check` + texto "Selecionado" (nunca só cor). Campos sem divergência ficam recolhidos ("Mostrar 6 campos iguais").
- "Observação da resolução" (opcional; obrigatória se o valor descartado era clínico fora de faixa).
- Ações: "Resolver conflito" (primária, habilitada quando todos os campos têm escolha) · "Resolver depois" (texto). Nota: "O valor não escolhido fica preservado no histórico e na auditoria."
- **Resolvidos**: lista com selo "Resolvido" (estado), "Valor escolhido: dispositivo (32,4 kg)", quem resolveu e quando; abrir mostra comparação somente leitura.
- Estados: vazio "Nenhum conflito em aberto. Tudo sincronizado." (ícone `circle-check`, tons pinho claro); Vet sem conflitos próprios idem; erro de concorrência "Este conflito já foi resolvido por Admin Carla às 09:20." com "Atualizar".
- <900px: lista em tela cheia; selecionar abre detalhe em página com "Voltar"; tabela vira dois cartões empilhados "Servidor" e "Dispositivo".

### 3.14 Cadastros — padrão CRUD genérico · Admin
Aplicado a: Empresas e endereços, Tutores, Espécies, Raças, Vacinas, Alimentos, Faixas de referência, Limites rígidos, Regras de alerta (e Usuários, com extras em 3.15).
- **Lista** `/cadastros/<entidade>`: H1 nome da entidade; primária "Adicionar <entidade>"; busca (debounce 300 ms); filtros específicos; toggle "Mostrar inativos"; tabela com paginação (25/página, "1–25 de 132", Anterior/Próxima). Coluna final com ações texto sm "Editar" e menu "…" (Histórico, Inativar/Reativar).
- **Criar/editar**: drawer 560px à direita (página inteira para formulários longos: Empresas, Regras de alerta). Rodapé "Cancelar" · "Salvar". Confirma saída com alterações não salvas.
- **Exclusão lógica**: "Inativar" abre modal "Inativar Golden retriever? Ele deixa de aparecer em novos cadastros, mas os registros existentes são mantidos." Botão escuro "Inativar". Se houver dependência impeditiva, explicar ("Esta raça está em 42 animais ativos.").
- **Histórico de alterações**: aba no drawer — lista de versões (quem, quando, campo: antes → depois).
- **Campos por entidade**:

| Entidade | Colunas da lista | Campos do formulário |
|---|---|---|
| Empresas e endereços | Nome, CNPJ, Nº endereços, Situação | Empresa: nome, CNPJ, contato. Endereços (lista): apelido, CEP (busca automática), logradouro, nº, bairro, cidade, UF, coordenadas (lat/long + mapa para ajustar pino), tipo (clínica, propriedade, abrigo); ação "Avaliação ambiental" → 3.16 |
| Tutores | Nome, CPF mascarado (***.123.456-**), Telefone, Nº animais | Nome, CPF, e-mail, telefone, endereço, consentimento LGPD (data/versão do termo, leitura) |
| Espécies | Nome, Nome científico | Nome, nome científico, ícone |
| Raças | Nome, Espécie, Porte | Espécie, nome, porte, faixa de peso adulto |
| Vacinas | Nome, Espécies, Intervalo | Nome, espécies-alvo, nº de doses, intervalo entre doses, reforço (meses), antecedência de aviso (dias) |
| Alimentos | Nome, Tipo, Unidade | Nome, tipo (ração seca, úmida, terapêutica, natural), unidade, kcal/unidade |
| Faixas de referência | Parâmetro, Espécie/raça/idade, Faixa, Validação | Parâmetro, espécie, raça (opcional), faixa etária, mín., máx., unidade, fonte bibliográfica, validado (sim/não), validado por |
| Limites rígidos | Parâmetro, Espécie, Aceito de/até | Parâmetro, espécie, mín. e máx. físicos, mensagem de sugestão |
| Regras de alerta | Código (ex. TEMP-CAN-01), Descrição, Severidade, Ativa, Validação | Código, descrição, parâmetro, condição (acima/abaixo/variação % em N dias/vencimento), limiar, severidade (selo), espécies, ativa, validado |

- Faixas de referência e regras de alerta com `validado=false`: selo atenção "Pendente de validação veterinária" (ícone `triangle-alert` + texto) na lista e no formulário; filtro "Somente pendentes". Alertas gerados por regra não validada mostram o mesmo selo no Painel.
- **Vet** (catálogos): vê listas em leitura e botão tonal "Sugerir alteração" (drawer com justificativa) que cria pendência para o Admin.
- <900px: tabela vira cartões; drawer vira página.

### 3.15 Usuários e vínculos — `/cadastros/usuarios` · Admin
- Lista: Nome, E-mail, Perfil (selo neutro com texto), Vínculos ("Unisul · 2 endereços"), Situação (Ativo/Inativo/Convite pendente), Último acesso.
- Formulário (página): Nome, E-mail, Perfil (segmentado Administrador | Veterinário | Observador | Tutor), CRMV + UF (obrigatório para Veterinário).
- **Vínculos** (seção que muda conforme o perfil):
  - Veterinário: 1..n empresas; para cada empresa, endereços (todos ou seleção). Mensagem se 0: "Veterinário precisa de pelo menos uma empresa."
  - Observador e Tutor: exatamente 1 empresa e 1 endereço (selects simples, não lista). Ao trocar perfil de Vet para Observador com vários vínculos: "Observador tem um único vínculo. Escolha qual manter."
  - Tutor: ligar ao cadastro de Tutor existente (busca) para enxergar seus animais.
  - Administrador: sem vínculo (acesso global), nota explicativa.
- Ações: "Enviar convite" (cria usuário e envia e-mail de definição de senha), "Reenviar convite", "Redefinir senha", "Inativar". Histórico de alterações de perfil/vínculo.
- Regra exibida como texto de apoio sob o seletor de perfil.

### 3.16 Avaliação ambiental do endereço — `/cadastros/empresas/:id/enderecos/:endId/avaliacao` · Admin, Vet vinculado
- Cabeçalho com endereço e mapa pequeno (coordenadas).
- Formulário por blocos (segmentados/checkbox): Abrigo e área coberta, Água (fonte, disponibilidade, qualidade), Higiene e manejo de dejetos, Densidade (nº animais/área), Presença de vetores/pragas, Ventilação e temperatura, Riscos (cercas, objetos, tóxicos), Observações, Fotos.
- Histórico de avaliações (data, autor, resumo), comparação com a anterior; nova avaliação cria registro (imutável, correção pelo padrão 3.10).
- Primária "Salvar avaliação".

### 3.17 Relatórios — `/relatorios` · Admin, Vet, Observador (sem dados pessoais)
- Filtros: Tipo (Atendimentos, Aferições, Vacinação, Reprodução, Aderência alimentar, Alertas), Animal, Endereço, Empresa, Período (obrigatório; máx. 12 meses).
- Pré-visualização em tabela (primeiras 50 linhas) + totais.
- "Exportar CSV" (primária): CSV UTF-8 com BOM, separador `;`, decimal vírgula. Observador: colunas de tutor omitidas e aviso "Dados de tutores não são incluídos no seu perfil." Exportação gera registro na auditoria.
- Vazio: "Nenhum dado para esses filtros."

### 3.18 Auditoria — `/auditoria` · Admin
- Filtros: Período, Usuário, Ação (criar, corrigir, descartar alerta, resolver conflito, exportar, anonimizar, login), Entidade, Animal.
- Tabela somente leitura: Data/hora, Usuário (perfil), Ação, Entidade (link), Detalhe ("Peso: 23,1 → 32,1 kg · motivo: troca de dígitos"), Origem/dispositivo, IP. Expandir linha mostra JSON antes/depois formatado.
- Exportar CSV. Sem ações de edição/exclusão.

### 3.19 Privacidade/LGPD — `/privacidade` · Admin
- Busca de tutor (nome/CPF/e-mail) → cartão do tutor com animais vinculados e consentimentos.
- **Exportar dados do tutor**: gera arquivo (JSON + CSV) com dados pessoais e vínculos; "Gerar exportação"; status e link de download com validade de 24 h; registro na auditoria.
- **Anonimizar tutor**: modal em 2 passos — (1) explica efeitos: "Nome, CPF, contatos e endereço serão substituídos por dados anônimos. Os registros clínicos dos animais são mantidos. Não é possível desfazer." (2) digitar o nome do tutor para confirmar + motivo (select: pedido do titular, fim de finalidade, outro). Botão escuro "Anonimizar tutor". Resultado: tutor aparece como "Tutor anonimizado #4821".
- Lista de solicitações LGPD (data, tipo, status, responsável).

### 3.20 Tutor — `/meus-animais` e `/meus-animais/:id` · Tutor
- Menu: "Meus animais", "Minha conta".
- Home: H1 "Meus animais"; cartões por animal (foto, nome, espécie · raça, próxima vacina com status em texto, "Alimentação de hoje: 2 de 3 feitas").
- Ficha simplificada: abas "Vacinas" (histórico + próximas), "Plano alimentar" (versão vigente em leitura; checklist do dia com checkbox grande 24px, rótulo "Ração úmida · 11:00"; marcar grava autor "tutor" e hora; desmarcar só no mesmo dia), "Dados" (cadastro; pode cadastrar/editar seus animais conforme 4.1). Sem alertas clínicos, sem faixas, sem dados de outros animais.
- Vazio: "Você ainda não tem animais vinculados. Fale com a clínica."
- <900px: cartões em 1 coluna; checklist com alvos 48px.

---

## 4. Acessibilidade e microcopy

### 4.1 Checklist de acessibilidade
- [ ] Contraste ≥ 4,5:1 em texto (paleta da seção 1 já validada: ex. Pinho 7,7:1, Atenção 8,4:1); ≥ 3:1 em ícones e bordas de controle.
- [ ] **Nunca só cor**: severidade, estado do alerta, status de vacina, conflito e seleção sempre com ícone + texto.
- [ ] Alvos de clique 40–52 px no portal (48+ em <900px).
- [ ] Foco visível: `outline: 3px solid #1E5D4A; outline-offset: 2px` (no menu escuro, outline #fff).
- [ ] Navegação completa por teclado; ordem lógica; "Pular para o conteúdo" como primeiro foco.
- [ ] Modais/drawers: `role="dialog"`, `aria-modal`, título em `aria-labelledby`, foco preso, Esc fecha, foco retorna.
- [ ] Segmentados com `radiogroup`/`tablist` e setas; abas da ficha com `tablist`/`tabpanel`.
- [ ] Erros de formulário: `aria-invalid`, `aria-describedby`, resumo no topo com links para os campos.
- [ ] Alertas novos e resultado de ações em `aria-live="polite"`; bloqueio de limite rígido em `role="alert"`.
- [ ] Gráficos SVG com `<title>`/`<desc>` e tabela alternativa; árvore genealógica com lista equivalente.
- [ ] Tabelas com `<th scope>`, `aria-sort`; cartões em <900px mantêm ordem de leitura.
- [ ] `prefers-reduced-motion`: sem spinners giratórios nem shimmer; transições ≤ 150 ms.
- [ ] Zoom 200% e texto aumentado sem perda; blocos crescem em altura; sem texto em imagem.
- [ ] `lang="pt-BR"`; datas e números formatados por `Intl` (pronto para outros idiomas).

### 4.2 Regras de microcopy
- **Alertas são sinais de apoio; a conduta é do veterinário.** Use "Acima da referência", "Sinalização de apoio", nunca "Errado", "Perigo", "Ação necessária" ou diagnóstico ("febre").
- Faixa de referência nunca bloqueia: "o registro não é bloqueado". Só limite rígido bloqueia, e a mensagem diz o porquê e o intervalo aceito ("Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.").
- Sempre mostrar a referência junto do valor ("ref. 60 a 140 bpm") e a regra que gerou o alerta ("Regra TEMP-CAN-01 · cães: acima de 39,2 °C").
- Verbos claros nos botões, com objeto quando ambíguo: "Descartar alerta", "Salvar correção", "Finalizar atendimento". Nada de "OK"/"Sim".
- Ações rastreadas avisam: "fica na auditoria com seu nome, motivo e horário".
- Imutabilidade explícita: "corrigir" (nunca "editar" ou "apagar") para registros clínicos; "inativar" (nunca "excluir") para cadastros.
- Offline/sincronização em tom neutro e informativo: "Offline · 3 registros pendentes de envio", nunca "Erro de conexão" em vermelho.
- Erros dizem o que aconteceu e o que fazer: "Não foi possível carregar os dados. Verifique a conexão e tente de novo."
- Frases curtas, voz ativa, tratamento por "você"; sentence case; números com vírgula decimal e unidade com espaço.
- Dados de tutor nunca aparecem para Observador, nem em mensagens ("Tutor vinculado").
