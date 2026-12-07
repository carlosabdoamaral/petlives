<template>
  <ModalDialogo :titulo="descartar ? 'Descartar alerta' : 'Resolver alerta'" :contexto="alerta.summary" :permite-fechar="!salvando" @fechar="$emit('fechar')">
    <FaixaAviso v-if="erro" tom="critico">{{ erro }}</FaixaAviso>
    <CampoSelect v-if="descartar" v-model="codigo" rotulo="Motivo (obrigatório)" :opcoes="opcoes" placeholder="Escolha um motivo" :obrigatorio="true" />
    <CampoArea
      v-model="nota"
      :rotulo="descartar ? 'Observação' : 'Como foi resolvido (opcional)'"
      :obrigatorio="descartar && exigeNota"
      :linhas="3"
      :apoio="descartar && exigeNota ? 'Obrigatória para este motivo.' : ''"
    />
    <p class="apoio">{{ descartar ? 'O alerta não é apagado: o descarte fica na auditoria com seu nome, motivo e horário.' : 'O alerta sai de "Em andamento" e continua no histórico.' }}</p>
    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="$emit('fechar')">Cancelar</BotaoPl>
      <BotaoPl variante="escura" :tamanho="52" :desabilitado="!podeConfirmar" :carregando="salvando" @click="confirmar">{{ descartar ? 'Descartar alerta' : 'Marcar como resolvido' }}</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import type { AlertDto } from '@/types/clinico'
import type { MotivoDescarte } from '@/types/catalogo'
import type { OpcaoUi } from '@/types/ui'

/** Modal para Resolver (nota opcional, L5) ou Descartar (motivo do catálogo obrigatório, L6). Quem chama faz a requisição. */
@Component({ components: { ModalDialogo, BotaoPl, CampoSelect, CampoArea, FaixaAviso }, emits: ['fechar', 'confirmar'] })
export default class ModalAlerta extends Vue {
  @Prop({ required: true }) readonly alerta!: AlertDto
  @Prop({ default: 'resolver' }) readonly modo!: 'resolver' | 'descartar'
  @Prop({ default: () => [] }) readonly motivos!: MotivoDescarte[]
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  codigo = ''
  nota = ''

  get descartar(): boolean {
    return this.modo === 'descartar'
  }
  get opcoes(): OpcaoUi[] {
    return [...this.motivos].sort((a, b) => a.displayOrder - b.displayOrder).map((m) => ({ valor: m.code, rotulo: m.label }))
  }
  get exigeNota(): boolean {
    return this.motivos.find((m) => m.code === this.codigo)?.requiresNote ?? false
  }
  get podeConfirmar(): boolean {
    if (this.salvando) return false
    if (!this.descartar) return true
    return this.codigo !== '' && (!this.exigeNota || this.nota.trim().length > 0)
  }
  confirmar(): void {
    if (!this.podeConfirmar) return
    this.$emit('confirmar', { reasonCode: this.codigo, note: this.nota.trim() })
  }
}
</script>

<style scoped>
.apoio { font-size: var(--fs-small); color: var(--color-ink-2); margin: 0; }
</style>
