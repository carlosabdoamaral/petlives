<template>
  <section class="crud" @keydown.esc="fecharMenuComFoco">
    <div class="toolbar">
      <div class="busca">
        <label :for="idBusca" class="sr-only">Buscar</label>
        <Icone nome="search" :tamanho="18" class="lupa" />
        <input :id="idBusca" type="search" class="campo-busca" :value="textoBusca" :placeholder="placeholderBusca" autocomplete="off" @input="aoDigitar" />
      </div>
      <label v-if="permiteInativos" class="inativos">
        <input type="checkbox" :checked="mostrarInativos" @change="aoAlternarInativos" />
        <span>Mostrar inativos</span>
      </label>
      <GrupoFiltros v-if="$slots.filtros" class="filtros"><slot name="filtros" /></GrupoFiltros>
    </div>

    <EstadoErro v-if="erro" :mensagem="erro" :correlation-id="correlationId" @repetir="$emit('repetir')" />
    <Carregando v-else-if="carregando && linhas.length === 0" />
    <EstadoVazio v-else-if="linhas.length === 0" :titulo="textoVazio" :apoio="apoioVazio" icone="search">
      <template v-if="$slots['vazio-acao']" #acao><slot name="vazio-acao" /></template>
    </EstadoVazio>

    <template v-else>
      <div class="rolagem so-largo" role="region" tabindex="0" :aria-label="`Tabela ${rotuloTabela}`">
      <table class="tabela" :aria-label="rotuloTabela" :aria-busy="carregando ? 'true' : undefined">
        <thead>
          <tr>
            <th v-for="c in colunas" :key="c.chave" scope="col" :style="c.largura ? { width: c.largura } : undefined">{{ c.rotulo }}</th>
            <th v-if="temAcoes" scope="col" class="col-acoes"><span class="sr-only">Ações</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="linha in linhas" :key="String(linha[chaveLinha])" :class="{ inativa: estaInativa(linha) }">
            <td v-for="c in colunas" :key="c.chave">
              <slot :name="`celula-${c.chave}`" :linha="linha" :valor="valorDe(linha, c.chave)">{{ texto(linha, c) }}</slot>
            </td>
            <td v-if="temAcoes" class="col-acoes">
              <div class="acoes">
                <BotaoPl v-if="!somenteLeitura" variante="texto" :tamanho="40" @click="$emit('editar', linha)">Editar</BotaoPl>
                <slot name="acoes-linha" :linha="linha" />
                <div v-if="itensMenu(linha).length" class="menu-wrap">
                  <button
                    type="button"
                    class="mais"
                    :aria-label="`Mais ações para ${rotuloLinha(linha)}`"
                    aria-haspopup="true"
                    :aria-expanded="menuAberto === chaveDe(linha)"
                    @click.stop="alternarMenu(linha, $event)"
                    @keydown.down.prevent="abrirMenuComFoco(linha, $event)"
                  >
                    <Icone nome="more" :tamanho="20" />
                  </button>
                  <ul v-if="menuAberto === chaveDe(linha)" ref="menu" class="menu" role="menu" :style="estiloMenu" @keydown="aoTeclaMenu">
                    <li v-for="i in itensMenu(linha)" :key="i.chave" role="none"><button type="button" role="menuitem" tabindex="-1" @click="acionar(i.chave, linha)">{{ i.rotulo }}</button></li>
                  </ul>
                </div>
              </div>
            </td>
          </tr>
        </tbody>
      </table>
      </div>

      <ul class="cartoes so-estreito" :aria-label="rotuloTabela">
        <li v-for="linha in linhas" :key="String(linha[chaveLinha])" class="cartao-linha" :class="{ inativa: estaInativa(linha) }">
          <p class="titulo-cartao">
            <slot :name="`celula-${colunaTitulo.chave}`" :linha="linha" :valor="valorDe(linha, colunaTitulo.chave)">{{ texto(linha, colunaTitulo) }}</slot>
          </p>
          <dl>
            <div v-for="c in colunasCartao" :key="c.chave">
              <dt>{{ c.rotuloCartao || c.rotulo }}</dt>
              <dd><slot :name="`celula-${c.chave}`" :linha="linha" :valor="valorDe(linha, c.chave)">{{ texto(linha, c) }}</slot></dd>
            </div>
          </dl>
          <div v-if="temAcoes" class="acoes-cartao">
            <BotaoPl v-if="!somenteLeitura" variante="tonal" :tamanho="44" @click="$emit('editar', linha)">Editar</BotaoPl>
            <slot name="acoes-linha" :linha="linha" />
            <BotaoPl v-for="i in itensMenu(linha)" :key="i.chave" variante="texto" :tamanho="44" @click="acionar(i.chave, linha)">{{ i.rotulo }}</BotaoPl>
          </div>
        </li>
      </ul>
    </template>

    <ListaCarregarMais :tem-mais="temMais" :restantes="restantes" :carregando="carregandoMais" :erro="erroMais" @carregar="$emit('carregar-mais')" />
    <p v-if="totalTexto" class="total apoio" aria-live="polite">{{ totalTexto }}</p>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import BotaoPl from './BotaoPl.vue'
