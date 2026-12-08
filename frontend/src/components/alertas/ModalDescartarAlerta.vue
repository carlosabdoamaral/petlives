<template>
  <ModalDialogo titulo="Descartar alerta" :contexto="contexto" :permite-fechar="!salvando" @fechar="$emit('fechar')">
    <form class="form" novalidate @submit.prevent="confirmar">
      <CampoSelect v-model="motivo" rotulo="Motivo" :opcoes="opcoesMotivo" placeholder="Selecione um motivo" :obrigatorio="true" :desabilitado="salvando" />
      <CampoArea
        v-model="observacao"
        rotulo="Observação"
        :linhas="4"
        :obrigatorio="exigeObservacao"
        :maxlength="500"
        :desabilitado="salvando"
        :erro="exigeObservacao && tentou && !observacaoValida ? 'Escreva uma observação para este motivo.' : ''"
      />
      <p class="nota">O alerta não é apagado: o descarte fica na auditoria com seu nome, motivo e horário.</p>
      <p v-if="erro" class="falha" role="alert"><Icone nome="alert-triangle" :tamanho="18" /><span>{{ erro }}</span></p>
    </form>
    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="$emit('fechar')">Cancelar</BotaoPl>
      <BotaoPl variante="escura" :tamanho="52" :desabilitado="!valido" :carregando="salvando" @click="confirmar">Descartar alerta</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import type { AlertDto, DadosDescarte, MotivoDescarte } from '@/types/alertaDto'
import type { OpcaoUi } from '@/types/ui'

/**
 * Modal "Descartar alerta" (telas.md §3.5, tela 2B). Renderize com `v-if`.
 * Props: `alerta` (AlertDto), `motivos` (catálogo `dismissReasons`, na ordem de exibição), `salvando` (bloqueia tudo
 * e mostra o botão carregando) e `erro` (mensagem do servidor, mostrada no modal).
 * Eventos: `confirmar({ reasonCode, note })` e `fechar` (Cancelar, Esc ou scrim; não fecha enquanto `salvando`).
 * Regras: o motivo é obrigatório; a observação é obrigatória quando o motivo escolhido tem `requiresNote`
 * (não é fixo no "Outro"). "Descartar alerta" fica desabilitado até o formulário estar válido.
 */
@Component({ components: { BotaoPl, CampoArea, CampoSelect, Icone, ModalDialogo }, emits: ['confirmar', 'fechar'] })
export default class ModalDescartarAlerta extends Vue {
  @Prop({ required: true }) readonly alerta!: AlertDto
  @Prop({ default: () => [] }) readonly motivos!: MotivoDescarte[]
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  motivo = ''
  observacao = ''
  tentou = false

  get contexto(): string {
    const alvo = this.alerta.animal?.name ?? this.alerta.address.name
    return `${alvo} · ${this.alerta.summary} (regra ${this.alerta.ruleCode})`
  }
  get opcoesMotivo(): OpcaoUi[] {
    return this.motivos.map((m) => ({ valor: m.code, rotulo: m.label }))
  }
  get motivoEscolhido(): MotivoDescarte | null {
    return this.motivos.find((m) => m.code === this.motivo) ?? null
  }
  get exigeObservacao(): boolean {
    return this.motivoEscolhido?.requiresNote === true
  }
  get observacaoValida(): boolean {
    return !this.exigeObservacao || this.observacao.trim().length > 0
  }
  get valido(): boolean {
    return this.motivoEscolhido !== null && this.observacaoValida
  }

  confirmar(): void {
    this.tentou = true
    if (!this.valido || this.salvando) return
    this.$emit('confirmar', { reasonCode: this.motivo, note: this.observacao.trim() } satisfies DadosDescarte)
  }
}
</script>

<style scoped>
.form { display: flex; flex-direction: column; gap: 20px; }
.nota { font-size: var(--fs-small); color: var(--color-ink-3); }
.falha { display: flex; align-items: flex-start; gap: 8px; padding: 12px 16px; border-radius: 16px; background: var(--color-warning-bg); color: var(--color-warning); font-size: 15px; font-weight: 700; }
</style>
