<template>
  <div class="grupo-filtros" :class="{ colapsavel: estreito }">
    <button
      v-if="estreito"
      type="button"
      class="alternar"
      :aria-expanded="aberto"
      :aria-controls="idConteudo"
      @click="aberto = !aberto"
    >
      <Icone nome="filter" :tamanho="18" />
      <span>{{ rotulo }}</span>
      <span v-if="ativos > 0" class="contagem">{{ ativos }}<span class="sr-only"> {{ ativos === 1 ? 'filtro ativo' : 'filtros ativos' }}</span></span>
      <Icone :nome="aberto ? 'chevron-up' : 'chevron-down'" :tamanho="18" class="seta" />
    </button>
    <div v-show="!estreito || aberto" :id="idConteudo" class="conteudo"><slot /></div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import { novoId } from '@/utils/ids'

const QUERY_ESTREITA = '(max-width: 899px)'

/**
 * Agrupa filtros. A partir de 900 px mostra o conteúdo sempre. Abaixo disso vira um disclosure "Filtros"
 * (botão de 44 px com `aria-expanded`), fechado por padrão, com contador opcional de filtros ativos (`ativos`).
 * O conteúdo continua no DOM (só fica oculto), então os campos mantêm o estado.
 * Sem `matchMedia` (testes, SSR) comporta-se como tela larga.
 */
@Component({ components: { Icone } })
export default class GrupoFiltros extends Vue {
  @Prop({ default: 'Filtros' }) readonly rotulo!: string
  /** Quantos filtros estão ativos (mostra a pílula numérica no botão). */
  @Prop({ default: 0 }) readonly ativos!: number
  /** Abre o disclosure já na montagem (ex.: há filtro vindo da URL). */
  @Prop({ type: Boolean, default: false }) readonly iniciarAberto!: boolean

  readonly idConteudo = novoId('filtros')
  estreito = false
  aberto = false
  private consulta: MediaQueryList | null = null

  created(): void {
    this.aberto = this.iniciarAberto
  }
  mounted(): void {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') return
    this.consulta = window.matchMedia(QUERY_ESTREITA)
    this.estreito = this.consulta.matches
    this.consulta.addEventListener?.('change', this.aoMudar)
  }
  beforeUnmount(): void {
    this.consulta?.removeEventListener?.('change', this.aoMudar)
  }
  aoMudar = (e: MediaQueryListEvent): void => {
    this.estreito = e.matches
  }
}
</script>

<style scoped>
.grupo-filtros { min-width: 0; }
.conteudo { display: flex; flex-wrap: wrap; gap: 8px 12px; align-items: flex-end; min-width: 0; }
.alternar {
  display: inline-flex; align-items: center; gap: 8px; width: 100%; height: var(--touch-min); padding: 0 16px; border: 0; border-radius: calc(var(--touch-min) / 2);
  background: var(--color-sand); color: var(--color-ink); font-size: var(--fs-button); font-weight: 700;
}
.alternar .seta { margin-left: auto; }
.contagem { min-width: 22px; height: 22px; padding: 0 6px; border-radius: 11px; background: var(--color-pine); color: var(--color-on-ink); font-size: var(--fs-small); display: inline-flex; align-items: center; justify-content: center; }
.colapsavel .conteudo { margin-top: 10px; display: grid; grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr)); }
</style>
