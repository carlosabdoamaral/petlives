<template>
  <ModalCorrigirRegistro :contexto="contexto" :campos-validos="valorValido" :salvando="salvando" :erro="limite ? '' : erro" @fechar="$emit('fechar')" @confirmar="confirmar">
    <div class="atual">
      <span class="rotulo">Valor atual</span>
      <span class="atual-valor display tabular">{{ valorAtualTexto }}</span>
    </div>

    <div class="novo">
      <CampoTexto
        v-model="textoValor"
        :rotulo="`Valor novo (${unidade || 'sem unidade'})`"
        obrigatorio
        inputmode="decimal"
        autocomplete="off"
        :erro="resultado.erro"
        id-campo="correcao-valor"
      />
      <FaixaAviso v-if="limite" tom="critico">
        <span class="limite">
          {{ limite.mensagem }}
          <BotaoPl v-if="limite.sugestao !== null" variante="tonal" :tamanho="40" @click="usarSugestao">{{ rotuloSugestao }}</BotaoPl>
        </span>
      </FaixaAviso>
    </div>
  </ModalCorrigirRegistro>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirRegistro from '@/components/animal/ModalCorrigirRegistro.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import type { TimelineMeasurement } from '@/types/clinico'
import { ROTULO_TIPO, formatarValorAfericao, nomeDoAutor, textoSugestao, unidadeExibicao, type LimiteRigido } from '@/utils/afericao'
import { validarValorCorrecao } from '@/utils/correcao'
import { formatarDataHoraCurta, formatarNumero } from '@/utils/formatacao'

export interface PedidoCorrecao {
  valor: number
  motivo: string
}

/**
 * Correção de aferição (R1): valor atual somente leitura e valor novo, dentro da casca `ModalCorrigirRegistro`
 * (motivo de 5 a 500 caracteres). Emite `confirmar({ valor, motivo })` e quem chama faz o POST. O limite rígido (422)
 * volta em `limite` e mostra a sugestão "Você quis dizer…". Fora da faixa de referência nunca bloqueia (o servidor decide).
 */
@Component({ components: { ModalCorrigirRegistro, BotaoPl, CampoTexto, FaixaAviso }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirAfericao extends Vue {
  @Prop({ required: true }) readonly medicao!: TimelineMeasurement
  @Prop({ default: '' }) readonly nomeAnimal!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: null }) readonly limite!: LimiteRigido | null

  textoValor = ''

  get unidade(): string {
    return unidadeExibicao(this.medicao.unit)
  }
  get contexto(): string {
    const partes = [this.nomeAnimal, ROTULO_TIPO[this.medicao.type], formatarDataHoraCurta(this.medicao.authorship.eventAt)].filter(Boolean)
    return `${partes.join(' · ')} · registrado por ${nomeDoAutor(this.medicao.authorship.author)}`
  }
  get valorAtualTexto(): string {
    return formatarValorAfericao(this.medicao)
  }
  get resultado(): { valor: number | null; erro: string } {
    return validarValorCorrecao(this.textoValor, this.medicao.numericValue)
  }
  get valorValido(): boolean {
    return this.resultado.valor !== null && this.resultado.erro === ''
  }
  get rotuloSugestao(): string {
    return this.limite && this.limite.sugestao !== null ? textoSugestao(this.limite.sugestao, this.medicao.unit) : ''
  }

  usarSugestao(): void {
    if (this.limite && this.limite.sugestao !== null) this.textoValor = formatarNumero(this.limite.sugestao)
  }

  confirmar(p: { motivo: string }): void {
    const valor = this.resultado.valor
    if (valor === null || !this.valorValido) return
    this.$emit('confirmar', { valor, motivo: p.motivo } satisfies PedidoCorrecao)
  }
}
</script>

<style scoped>
.atual { display: flex; flex-direction: column; gap: 4px; }
.rotulo { font-size: var(--fs-label); color: var(--color-ink-3); }
.atual-valor { font-size: var(--fs-value-md); line-height: 1.1; }
.novo { display: flex; flex-direction: column; gap: 12px; }
.limite { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
</style>