import Carregando from './Carregando.vue'
import EstadoErro from './EstadoErro.vue'
import EstadoVazio from './EstadoVazio.vue'
import Icone from './Icone.vue'
import ListaCarregarMais from './ListaCarregarMais.vue'
import type { ColunaCrud } from '@/types/ui'
import { novoId } from '@/utils/ids'

export interface AcaoMenuCrud {
  chave: string
  rotulo: string
}
type Linha = Record<string, unknown>

/**
 * Lista do padrão CRUD de Cadastros (telas.md §3.14): busca com debounce de 300 ms, "Mostrar inativos", filtros
 * por slot, tabela em região rolável (cartões abaixo de 900 px), ações "Editar" + menu "…" (teclado: setas, Esc devolve o foco) e
 * "Carregar mais" por cursor (ADR-008). É controlada: o pai carrega os dados (ex.: com `PaginadorCursor`).
 *
 * Props principais: `colunas` (ColunaCrud[]), `linhas`, `carregando`, `erro`, `temMais/restantes/carregandoMais`.
 * Eventos: `buscar(texto)` (debounce), `update:mostrarInativos`, `editar(linha)`, `acao({chave, linha})`
 * (chaves "historico", "inativar", "reativar" e as de `acoesExtras`), `carregar-mais`, `repetir`.
 * Slots: `filtros`, `celula-<chave>` ({linha, valor}), `acoes-linha`, `vazio-acao`.
 */
