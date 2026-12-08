<template>
  <section class="aviso" role="status" :aria-label="`Sinalização de apoio: ${rotulo}`">
    <p class="texto"><strong>Sinalização de apoio.</strong> A conduta é sua e o registro não é bloqueado.</p>
    <div v-if="!notaAberta" class="acoes">
      <BotaoPl variante="neutra" :tamanho="48" icone="sync" @click="$emit('reaferir')">Reaferir</BotaoPl>
      <BotaoPl variante="texto" :tamanho="48" @click="abrirNota">Manter e anotar</BotaoPl>
    </div>
    <form v-else class="nota" @submit.prevent="enviar">
      <CampoArea v-model="texto" rotulo="Anotação sobre esta aferição" :obrigatorio="true" :linhas="2" :erro="erroNota" :maxlength="1000" />
      <div class="acoes">
        <BotaoPl variante="escura" :tamanho="48" tipo="submit" :carregando="salvando">Salvar anotação</BotaoPl>
        <BotaoPl variante="texto" :tamanho="48" @click="notaAberta = false">Cancelar</BotaoPl>
      </div>
    </form>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'

/**
 * Cartão "Sinalização de apoio" (tela 1B) sob uma linha fora da faixa de referência. "Reaferir" pede nova
 * aferição (limpa e foca o campo; as duas ficam no histórico); "Manter e anotar" abre uma nota obrigatória e emite
 * `anotar` com o texto (o pai reenvia a mesma aferição com `note`, contratos §7.1). Nunca bloqueia o registro.
 */
@Component({ components: { BotaoPl, CampoArea }, emits: ['reaferir', 'anotar'] })
export default class AvisoForaDaFaixa extends Vue {
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  /** Erro devolvido ao salvar a anotação. */
  @Prop({ default: '' }) readonly erro!: string

  notaAberta = false
  texto = ''
  tentou = false

  get erroNota(): string {
    if (this.erro) return this.erro
    return this.tentou && this.texto.trim() === '' ? 'Escreva a anotação para manter o valor.' : ''
  }

  abrirNota(): void {
    this.notaAberta = true
    this.tentou = false
  }

  enviar(): void {
    this.tentou = true
    if (this.texto.trim() === '') return
    this.$emit('anotar', this.texto.trim())
  }

  /** O pai chama depois de gravar a anotação. */
  fechar(): void {
    this.notaAberta = false
    this.texto = ''
  }
}
</script>

<style scoped>
.aviso { display: flex; flex-direction: column; gap: 12px; padding: 16px 20px; border-radius: var(--radius-kpi); background: var(--color-warning-bg); color: var(--color-warning); }
.texto { font-size: var(--fs-body); line-height: 1.4; }
.acoes { display: flex; gap: 8px; flex-wrap: wrap; }
.nota { display: flex; flex-direction: column; gap: 12px; color: var(--color-ink); }
</style>
