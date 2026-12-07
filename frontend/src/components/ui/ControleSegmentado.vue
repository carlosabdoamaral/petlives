<template>
  <div class="trilho" :class="{ compacto }" :role="modo === 'abas' ? 'tablist' : 'radiogroup'" :aria-label="rotulo" @keydown="aoTecla">
    <button
      v-for="(o, i) in opcoes"
      :key="o.valor"
      ref="botoes"
      type="button"
      class="opcao"
      :class="{ ativa: o.valor === modelValue }"
      :role="modo === 'abas' ? 'tab' : 'radio'"
      :aria-checked="modo === 'abas' ? undefined : o.valor === modelValue"
      :aria-selected="modo === 'abas' ? o.valor === modelValue : undefined"
      :aria-controls="modo === 'abas' && controla ? controla : undefined"
      :aria-disabled="o.desabilitada ? true : undefined"
      :tabindex="indiceFoco === i ? 0 : -1"
      @click="escolher(o)"
    >
      {{ o.rotulo }}
    </button>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import type { OpcaoUi } from '@/types/ui'

/**
 * Controle segmentado (trilho areia, opção ativa branca). `modo="radio"` para escolher um valor
 * (ex.: hidratação), `modo="abas"` para filtrar listas (ex.: Em andamento | Descartados | Resolvidos).
 * Setas esquerda/direita, Home e End movem a seleção. v-model com o `valor` da opção.
 */
@Component({ emits: ['update:modelValue'] })
export default class ControleSegmentado extends Vue {
  @Prop({ required: true }) readonly opcoes!: OpcaoUi[]
  @Prop({ default: null }) readonly modelValue!: string | null
  /** Nome acessível do grupo. */
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ default: 'radio' }) readonly modo!: 'radio' | 'abas'
  /** Versão de 40 px para cabeçalhos de cartão (alvo de toque confortável). */
  @Prop({ type: Boolean, default: false }) readonly compacto!: boolean
  /** `modo="abas"`: id do painel que as abas controlam (o painel leva `role="tabpanel"` e `aria-label`). Sem painel, use `modo="radio"`. */
  @Prop({ default: '' }) readonly controla!: string

  get indiceFoco(): number {
    const i = this.opcoes.findIndex((o) => o.valor === this.modelValue)
    return i >= 0 ? i : this.opcoes.findIndex((o) => !o.desabilitada)
  }

  escolher(o: OpcaoUi): void {
    if (o.desabilitada || o.valor === this.modelValue) return
    this.$emit('update:modelValue', o.valor)
  }

  aoTecla(e: KeyboardEvent): void {
    const habilitadas = this.opcoes.map((o, i) => ({ o, i })).filter((x) => !x.o.desabilitada)
    if (habilitadas.length === 0) return
    const pos = habilitadas.findIndex((x) => x.i === this.indiceFoco)
    let alvo = -1
    if (e.key === 'ArrowRight' || e.key === 'ArrowDown') alvo = (pos + 1) % habilitadas.length
    else if (e.key === 'ArrowLeft' || e.key === 'ArrowUp') alvo = (pos - 1 + habilitadas.length) % habilitadas.length
    else if (e.key === 'Home') alvo = 0
    else if (e.key === 'End') alvo = habilitadas.length - 1
    if (alvo < 0) return
    e.preventDefault()
    const { o, i } = habilitadas[alvo]
    this.escolher(o)
    void this.$nextTick(() => (this.$refs.botoes as HTMLElement[] | undefined)?.[i]?.focus())
  }
}
</script>

<style scoped>
.trilho { display: flex; gap: 2px; padding: 4px; background: var(--color-sand); border-radius: calc(var(--pill-h) / 2 + 4px); }
.trilho.compacto { border-radius: calc(var(--pill-h) / 2 + 4px); width: fit-content; max-width: 100%; }
.opcao {
  flex: 1; min-width: 0; height: var(--pill-h); padding: 0 12px; border: 0; border-radius: calc(var(--pill-h) / 2); background: transparent;
  color: var(--color-ink-2); font-size: var(--fs-button); font-weight: 400; transition: background var(--duration-fast);
}
.compacto .opcao { font-size: 14px; flex: 1 1 auto; }
.opcao.ativa { background: var(--color-surface); color: var(--color-ink); font-weight: 700; box-shadow: var(--shadow-card); }
.opcao[aria-disabled='true'] { color: var(--color-ink-3); cursor: not-allowed; }
/* Mobile: as opções nunca encolhem nem quebram; se não couberem, o trilho rola na horizontal (a opção cortada na borda indica que há mais). */
@media (max-width: 899px) {
  .trilho { overflow-x: auto; scrollbar-width: none; }
  .trilho::-webkit-scrollbar { display: none; }
  .opcao { flex: 1 0 auto; min-width: var(--touch-min); white-space: nowrap; }
  .opcao:focus-visible { outline-offset: -3px; }
}
</style>