@Component({ components: { BotaoPl, GrupoFiltros, Carregando, EstadoErro, EstadoVazio, Icone, ListaCarregarMais }, emits: ['buscar', 'update:mostrarInativos', 'editar', 'acao', 'carregar-mais', 'repetir'] })
export default class TabelaCrud extends Vue {
  @Prop({ required: true }) readonly colunas!: ColunaCrud[]
  @Prop({ default: () => [] }) readonly linhas!: Linha[]
  @Prop({ default: 'id' }) readonly chaveLinha!: string
  /** Nome acessível da tabela (ex.: "Raças"). */
  @Prop({ required: true }) readonly rotuloTabela!: string
  /** Campo usado no `aria-label` do menu "…" (padrão: `name`, depois `id`). */
  @Prop({ default: 'name' }) readonly campoRotuloLinha!: string
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: null }) readonly correlationId!: string | null
  @Prop({ default: 'Buscar' }) readonly placeholderBusca!: string
  @Prop({ default: '' }) readonly busca!: string
  @Prop({ type: Boolean, default: true }) readonly permiteInativos!: boolean
  @Prop({ type: Boolean, default: false }) readonly mostrarInativos!: boolean
  @Prop({ default: 'Nenhum registro encontrado com esses filtros.' }) readonly textoVazio!: string
  @Prop({ default: '' }) readonly apoioVazio!: string
  @Prop({ type: Boolean, default: false }) readonly temMais!: boolean
  @Prop({ default: 0 }) readonly restantes!: number
  @Prop({ type: Boolean, default: false }) readonly carregandoMais!: boolean
  @Prop({ default: '' }) readonly erroMais!: string
  /** `totalCount` do filtro; mostra "N registros" abaixo da lista. */
  @Prop({ default: null }) readonly total!: number | null
  /** Sem "Editar" nem Inativar/Reativar (Veterinário e Observador em leitura). */
  @Prop({ type: Boolean, default: false }) readonly somenteLeitura!: boolean
  /** Itens extras do menu "…" além de Histórico e Inativar/Reativar. */
  @Prop({ default: () => [] }) readonly acoesExtras!: AcaoMenuCrud[]
  /** Mostra o item "Histórico" no menu. */
  @Prop({ type: Boolean, default: true }) readonly comHistorico!: boolean
  /** Define se a linha está inativa (padrão: `active === false` ou `status === 'INACTIVE'`). */
  @Prop({ default: () => (l: Linha): boolean => l.active === false || l.status === 'INACTIVE' }) readonly estaInativa!: (linha: Linha) => boolean

  readonly idBusca = novoId('busca')
  textoBusca = ''
  menuAberto: string | null = null
  /** Posição (fixa, em px) do menu aberto: calculada a partir do botão para não ser cortada pela rolagem da tabela. */
  estiloMenu: Record<string, string> = {}
  private botaoMenu: HTMLElement | null = null
  private temporizador: ReturnType<typeof setTimeout> | null = null

  created(): void {
    this.textoBusca = this.busca
  }
  mounted(): void {
    document.addEventListener('click', this.fecharMenu)
    window.addEventListener('resize', this.fecharMenu)
    window.addEventListener('scroll', this.fecharMenu, true)
  }
  beforeUnmount(): void {
    document.removeEventListener('click', this.fecharMenu)
    window.removeEventListener('resize', this.fecharMenu)
    window.removeEventListener('scroll', this.fecharMenu, true)
    if (this.temporizador) clearTimeout(this.temporizador)
  }

  fecharMenu = (): void => {
    this.menuAberto = null
  }

  get temAcoes(): boolean {
    return !this.somenteLeitura || this.$slots['acoes-linha'] !== undefined || this.acoesExtras.length > 0 || this.comHistorico
  }
  get colunaTitulo(): ColunaCrud {
    return this.colunas.find((c) => c.titulo) ?? this.colunas[0]
  }
  get colunasCartao(): ColunaCrud[] {
    return this.colunas.filter((c) => c !== this.colunaTitulo)
  }
  get totalTexto(): string {
    if (this.total === null || this.carregando) return ''
    return `${this.total} ${this.total === 1 ? 'registro' : 'registros'}`
  }

  chaveDe(linha: Linha): string {
    return String(linha[this.chaveLinha])
  }
  rotuloLinha(linha: Linha): string {
    return String(linha[this.campoRotuloLinha] ?? linha[this.chaveLinha])
  }
  valorDe(linha: Linha, caminho: string): unknown {
    return caminho.split('.').reduce<unknown>((acc, parte) => (acc !== null && typeof acc === 'object' ? (acc as Linha)[parte] : undefined), linha)
  }
  texto(linha: Linha, c: ColunaCrud): string {
    const v = this.valorDe(linha, c.chave)
    if (c.formatar) return c.formatar(v, linha)
    return v === null || v === undefined || v === '' ? '—' : String(v)
  }
  itensMenu(linha: Linha): AcaoMenuCrud[] {
    const itens: AcaoMenuCrud[] = []
    if (this.comHistorico) itens.push({ chave: 'historico', rotulo: 'Histórico' })
    itens.push(...this.acoesExtras)
    if (!this.somenteLeitura) itens.push(this.estaInativa(linha) ? { chave: 'reativar', rotulo: 'Reativar' } : { chave: 'inativar', rotulo: 'Inativar' })
    return itens
  }

  alternarMenu(linha: Linha, e?: Event): void {
    const k = this.chaveDe(linha)
    if (this.menuAberto === k) {
      this.menuAberto = null
      return
    }
    this.botaoMenu = (e?.currentTarget as HTMLElement | null) ?? null
    this.posicionarMenu(linha)
    this.menuAberto = k
    this.focarItem(0)
  }
  /** Seta para baixo no botão "…": abre o menu (se fechado) e leva o foco ao primeiro item. */
  abrirMenuComFoco(linha: Linha, e: Event): void {
    if (this.menuAberto !== this.chaveDe(linha)) this.alternarMenu(linha, e)
    else this.focarItem(0)
  }
  /** `position: fixed` ancorado no botão "…" (abre para cima se faltar espaço embaixo). */
  private posicionarMenu(linha: Linha): void {
    const r = this.botaoMenu?.getBoundingClientRect()
    if (!r) {
      this.estiloMenu = {}
      return
    }
    const altura = this.itensMenu(linha).length * 44 + 12
    const abreAcima = r.bottom + 4 + altura > window.innerHeight && r.top - 4 - altura > 0
    this.estiloMenu = { position: 'fixed', right: `${Math.max(window.innerWidth - r.right, 8)}px`, top: `${abreAcima ? r.top - 4 - altura : r.bottom + 4}px` }
  }
  private focarItem(indice: number): void {
    void this.$nextTick(() => {
      const itens = (this.$refs.menu as HTMLElement | HTMLElement[] | undefined)
      const menu = Array.isArray(itens) ? itens[0] : itens
      const botoes = menu ? Array.from(menu.querySelectorAll<HTMLElement>('[role="menuitem"]')) : []
      if (botoes.length === 0) return
      botoes[(indice + botoes.length) % botoes.length]?.focus({ preventScroll: true })
    })
  }
  aoTeclaMenu(e: KeyboardEvent): void {
    const itens = Array.from((e.currentTarget as HTMLElement).querySelectorAll<HTMLElement>('[role="menuitem"]'))
    const atual = itens.indexOf(document.activeElement as HTMLElement)
    if (e.key === 'ArrowDown') {
      e.preventDefault()
      itens[(atual + 1) % itens.length]?.focus({ preventScroll: true })
    } else if (e.key === 'ArrowUp') {
      e.preventDefault()
      itens[(atual - 1 + itens.length) % itens.length]?.focus({ preventScroll: true })
    } else if (e.key === 'Home') {
      e.preventDefault()
      itens[0]?.focus({ preventScroll: true })
    } else if (e.key === 'End') {
      e.preventDefault()
      itens[itens.length - 1]?.focus({ preventScroll: true })
    } else if (e.key === 'Tab') {
      this.menuAberto = null
    }
  }
  /** Esc fecha o menu e devolve o foco ao botão "…". */
  fecharMenuComFoco(): void {
    if (this.menuAberto === null) return
    this.menuAberto = null
    this.botaoMenu?.focus({ preventScroll: true })
  }
  acionar(chave: string, linha: Linha): void {
    this.menuAberto = null
    this.botaoMenu?.focus({ preventScroll: true })
    this.$emit('acao', { chave, linha })
  }
  aoDigitar(e: Event): void {
    this.textoBusca = (e.target as HTMLInputElement).value
    if (this.temporizador) clearTimeout(this.temporizador)
    this.temporizador = setTimeout(() => this.$emit('buscar', this.textoBusca.trim()), 300)
  }
  aoAlternarInativos(e: Event): void {
    this.$emit('update:mostrarInativos', (e.target as HTMLInputElement).checked)
  }
}
</script>

