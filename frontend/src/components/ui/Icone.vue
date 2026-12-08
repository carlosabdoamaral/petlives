<template>
  <svg
    class="icone"
    :width="tamanho"
    :height="tamanho"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    stroke-width="2"
    stroke-linecap="round"
    stroke-linejoin="round"
    aria-hidden="true"
    focusable="false"
    v-html="miolo"
  />
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { ICONES, type NomeIcone } from '@/data/icones'

/**
 * Ícone decorativo (aria-hidden): o significado sempre vem de um texto ao lado.
 * O miolo vem de constantes em `data/icones.ts`, nunca de entrada do usuário.
 */
@Component
export default class Icone extends Vue {
  /** Nome do ícone em `data/icones.ts`. */
  @Prop({ required: true }) readonly nome!: NomeIcone
  /** Lado em px (16 a 20 em selos e botões). */
  @Prop({ default: 20 }) readonly tamanho!: number

  get miolo(): string {
    return ICONES[this.nome] ?? ICONES.info
  }
}
</script>

<style scoped>
.icone { flex: none; }
</style>
