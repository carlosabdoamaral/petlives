<template>
  <div ref="barra" class="barra-acoes" role="group" :aria-label="rotulo">
    <div v-if="$slots.apoio" class="apoio"><slot name="apoio" /></div>
    <div class="botoes"><slot /></div>
  </div>
</template>

<script lang="ts">
import { markRaw } from 'vue'
import { Component, Prop, Vue } from 'vue-facing-decorator'

/**
 * Barra de ações colada na base da janela (sticky), compartilhada por formulários longos (Cadastros, Animal, Novo atendimento).
 * Fica no fluxo da página, então acompanha a largura do menu (completo, trilho ou gaveta) sem `left` fixo e não cobre o
 * conteúdo final. Slot padrão: botões (Cancelar + primária); slot `apoio`: texto de ajuda ou erro acima dos botões.
 * Enquanto montada, marca o `body` com `com-barra-acoes` e publica a altura real em `--action-bar-height`: o toast sobe acima dela.
 */
@Component
export default class BarraAcoes extends Vue {
  @Prop({ default: 'Ações do formulário' }) readonly rotulo!: string
  private observador: ResizeObserver | null = null

  mounted(): void {
    if (typeof document === 'undefined') return
    document.body.classList.add('com-barra-acoes')
    const el = this.$refs.barra as HTMLElement | undefined
    const medir = (): void => {
      if (el) document.body.style.setProperty('--action-bar-height', `${el.offsetHeight}px`)
    }
    medir()
    if (el && typeof ResizeObserver !== 'undefined') {
      this.observador = markRaw(new ResizeObserver(medir))
      this.observador.observe(el)
    }
  }
  beforeUnmount(): void {
    this.observador?.disconnect()
    this.observador = null
    if (typeof document === 'undefined') return
    document.body.classList.remove('com-barra-acoes')
    document.body.style.removeProperty('--action-bar-height')
  }
}
</script>

<style scoped>
.barra-acoes {
  position: sticky; bottom: 0; z-index: 5; display: flex; flex-direction: column; align-items: flex-end; gap: 8px;
  margin-top: auto; padding: 12px 0 16px;
}
.barra-acoes::before { content: ''; position: absolute; top: 0; bottom: 0; left: -48px; right: -48px; z-index: -1; background: var(--color-ground); box-shadow: 0 -1px 0 var(--color-line); }
.botoes { display: flex; gap: 10px; flex-wrap: wrap; justify-content: flex-end; }
.apoio { max-width: 100%; }
@media (max-width: 899px) {
  .barra-acoes { align-items: stretch; }
  .barra-acoes::before { left: -16px; right: -16px; }
  .botoes { display: grid; grid-template-columns: 1fr 1fr; width: 100%; }
  .botoes > :last-child { grid-column: auto; }
}
@media (min-width: 900px) and (max-width: 1199px) { .barra-acoes::before { left: -32px; right: -32px; } }
</style>
