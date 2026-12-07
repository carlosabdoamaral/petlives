<template>
  <component
    :is="elemento"
    v-bind="atributos"
    :class="['botao-pl', `v-${varianteEfetiva}`, `t-${tamanho}`, { cheio, carregando }]"
    @click="aoClicar"
  >
    <Icone v-if="carregando" nome="spinner" :tamanho="18" class="girando" />
    <Icone v-else-if="icone" :nome="icone" :tamanho="18" />
    <span v-if="$slots.default" class="rotulo"><slot /></span>
  </component>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { TamanhoBotao, VarianteBotao } from '@/types/ui'

/**
 * Botão em pílula do design system (telas.md §1.2).
 * - Variantes: primaria, tonal, neutra, texto, desabilitada, escura. Uma única primária por tela;
 *   ação destrutiva/irreversível usa `escura` com verbo explícito, nunca vermelho.
 * - Tamanhos (prop mantida, alturas por token): 40 → 36 px, 44 → 40 px, 48 e 52 → 44 px; no toque ou <900 px nunca abaixo de 44 px.
 * - `para`: renderiza como link (RouterLink) em vez de button.
 * - Desabilitado (`desabilitado` ou variante `desabilitada`): usa `aria-disabled`, continua focável e engole o clique.
 * - `carregando`: spinner (parado com prefers-reduced-motion) e clique ignorado.
 * Emite `click` (com o MouseEvent) só quando está ativo.
 */
@Component({ emits: ['click'], components: { Icone } })
export default class BotaoPl extends Vue {
  @Prop({ default: 'primaria' }) readonly variante!: VarianteBotao
  @Prop({ default: 48 }) readonly tamanho!: TamanhoBotao
  @Prop({ default: undefined }) readonly icone!: NomeIcone | undefined
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  /** Ocupa toda a largura do contêiner. */
  @Prop({ type: Boolean, default: false }) readonly cheio!: boolean
  /** Destino de rota: renderiza um link. */
  @Prop({ default: undefined }) readonly para!: string | Record<string, unknown> | undefined
  @Prop({ default: 'button' }) readonly tipo!: 'button' | 'submit' | 'reset'

  get inativo(): boolean {
    return this.desabilitado || this.variante === 'desabilitada' || this.carregando
  }
  get varianteEfetiva(): VarianteBotao {
    return this.desabilitado ? 'desabilitada' : this.variante
  }
  get elemento(): string | typeof RouterLink {
    return this.para !== undefined && !this.inativo ? RouterLink : 'button'
  }
  get atributos(): Record<string, unknown> {
    if (this.elemento === 'button') {
      return { type: this.tipo, 'aria-disabled': this.inativo ? 'true' : undefined, 'aria-busy': this.carregando ? 'true' : undefined }
    }
    return { to: this.para }
  }

  aoClicar(e: MouseEvent): void {
    if (this.inativo) {
      e.preventDefault()
      e.stopPropagation()
      return
    }
    this.$emit('click', e)
  }
}
</script>

<style scoped>
.botao-pl {
  display: inline-flex; align-items: center; justify-content: center; gap: var(--space-2);
  border: 0; border-radius: var(--radius-pill); font-weight: 700; line-height: 1.1;
  max-width: 100%; white-space: nowrap; text-decoration: none; cursor: pointer;
  transition: background var(--duration-fast), box-shadow var(--duration-fast);
}
.botao-pl.cheio { width: 100%; }
/* Alturas vêm dos tokens de densidade (--btn-h-*): em toque ou <900 px todas sobem para 44 px. */
.t-40 { height: var(--btn-h-sm); padding: 0 16px; font-size: 14px; }
.t-44 { height: var(--btn-h-md); padding: 0 18px; font-size: 14px; }
.t-48 { height: var(--btn-h-lg); padding: 0 20px; font-size: var(--fs-button); }
.t-52 { height: var(--btn-h-lg); padding: 0 22px; font-size: var(--fs-button); }

.v-primaria { background: var(--color-pine); color: var(--color-on-ink); }
.v-escura { background: var(--color-ink); color: var(--color-on-ink); }
.v-tonal { background: var(--color-pine-light); color: var(--color-pine-dark); }
.v-neutra { background: var(--color-sand); color: var(--color-ink); }
.v-texto { background: transparent; color: var(--color-pine-dark); }
.v-desabilitada { background: var(--color-sand); color: var(--color-ink-3); cursor: not-allowed; }
.v-primaria:hover { background: var(--color-pine-dark); }
.v-escura:hover { background: var(--color-ink-hover); }
.v-tonal:hover { box-shadow: inset 0 0 0 2px var(--color-pine-line); }
.v-neutra:hover { box-shadow: inset 0 0 0 2px var(--color-line); }
.v-texto:hover { background: var(--color-pine-light); }
.carregando { cursor: progress; }

.girando { animation: giro 1s linear infinite; }
@keyframes giro { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .girando { animation: none; } }
</style>
