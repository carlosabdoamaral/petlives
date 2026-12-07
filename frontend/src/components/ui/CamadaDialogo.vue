<template>
  <Teleport to="body">
    <div class="camada" :class="variante" @mousedown.self="aoScrim">
      <div
        ref="caixa"
        class="caixa"
        role="dialog"
        aria-modal="true"
        :aria-labelledby="rotuloId"
        :aria-describedby="descricaoId || undefined"
        tabindex="-1"
        @keydown="aoTecla"
      >
        <slot />
      </div>
    </div>
  </Teleport>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { elementosFocaveis, prenderFoco } from '@/utils/foco'

/**
 * Base de modal e painel lateral (uso interno de ModalDialogo e PainelLateral): scrim, `role="dialog"`,
 * foco preso, Esc fecha, rolagem da página travada e foco devolvido ao gatilho ao fechar.
 */
@Component({ emits: ['fechar'] })
export default class CamadaDialogo extends Vue {
  @Prop({ default: 'modal' }) readonly variante!: 'modal' | 'painel'
  /** Id do título (aria-labelledby). */
  @Prop({ required: true }) readonly rotuloId!: string
  @Prop({ default: '' }) readonly descricaoId!: string
  @Prop({ type: Boolean, default: true }) readonly fecharNoScrim!: boolean
  @Prop({ type: Boolean, default: true }) readonly permiteFechar!: boolean

  private gatilho: HTMLElement | null = null
  private overflowAnterior = ''

  mounted(): void {
    this.gatilho = document.activeElement instanceof HTMLElement ? document.activeElement : null
    this.overflowAnterior = document.body.style.overflow
    document.body.style.overflow = 'hidden'
    const caixa = this.$refs.caixa as HTMLElement
    const alvo = caixa.querySelector<HTMLElement>('[autofocus], input, select, textarea') ?? elementosFocaveis(caixa).find((e) => !e.classList.contains('fechar')) ?? caixa
    alvo.focus()
  }

  beforeUnmount(): void {
    document.body.style.overflow = this.overflowAnterior
    const g = this.gatilho
    if (g && document.contains(g)) g.focus()
  }

  aoScrim(): void {
    if (this.fecharNoScrim && this.permiteFechar) this.$emit('fechar')
  }

  aoTecla(e: KeyboardEvent): void {
    if (e.key === 'Escape') {
      e.stopPropagation()
      if (this.permiteFechar) this.$emit('fechar')
      return
    }
    prenderFoco(e, this.$refs.caixa as HTMLElement)
  }
}
</script>

<style scoped>
.camada { position: fixed; inset: 0; z-index: 60; background: var(--overlay-scrim); display: flex; }
.caixa { background: var(--color-surface); box-shadow: var(--shadow-modal); display: flex; flex-direction: column; outline: 0; }

.modal { align-items: center; justify-content: center; padding: 16px; }
.modal .caixa { width: 520px; max-width: 100%; max-height: calc(100dvh - 32px); border-radius: var(--radius-modal); padding: 24px; gap: 16px; overflow: auto; overscroll-behavior: contain; }

.painel { justify-content: flex-end; }
.painel .caixa { width: 520px; max-width: 100%; height: 100dvh; border-radius: var(--radius-modal) 0 0 var(--radius-modal); padding: 24px; gap: 16px; overflow: hidden; }

/* <900 px: modal vira sheet inferior (alça 40×5) e o painel vira página inteira. */
@media (max-width: 899px) {
  .modal { align-items: flex-end; padding: 0; }
  .modal .caixa { width: 100%; max-height: 92dvh; border-radius: var(--radius-modal) var(--radius-modal) 0 0; padding: 16px 24px 28px; }
  .modal .caixa::before { content: ''; align-self: center; flex: none; width: 40px; height: 5px; border-radius: 3px; background: var(--color-line-strong); margin-top: -4px; }
  .painel .caixa { width: 100%; border-radius: 0; padding: 16px; }
}
</style>