<style scoped>
.crud { display: flex; flex-direction: column; gap: 16px; background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: 16px 24px; min-width: 0; }
.toolbar { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 16px; }
.busca { position: relative; flex: 1 1 280px; max-width: 420px; }
.lupa { position: absolute; left: 14px; top: 50%; transform: translateY(-50%); color: var(--color-ink-3); pointer-events: none; }
.campo-busca { width: 100%; height: var(--pill-h); padding: 0 16px 0 42px; border: 0; border-radius: calc(var(--pill-h) / 2); background: var(--color-sand); font-size: var(--fs-body); }
.inativos { display: inline-flex; align-items: center; gap: 8px; min-height: var(--touch-min); font-size: var(--fs-button); }
.inativos input { width: 22px; height: 22px; accent-color: var(--color-pine); }
.filtros { min-width: 0; }
@media (max-width: 899px) { .filtros { flex-basis: 100%; } }

.tabela { width: 100%; border-collapse: collapse; }
th { text-align: left; padding: 8px 12px; font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); border-bottom: 1px solid var(--color-line); white-space: nowrap; }
td { padding: 10px 12px; border-bottom: 1px solid var(--color-line); font-size: var(--fs-button); vertical-align: middle; }
tbody tr:last-child td { border-bottom: 0; }
tr.inativa td { color: var(--color-ink-3); }
.col-acoes { width: 1%; white-space: nowrap; text-align: right; }
.acoes { display: flex; align-items: center; justify-content: flex-end; gap: 4px; }
.menu-wrap { position: relative; }
.menu-wrap > .mais { width: var(--btn-h-md); height: var(--btn-h-md); border: 0; border-radius: 50%; background: transparent; color: var(--color-ink-2); display: inline-flex; align-items: center; justify-content: center; }
.menu-wrap > .mais:hover, .menu-wrap > .mais[aria-expanded='true'] { background: var(--color-sand); }
.rolagem { overflow-x: auto; padding: 6px; margin: -6px; }
.menu { position: fixed; z-index: 30; min-width: 180px; margin: 0; padding: 6px; list-style: none; background: var(--color-surface); border-radius: 14px; box-shadow: var(--shadow-card), var(--shadow-hairline); text-align: left; }
.menu button { width: 100%; min-height: var(--touch-min); padding: 0 14px; border: 0; border-radius: 12px; background: transparent; text-align: left; font-size: var(--fs-button); }
.menu button:hover { background: var(--color-sand); }

.cartoes { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 12px; }
.cartao-linha { padding: 14px; border-radius: 16px; background: var(--color-ground); display: flex; flex-direction: column; gap: 8px; min-width: 0; overflow-wrap: anywhere; }
.titulo-cartao { font-size: var(--fs-lead); font-weight: 700; }
dl { margin: 0; display: grid; gap: 4px; }
dl > div { display: flex; justify-content: space-between; gap: 12px; font-size: var(--fs-support); }
dt { color: var(--color-ink-3); flex: none; }
dd { margin: 0; text-align: right; min-width: 0; }
.acoes-cartao { display: flex; flex-wrap: wrap; gap: 8px; }
.total { text-align: right; }

.so-estreito { display: none; }
@media (max-width: 899px) {
  .so-largo { display: none; }
  .so-estreito { display: flex; }
  .crud { padding: 12px; gap: 12px; }
  .busca { max-width: none; flex-basis: 100%; }
  .acoes-cartao > :deep(.botao-pl) { flex: 1 1 auto; }
}
</style>
