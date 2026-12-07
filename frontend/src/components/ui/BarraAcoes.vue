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
  margin-top: auto; padding: 10px 0 max(12px, env(safe-area-inset-bottom));
}
.barra-acoes::before { content: ''; position: absolute; top: 0; bottom: 0; left: calc(var(--page-pad-x) * -1); right: calc(var(--page-pad-x) * -1); z-index: -1; background: var(--color-ground); box-shadow: 0 -1px 0 var(--color-line); }
.botoes { display: flex; gap: 8px; flex-wrap: wrap; justify-content: flex-end; }
.apoio { max-width: 100%; }
@media (max-width: 899px) {
  .barra-acoes { align-items: stretch; }
  /* Botões em largura total: lado a lado (2) ou empilhados quando são 3 ou mais. */
  .botoes { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(140px, 100%), 1fr)); width: 100%; }
  .botoes > :deep(.botao-pl) { width: 100%; min-width: 0; white-space: normal; text-align: center; }
}
</style>
