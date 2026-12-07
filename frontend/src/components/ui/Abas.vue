<template>
  <div>
    <div class="lista" role="tablist" :aria-label="rotulo" @keydown="aoTecla">
      <button
        v-for="(a, i) in abas"
        :key="a.chave"
        :id="idAba(a.chave)"
        ref="botoes"
        type="button"
        role="tab"
        class="aba"
        :class="{ ativa: a.chave === modelValue }"
        :aria-selected="a.chave === modelValue"
        :aria-controls="idPainel(a.chave)"
        :tabindex="a.chave === modelValue || (indiceAtivo < 0 && i === 0) ? 0 : -1"
        @click="$emit('update:modelValue', a.chave)"
      >
        {{ a.rotulo }}
      </button>
    </div>
    <div v-if="!semPainel" :id="idPainel(modelValue)" role="tabpanel" :aria-labelledby="idAba(modelValue)" tabindex="0" class="painel"><slot /></div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import type { AbaUi } from '@/types/ui'
import { novoId } from '@/utils/ids'

/**
 * Abas da ficha (botões de 44 px, ativa escura). v-model com a `chave` da aba; o slot padrão é o conteúdo
 * da aba ativa (renderize com `v-if`/`v-else-if` por `modelValue`). Sincronize com a URL no pai (`?aba=`).
 * Setas, Home e End navegam. Com `semPainel`, só a faixa de abas é renderizada.
 */
@Component({ emits: ['update:modelValue'] })
export default class Abas extends Vue {
  @Prop({ required: true }) readonly abas!: AbaUi[]
  @Prop({ required: true }) readonly modelValue!: string
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ type: Boolean, default: false }) readonly semPainel!: boolean
  readonly uid = novoId('abas')

  get indiceAtivo(): number {
    return this.abas.findIndex((a) => a.chave === this.modelValue)
  }
  idAba(chave: string): string {
    return `${this.uid}-aba-${chave}`
  }
  idPainel(chave: string): string {
    return `${this.uid}-painel-${chave}`
  }

  aoTecla(e: KeyboardEvent): void {
    const n = this.abas.length
    let alvo = -1
    if (e.key === 'ArrowRight') alvo = (this.indiceAtivo + 1) % n
    else if (e.key === 'ArrowLeft') alvo = (this.indiceAtivo - 1 + n) % n
    else if (e.key === 'Home') alvo = 0
    else if (e.key === 'End') alvo = n - 1
    if (alvo < 0) return
    e.preventDefault()
    this.$emit('update:modelValue', this.abas[alvo].chave)
    void this.$nextTick(() => (this.$refs.botoes as HTMLElement[] | undefined)?.[alvo]?.focus())
  }
}
</script>

<style scoped>
/* Padding/margem de 6px: o anel de foco (3px + offset 2px) não é cortado pela rolagem horizontal. */
.lista { display: flex; gap: 6px; overflow-x: auto; padding: 6px; margin: -6px; scrollbar-width: thin; }
.aba { flex: none; height: var(--tab-height); padding: 0 16px; border: 0; border-radius: calc(var(--tab-height) / 2); background: transparent; color: var(--color-ink-2); font-size: var(--fs-button); font-weight: 400; white-space: nowrap; }
.aba:hover:not(.ativa) { background: var(--color-sand); }
.aba.ativa { background: var(--color-ink); color: var(--color-on-ink); font-weight: 700; }
.painel { margin-top: var(--space-6); outline-offset: 4px; }
/* Mobile: alvo de toque de 44 px e a faixa rola na horizontal; a máscara na borda direita indica que há mais abas. */
@media (max-width: 899px) {
  .aba { height: var(--touch-min); }
  .lista { scroll-snap-type: x proximity; -webkit-mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent); mask-image: linear-gradient(to right, #000 calc(100% - 28px), transparent); padding-right: 28px; }
  .aba { scroll-snap-align: start; }
}
</style>
