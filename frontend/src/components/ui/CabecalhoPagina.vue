<template>
  <header class="cabecalho">
    <Migalhas :migalhas="migalhas" />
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
import Migalhas from './Migalhas.vue'
import type { MigalhaUi } from '@/types/ui'

/**
 * Cabeçalho de página: H1 display 52 (40 no mobile) + subtítulo de 17 px; filtros e ação primária no slot `acoes`
 * (alinhados à direita e à base). `migalhas` mostra o caminho em páginas de detalhe ("Animais › Thor").
 */
@Component({ components: { Migalhas } })
export default class CabecalhoPagina extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  @Prop({ default: '' }) readonly subtitulo!: string
  @Prop({ default: () => [] }) readonly migalhas!: MigalhaUi[]
}
</script>

<style scoped>
.cabecalho { display: flex; flex-direction: column; gap: 8px; }
.linha { display: flex; justify-content: space-between; align-items: flex-end; gap: 16px; flex-wrap: wrap; }
.titulos { min-width: 0; }
.subtitulo { margin-top: 4px; font-size: var(--fs-lead); color: var(--color-ink-2); }
.acoes { display: flex; gap: 8px; align-items: flex-end; flex-wrap: wrap; }
/* Mobile: título menor vem do token --fs-h1; ações ocupam a linha toda e quebram em vez de rolar. */
@media (max-width: 899px) { .acoes { width: 100%; } .acoes > :deep(*) { flex: 1 1 auto; } .linha { align-items: stretch; flex-direction: column; gap: 12px; } }
</style>
