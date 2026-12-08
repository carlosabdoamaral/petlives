<template>
  <ModalDialogo :titulo="passo === 1 ? 'Anonimizar tutor?' : 'Confirmar anonimização'" :contexto="`Passo ${passo} de 2`" :permite-fechar="!processando" @fechar="$emit('fechar')">
    <template v-if="passo === 1">
      <FaixaAviso tom="atencao">
        <span>Nome, telefone e e-mail do tutor serão substituídos por dados anônimos e o acesso dele ao portal será desativado. Os registros clínicos dos animais são mantidos. Não é possível desfazer.</span>
      </FaixaAviso>
      <p class="resumo">Tutor: <strong>{{ tutor.name }}</strong> · {{ tutor.animalCount }} {{ tutor.animalCount === 1 ? 'animal vinculado' : 'animais vinculados' }}</p>
    </template>

    <template v-else>
      <CampoSelect id-campo="anon-motivo" rotulo="Motivo" obrigatorio placeholder="Selecione o motivo" :opcoes="opcoesMotivo" :model-value="motivo" :erro="erroMotivo" @update:model-value="(v: string | null) => (motivo = (v ?? '') as MotivoAnonimizacao | '')" />
      <CampoArea id-campo="anon-detalhe" :rotulo="motivo === 'OUTRO' ? 'Detalhe do motivo' : 'Observação (opcional)'" :obrigatorio="motivo === 'OUTRO'" :linhas="2" :maxlength="300" :erro="erroDetalhe" :model-value="detalhe" @update:model-value="(v: string | null) => (detalhe = v ?? '')" />
      <CampoTexto
        id-campo="anon-nome"
        :rotulo="`Digite o nome do tutor para confirmar`"
        :apoio="`Nome: ${tutor.name}`"
        autocomplete="off"
        :model-value="digitado"
        @update:model-value="(v: string | number | null) => (digitado = String(v ?? ''))"
      />
      <FaixaAviso v-if="erro" tom="critico"><span>{{ erro }}</span></FaixaAviso>
    </template>

    <template #rodape>
      <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="passo === 1 ? $emit('fechar') : (passo = 1)">{{ passo === 1 ? 'Cancelar' : 'Voltar' }}</BotaoPl>
      <BotaoPl v-if="passo === 1" variante="escura" :tamanho="52" @click="passo = 2">Continuar</BotaoPl>
      <BotaoPl v-else variante="escura" :tamanho="52" :carregando="processando" :desabilitado="!pronto" @click="confirmar">Anonimizar tutor</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import type { AnonymizeRequest, TutorDto } from '@/types/admin'
import type { OpcaoUi } from '@/types/ui'
import { MOTIVOS_ANONIMIZACAO, confirmacaoNomeValida, montarPedidoAnonimizacao, type MotivoAnonimizacao } from '@/utils/anonimizacao'

/**
 * Anonimização em dois passos (telas.md §3.19): explica os efeitos e, depois, exige o nome do tutor digitado e o motivo.
 * O botão fica desabilitado até o nome conferir; nada é emitido antes disso. Só props e eventos (`confirmar`, `fechar`).
 */
@Component({ components: { BotaoPl, CampoArea, CampoSelect, CampoTexto, FaixaAviso, ModalDialogo }, emits: ['confirmar', 'fechar'] })
export default class AnonimizarTutorDialogo extends Vue {
  @Prop({ required: true }) readonly tutor!: TutorDto
  @Prop({ type: Boolean, default: false }) readonly processando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  readonly opcoesMotivo: OpcaoUi[] = MOTIVOS_ANONIMIZACAO.map((m) => ({ valor: m.valor, rotulo: m.rotulo }))
  passo: 1 | 2 = 1
  digitado = ''
  motivo: MotivoAnonimizacao | '' = ''
  detalhe = ''
  tentou = false

  get nomeConfere(): boolean {
    return confirmacaoNomeValida(this.tutor.name, this.digitado)
  }
  get pedido(): AnonymizeRequest | null {
    return montarPedidoAnonimizacao(this.motivo, this.detalhe)
  }
  get pronto(): boolean {
    return this.nomeConfere && this.pedido !== null
  }
  get erroMotivo(): string {
    return this.tentou && !this.motivo ? 'Escolha o motivo.' : ''
  }
  get erroDetalhe(): string {
    return this.tentou && this.motivo === 'OUTRO' && !this.detalhe.trim() ? 'Descreva o motivo.' : ''
  }

  confirmar(): void {
    this.tentou = true
    const pedido = this.pedido
    if (!this.nomeConfere || !pedido || this.processando) return
    this.$emit('confirmar', pedido)
  }
}
</script>

<style scoped>
.resumo { margin: 12px 0 0; }
</style>
