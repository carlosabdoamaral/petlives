<template>
  <ModalDialogo titulo="Corrigir registro" :contexto="contexto" :permite-fechar="!salvando" @fechar="$emit('fechar')">
    <FaixaAviso v-if="erro && !limite" tom="critico">{{ erro }}</FaixaAviso>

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
        :erro="erroValorVisivel"
        id-campo="correcao-valor"
      />
      <FaixaAviso v-if="limite" tom="critico">
        <span class="limite">
          {{ limite.mensagem }}
          <BotaoPl v-if="limite.sugestao !== null" variante="tonal" :tamanho="40" @click="usarSugestao">{{ rotuloSugestao }}</BotaoPl>
        </span>
      </FaixaAviso>
    </div>

    <CampoArea v-model="motivo" rotulo="Motivo da correção (obrigatório)" :obrigatorio="true" :linhas="3" :erro="erroMotivoVisivel" apoio="Mínimo de 10 caracteres. Fica registrado com o seu nome." />
    <p class="nota"><Icone nome="lock" :tamanho="16" /> A versão original é preservada e continua visível na linha do tempo.</p>

    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="$emit('fechar')">Cancelar</BotaoPl>
      <BotaoPl variante="escura" :tamanho="52" :desabilitado="!resultado.valido || salvando" :carregando="salvando" @click="confirmar">Salvar correção</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import type { TimelineMeasurement } from '@/types/clinico'
import { ROTULO_TIPO, formatarValorAfericao, nomeDoAutor, textoSugestao, unidadeExibicao, type LimiteRigido } from '@/utils/afericao'
import { validarCorrecao, type ResultadoCorrecao } from '@/utils/correcao'
import { formatarDataHoraCurta, formatarNumero } from '@/utils/formatacao'

export interface PedidoCorrecao {
  valor: number
  motivo: string
}

/**
 * Modal "Corrigir registro" (telas.md §3.10, contratos §7.2 R1): valor atual somente leitura, valor novo e motivo
 * obrigatório (mín. 10 caracteres). O botão só habilita com valor diferente + motivo. Emite `confirmar` e quem chama
 * faz o POST; o limite rígido (422) volta em `limite` e mostra a sugestão "Você quis dizer…". A versão original
 * não é alterada: a correção cria nova versão. Fora da faixa de referência nunca bloqueia (o servidor decide).
 */
@Component({ components: { ModalDialogo, BotaoPl, CampoTexto, CampoArea, FaixaAviso, Icone }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirRegistro extends Vue {
  @Prop({ required: true }) readonly medicao!: TimelineMeasurement
  @Prop({ default: '' }) readonly nomeAnimal!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: null }) readonly limite!: LimiteRigido | null

  textoValor = ''
  motivo = ''
  tentou = false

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
  get resultado(): ResultadoCorrecao {
    return validarCorrecao(this.textoValor, this.medicao.numericValue, this.motivo)
  }
  get erroValorVisivel(): string {
    return this.resultado.erroValor
  }
  get erroMotivoVisivel(): string {
    if (this.resultado.erroMotivo) return this.resultado.erroMotivo
    return this.tentou && this.motivo.trim() === '' ? 'O motivo é obrigatório para corrigir um registro.' : ''
  }
  get rotuloSugestao(): string {
    return this.limite && this.limite.sugestao !== null ? textoSugestao(this.limite.sugestao, this.medicao.unit) : ''
  }

  usarSugestao(): void {
    if (this.limite && this.limite.sugestao !== null) this.textoValor = formatarNumero(this.limite.sugestao)
  }

  confirmar(): void {
    this.tentou = true
    const r = this.resultado
    if (!r.valido || r.valor === null) return
    this.$emit('confirmar', { valor: r.valor, motivo: this.motivo.trim() } satisfies PedidoCorrecao)
  }
}
</script>

<style scoped>
.atual { display: flex; flex-direction: column; gap: 4px; }
.rotulo { font-size: var(--fs-label); color: var(--color-ink-3); }
.atual-valor { font-size: var(--fs-value-md); line-height: 1.1; }
.novo { display: flex; flex-direction: column; gap: 12px; }
.limite { display: flex; flex-direction: column; gap: 8px; align-items: flex-start; }
.nota { display: flex; align-items: center; gap: 8px; font-size: var(--fs-small); color: var(--color-ink-2); margin: 0; }
</style>
