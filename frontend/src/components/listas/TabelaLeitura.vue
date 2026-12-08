<template>
  <div class="leitura">
    <EstadoErro v-if="erro" :mensagem="erro" :correlation-id="correlationId" @repetir="$emit('repetir')" />
    <Carregando v-else-if="carregando && linhas.length === 0" />
    <EstadoVazio v-else-if="linhas.length === 0" :titulo="textoVazio" :apoio="apoioVazio" :icone="iconeVazio">
      <template v-if="$slots['vazio-acao']" #acao><slot name="vazio-acao" /></template>
    </EstadoVazio>

    <template v-else>
      <div class="rolagem so-largo" role="region" tabindex="0" :aria-label="`Tabela ${rotuloTabela}`">
      <table class="tabela" :aria-label="rotuloTabela" :aria-busy="carregando ? 'true' : undefined">
        <thead>
          <tr>
            <th v-for="c in colunas" :key="c.chave" scope="col" :style="c.largura ? { width: c.largura } : undefined">{{ c.rotulo }}</th>
            <th v-if="$slots['acoes-linha']" scope="col" class="col-acoes"><span class="sr-only">Ações</span></th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="linha in linhas" :key="String(linha[chaveLinha])">
            <td v-for="c in colunas" :key="c.chave">
              <slot :name="`celula-${c.chave}`" :linha="linha" :valor="valorDe(linha, c.chave)">{{ texto(linha, c) }}</slot>
            </td>
            <td v-if="$slots['acoes-linha']" class="col-acoes"><slot name="acoes-linha" :linha="linha" /></td>
          </tr>
        </tbody>
      </table>
      </div>

      <ul class="cartoes so-estreito" :aria-label="rotuloTabela">
        <li v-for="linha in linhas" :key="String(linha[chaveLinha])" class="cartao-linha">
          <p class="titulo-cartao">
            <slot :name="`celula-${colunaTitulo.chave}`" :linha="linha" :valor="valorDe(linha, colunaTitulo.chave)">{{ texto(linha, colunaTitulo) }}</slot>
          </p>
          <dl>
            <div v-for="c in colunasCartao" :key="c.chave">
              <dt>{{ c.rotuloCartao || c.rotulo }}</dt>
              <dd><slot :name="`celula-${c.chave}`" :linha="linha" :valor="valorDe(linha, c.chave)">{{ texto(linha, c) }}</slot></dd>
            </div>
          </dl>
          <div v-if="$slots['acoes-linha']" class="acoes-cartao"><slot name="acoes-linha" :linha="linha" /></div>
        </li>
      </ul>
    </template>

    <ListaCarregarMais :tem-mais="temMais" :restantes="restantes" :carregando="carregandoMais" :erro="erroMais" @carregar="$emit('carregar-mais')" />
    <p v-if="totalTexto" class="total apoio" aria-live="polite">{{ totalTexto }}</p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import type { NomeIcone } from '@/data/icones'
import type { ColunaCrud } from '@/types/ui'

type Linha = Record<string, unknown>

/**
 * Tabela somente leitura com estados de carregando, erro e vazio, "Carregar mais" por cursor (ADR-008) e layout
 * de cartões abaixo de 900 px. Sem busca nem edição (para isso use `TabelaCrud`). Usa `ColunaCrud`:
 * `titulo` marca a coluna que vira título do cartão; `formatar` formata o texto da célula.
 * Slots: `celula-<chave>` ({linha, valor}), `acoes-linha` ({linha}), `vazio-acao`. Eventos: `repetir`, `carregar-mais`.
 */
@Component({ components: { Carregando, EstadoErro, EstadoVazio, ListaCarregarMais }, emits: ['repetir', 'carregar-mais'] })
export default class TabelaLeitura extends Vue {
  @Prop({ required: true }) readonly colunas!: ColunaCrud[]
  @Prop({ default: () => [] }) readonly linhas!: Linha[]
  @Prop({ default: 'id' }) readonly chaveLinha!: string
  /** Nome acessível da tabela. */
  @Prop({ required: true }) readonly rotuloTabela!: string
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: null }) readonly correlationId!: string | null
  @Prop({ default: 'Nenhum registro encontrado com esses filtros.' }) readonly textoVazio!: string
  @Prop({ default: '' }) readonly apoioVazio!: string
  @Prop({ default: 'search' }) readonly iconeVazio!: NomeIcone
  @Prop({ type: Boolean, default: false }) readonly temMais!: boolean
  @Prop({ default: 0 }) readonly restantes!: number
  @Prop({ type: Boolean, default: false }) readonly carregandoMais!: boolean
  @Prop({ default: '' }) readonly erroMais!: string
  /** `totalCount` do filtro; mostra "N registros" abaixo da lista. */
  @Prop({ default: null }) readonly total!: number | null

  get colunaTitulo(): ColunaCrud {
    return this.colunas.find((c) => c.titulo) ?? this.colunas[0]
  }
  get colunasCartao(): ColunaCrud[] {
    return this.colunas.filter((c) => c !== this.colunaTitulo)
  }
  get totalTexto(): string {
    if (this.total === null || this.carregando || this.linhas.length === 0) return ''
    return `${this.total} ${this.total === 1 ? 'registro' : 'registros'}`
  }

  valorDe(linha: Linha, caminho: string): unknown {
    return caminho.split('.').reduce<unknown>((acc, parte) => (acc !== null && typeof acc === 'object' ? (acc as Linha)[parte] : undefined), linha)
  }
  texto(linha: Linha, c: ColunaCrud): string {
    const v = this.valorDe(linha, c.chave)
    if (c.formatar) return c.formatar(v, linha)
    return v === null || v === undefined || v === '' ? '—' : String(v)
  }
}
</script>

<style scoped>
.leitura { display: flex; flex-direction: column; gap: 12px; min-width: 0; }
.rolagem { overflow-x: auto; padding: 6px; margin: -6px; }
.tabela { width: 100%; border-collapse: collapse; }
th { text-align: left; padding: 8px 12px; font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); border-bottom: 1px solid var(--color-line); white-space: nowrap; }
td { padding: 10px 12px; border-bottom: 1px solid var(--color-line); font-size: var(--fs-button); vertical-align: middle; }
tbody tr:last-child td { border-bottom: 0; }
.col-acoes { width: 1%; white-space: nowrap; text-align: right; }

.cartoes { list-style: none; margin: 0; padding: 0; flex-direction: column; gap: 12px; }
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
}
</style>
