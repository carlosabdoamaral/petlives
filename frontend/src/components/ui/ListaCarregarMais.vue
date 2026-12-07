<template>
  <div v-if="temMais || erro || carregando" class="mais">
    <p v-if="erro" class="erro" role="alert">{{ erro }}</p>
    <BotaoPl v-if="temMais || erro" variante="neutra" :tamanho="44" :carregando="carregando" @click="$emit('carregar')">{{ rotuloBotao }}</BotaoPl>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from './BotaoPl.vue'

/**
 * Rodapé de lista por cursor (ADR-008): botão "Carregar mais" ou "Carregar anteriores (N)".
 * Alimente com o `PaginadorCursor` de services/api (`temMais`, `restantes`, `carregando`, `erro`).
 * Some quando não há mais páginas. Emite `carregar`.
 */
@Component({ components: { BotaoPl }, emits: ['carregar'] })
export default class ListaCarregarMais extends Vue {
  @Prop({ type: Boolean, default: false }) readonly temMais!: boolean
  /** Itens ainda não carregados (`totalCount − carregados`). */
  @Prop({ default: 0 }) readonly restantes!: number
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  /** Mensagem de erro do último "carregar" (mostra o botão para tentar de novo). */
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: 'Carregar mais' }) readonly rotulo!: string
  /** Mostra "(N)" depois do rótulo quando `restantes > 0`. */
  @Prop({ type: Boolean, default: false }) readonly contagem!: boolean

  get rotuloBotao(): string {
    if (this.carregando) return 'Carregando…'
    if (this.erro) return 'Tentar de novo'
    return this.contagem && this.restantes > 0 ? `${this.rotulo} (${this.restantes})` : this.rotulo
  }
}
</script>

<style scoped>
.mais { display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 16px 0 8px; }
.erro { font-size: 14px; font-weight: 700; color: var(--color-warning); }
</style>
