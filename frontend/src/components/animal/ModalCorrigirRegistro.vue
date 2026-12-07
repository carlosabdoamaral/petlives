<template>
  <ModalDialogo :titulo="titulo" :contexto="contexto" :permite-fechar="!salvando" @fechar="$emit('fechar')">
    <FaixaAviso v-if="erro" tom="critico">{{ erro }}</FaixaAviso>

    <slot />

    <CampoArea
      v-model="motivo"
      id-campo="correcao-motivo"
      rotulo="Motivo da correção"
      :obrigatorio="true"
      :linhas="3"
      :maxlength="maximo"
      :erro="erroMotivoVisivel"
      :apoio="`De ${minimo} a ${maximo} caracteres. Fica registrado com o seu nome.`"
      :desabilitado="salvando"
    />
    <p class="nota"><Icone nome="lock" :tamanho="16" /> A versão original é preservada e continua visível na linha do tempo.</p>

    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="$emit('fechar')">Cancelar</BotaoPl>
      <BotaoPl variante="escura" :tamanho="52" :desabilitado="!podeConfirmar" :carregando="salvando" @click="confirmar">Salvar correção</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import { MOTIVO_CORRECAO_MAX, MOTIVO_CORRECAO_MIN, erroMotivoCorrecao, motivoCorrecaoValido } from '@/utils/correcao'

/** Dados emitidos por `confirmar`: o motivo já sem espaços nas pontas. */
export interface PedidoMotivo {
  motivo: string
}

/**
 * Casca do modal "Corrigir registro" (telas.md §3.10, contratos §7.2 R1 a R6), igual para todo recurso corrigível.
 * O slot padrão recebe os campos que estão sendo corrigidos (o contêiner ou o modal específico guarda o estado deles);
 * a casca acrescenta o motivo obrigatório (5 a 500 caracteres), o aviso de que a original é preservada e os botões.
 *
 * Props: `titulo`, `contexto` (linha sob o título), `camposValidos` (liga o botão quando os campos do slot estão
 * válidos), `salvando` (trava tudo) e `erro` (mensagem do servidor). Eventos: `confirmar({ motivo })` e `fechar`.
 * Quem chama faz o POST em `/{recurso}/{id}/corrections` com o corpo da criação + `correctionReason`.
 * Modais específicos: `ModalCorrigirAfericao` (R1), `ModalCorrigirVacina` (R3), `ModalCorrigirEvento` (R4),
 * `ModalCorrigirExecucao` (R5); R6 usa a casca direto na tela de avaliação ambiental.
 */
@Component({ components: { ModalDialogo, BotaoPl, CampoArea, FaixaAviso, Icone }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirRegistro extends Vue {
  @Prop({ default: 'Corrigir registro' }) readonly titulo!: string
  @Prop({ default: '' }) readonly contexto!: string
  @Prop({ type: Boolean, default: true }) readonly camposValidos!: boolean
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  readonly minimo = MOTIVO_CORRECAO_MIN
  readonly maximo = MOTIVO_CORRECAO_MAX
  motivo = ''

  /** O erro só aparece depois que o usuário escreve algo (vazio só mantém o botão desabilitado). */
  get erroMotivoVisivel(): string {
    return this.motivo.trim().length > 0 ? erroMotivoCorrecao(this.motivo) : ''
  }
  get podeConfirmar(): boolean {
    return !this.salvando && this.camposValidos && motivoCorrecaoValido(this.motivo)
  }

  confirmar(): void {
    if (!this.podeConfirmar) return
    this.$emit('confirmar', { motivo: this.motivo.trim() } satisfies PedidoMotivo)
  }
}
</script>

<style scoped>
.nota { display: flex; align-items: center; gap: 8px; font-size: var(--fs-small); color: var(--color-ink-2); margin: 0; }
</style>
