<template>
  <div class="vazio">
    <Icone :nome="icone" :tamanho="40" class="icone" />
    <p class="titulo">{{ titulo }}</p>
    <p v-if="apoio" class="apoio">{{ apoio }}</p>
    <div v-if="$slots.acao" class="acao"><slot name="acao" /></div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'

/**
 * Estado vazio padrão: ícone 40, título 17/700, apoio 14 e ação opcional (slot `acao`, botão tonal).
 * Ex.: "Nenhum animal encontrado com esses filtros." + "Limpar filtros".
 */
@Component({ components: { Icone } })
export default class EstadoVazio extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ default: 'search' }) readonly icone!: NomeIcone
}
</script>

<style scoped>
.vazio { display: flex; flex-direction: column; align-items: center; text-align: center; gap: 8px; padding: 28px 16px; }
.icone { color: var(--color-ink-3); }
.titulo { font-size: var(--fs-lead); font-weight: 700; }
.apoio { font-size: var(--fs-support); color: var(--color-ink-2); max-width: 46ch; }
.acao { margin-top: 8px; }
</style>
