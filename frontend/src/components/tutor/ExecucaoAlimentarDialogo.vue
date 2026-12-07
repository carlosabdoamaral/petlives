<template>
  <ModalDialogo :titulo="correcao ? 'Corrigir marcação' : 'Registrar refeição'" :contexto="contexto" :permite-fechar="!processando" @fechar="$emit('fechar')">
    <FaixaAviso v-if="correcao" tom="info"><span>A marcação anterior fica guardada no histórico. Conte o motivo da correção.</span></FaixaAviso>
    <ControleSegmentado rotulo="Como foi a refeição" :opcoes="opcoesStatus" :model-value="form.status || null" @update:model-value="(v: string | null) => alterar({ status: (v ?? '') as FormExecucao['status'] })" />
    <p v-if="erros.status" class="erro" role="alert"><Icone nome="alert-circle" :tamanho="16" /> {{ erros.status }}</p>

    <CampoTexto v-if="form.status === 'PARTIAL'" id-campo="exec-qtd" :rotulo="`Quanto comeu (${ocorrencia.unit})`" obrigatorio inputmode="decimal" :erro="erros.quantidade ?? ''" :model-value="form.quantidade" @update:model-value="(v: string | number | null) => alterar({ quantidade: String(v ?? '') })" />
    <CampoArea v-if="form.status === 'NOT_DONE'" id-campo="exec-motivo" rotulo="Por que não foi feita" obrigatorio :linhas="2" :maxlength="300" :erro="erros.motivoNaoFeito ?? ''" :model-value="form.motivoNaoFeito" @update:model-value="(v: string | null) => alterar({ motivoNaoFeito: v ?? '' })" />
    <CampoArea v-if="correcao" id-campo="exec-correcao" rotulo="Motivo da correção" obrigatorio :linhas="2" :maxlength="500" :erro="erros.motivoCorrecao ?? ''" :model-value="form.motivoCorrecao" @update:model-value="(v: string | null) => alterar({ motivoCorrecao: v ?? '' })" />
    <FaixaAviso v-if="erro" tom="critico"><span>{{ erro }}</span></FaixaAviso>

    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="$emit('fechar')">Cancelar</BotaoPl>
      <BotaoPl :tamanho="52" :carregando="processando" @click="$emit('confirmar')">{{ correcao ? 'Salvar correção' : 'Salvar' }}</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import type { OcorrenciaAlimentar } from '@/types/tutorArea'
import type { OpcaoUi } from '@/types/ui'
import { formatarHora } from '@/utils/formatacao'
import { ROTULO_STATUS_EXECUCAO, type ErrosExecucao, type FormExecucao } from '@/utils/tutorArea'

/**
 * Diálogo para registrar a refeição como parcial ou não feita, ou para corrigir a própria marcação (R5).
 * O estado do formulário vive no pai (`form`, `erros`): este componente emite `update:form`, `confirmar` e `fechar`.
 */
@Component({ components: { BotaoPl, CampoArea, CampoTexto, ControleSegmentado, FaixaAviso, Icone, ModalDialogo }, emits: ['update:form', 'confirmar', 'fechar'] })
export default class ExecucaoAlimentarDialogo extends Vue {
  @Prop({ required: true }) readonly ocorrencia!: OcorrenciaAlimentar
  @Prop({ required: true }) readonly form!: FormExecucao
  @Prop({ default: () => ({}) }) readonly erros!: ErrosExecucao
  @Prop({ type: Boolean, default: false }) readonly correcao!: boolean
  @Prop({ type: Boolean, default: false }) readonly processando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  readonly opcoesStatus: OpcaoUi[] = (Object.keys(ROTULO_STATUS_EXECUCAO) as (keyof typeof ROTULO_STATUS_EXECUCAO)[]).map((k) => ({ valor: k, rotulo: ROTULO_STATUS_EXECUCAO[k] }))

  get contexto(): string {
    return `${this.ocorrencia.food.name} · ${formatarHora(this.ocorrencia.scheduledAt)}`
  }
  alterar(parte: Partial<FormExecucao>): void {
    this.$emit('update:form', { ...this.form, ...parte })
  }
}
</script>

<style scoped>
.erro { display: flex; gap: 6px; margin: 8px 0 0; color: var(--color-critical); font-weight: 700; font-size: 15px; }
</style>
