<template>
  <header class="cabecalho">
    <nav v-if="migalhas.length" class="migalhas" aria-label="Você está em">
      <ol>
        <li v-for="(m, i) in migalhas" :key="i">
          <RouterLink v-if="m.para" :to="m.para">{{ m.rotulo }}</RouterLink>
          <span v-else aria-current="page">{{ m.rotulo }}</span>
          <span v-if="i < migalhas.length - 1" class="sep" aria-hidden="true"> › </span>
        </li>
      </ol>
    </nav>
    <div class="linha">
      <div class="titulos">
        <h1>{{ titulo }}</h1>
        <p v-if="subtitulo" class="subtitulo">{{ subtitulo }}</p>
      </div>
      <div v-if="$slots.acoes" class="acoes"><slot name="acoes" /></div>
    </div>
  </header>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import type { MigalhaUi } from '@/types/ui'

/**
 * Cabeçalho de página: H1 display 52 (40 no mobile) + subtítulo de 17 px; filtros e ação primária no slot `acoes`
 * (alinhados à direita e à base). `migalhas` mostra o caminho em páginas de detalhe ("Animais › Thor").
 */
@Component({ components: { RouterLink } })
export default class CabecalhoPagina extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  @Prop({ default: '' }) readonly subtitulo!: string
  @Prop({ default: () => [] }) readonly migalhas!: MigalhaUi[]
}
</script>

<style scoped>
.cabecalho { display: flex; flex-direction: column; gap: 10px; }
.migalhas ol { display: flex; flex-wrap: wrap; list-style: none; margin: 0; padding: 0; font-size: var(--fs-support); color: var(--color-ink-3); }
.migalhas a { color: var(--color-ink-3); }
.linha { display: flex; justify-content: space-between; align-items: flex-end; gap: 24px; flex-wrap: wrap; }
.titulos { min-width: 0; }
.subtitulo { margin-top: 6px; font-size: var(--fs-lead); color: var(--color-ink-2); }
.acoes { display: flex; gap: 12px; align-items: flex-end; flex-wrap: wrap; }
@media (max-width: 899px) { h1 { font-size: 40px; } .acoes { width: 100%; overflow-x: auto; } .linha { align-items: stretch; flex-direction: column; gap: 14px; } }
</style>
