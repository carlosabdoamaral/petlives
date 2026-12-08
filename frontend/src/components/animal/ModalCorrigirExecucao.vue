<template>
  <ModalCorrigirRegistro titulo="Corrigir marcação" :contexto="contexto" :campos-validos="valido" :salvando="salvando" :erro="erro" @fechar="$emit('fechar')" @confirmar="confirmar">
    <ControleSegmentado rotulo="Como foi a refeição" :opcoes="opcoesStatus" :model-value="form.status || null" @update:model-value="(v: string | null) => (form.status = (v ?? '') as FormExecucao['status'])" />
    <CampoTexto v-if="form.status === 'PARTIAL'" id-campo="exec-qtd" :rotulo="`Quanto comeu (${ocorrencia.unit})`" obrigatorio inputmode="decimal" :erro="erros.quantidade ?? ''" v-model="form.quantidade" />
    <CampoArea v-if="form.status === 'NOT_DONE'" id-campo="exec-motivo" rotulo="Por que não foi feita" obrigatorio :linhas="2" :maxlength="300" :erro="erros.motivoNaoFeito ?? ''" v-model="form.motivoNaoFeito" />
  </ModalCorrigirRegistro>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirRegistro from '@/components/animal/ModalCorrigirRegistro.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import type { FeedingExecutionCorrectionRequest, FeedingOccurrence } from '@/types/planoAlimentar'
import type { OpcaoUi } from '@/types/ui'
import { formatarHora, lerDecimal } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'
import { ROTULO_STATUS_EXECUCAO, formExecucaoVazio, montarCorrecao, validarExecucao, type ErrosExecucao, type FormExecucao } from '@/utils/tutorArea'

/**
 * Correção de execução do plano alimentar (R5), usada pelo Veterinário/Admin na ficha e pelo Tutor nas próprias
 * marcações, dentro da casca `ModalCorrigirRegistro`. Campos: como foi a refeição, quantidade (parcial) e motivo de
 * não ter sido feita. Emite `confirmar(corpo)` com `correctionReason`; quem chama faz o POST.
 */
@Component({ components: { ModalCorrigirRegistro, CampoArea, CampoTexto, ControleSegmentado }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirExecucao extends Vue {
  /** Ocorrência com `execution` preenchida. */
  @Prop({ required: true }) readonly ocorrencia!: FeedingOccurrence
  @Prop({ default: '' }) readonly nomeAnimal!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  form: FormExecucao = formExecucaoVazio()
  private readonly idCorrecao = uuidV7()
  readonly opcoesStatus: OpcaoUi[] = (Object.keys(ROTULO_STATUS_EXECUCAO) as (keyof typeof ROTULO_STATUS_EXECUCAO)[]).map((k) => ({ valor: k, rotulo: ROTULO_STATUS_EXECUCAO[k] }))

  created(): void {
    const e = this.ocorrencia.execution
    this.form = {
      ...formExecucaoVazio(e?.status ?? ''),
      quantidade: e?.actualQuantity != null ? String(e.actualQuantity).replace('.', ',') : '',
      motivoNaoFeito: e?.notDoneReason ?? '',
    }
  }

  get contexto(): string {
    return [this.nomeAnimal, this.ocorrencia.food.name, formatarHora(this.ocorrencia.scheduledAt)].filter(Boolean).join(' · ')
  }
  /** Erros dos campos da marcação (o motivo da correção é validado pela casca). */
  get erros(): ErrosExecucao {
    return validarExecucao(this.form, false, lerDecimal)
  }
  get valido(): boolean {
    return Object.keys(this.erros).length === 0
  }

  confirmar(p: { motivo: string }): void {
    if (!this.valido) return
    const corpo: FeedingExecutionCorrectionRequest = montarCorrecao(this.ocorrencia, { ...this.form, motivoCorrecao: p.motivo }, this.idCorrecao, new Date(), lerDecimal)
    this.$emit('confirmar', corpo)
  }
}
</script>
