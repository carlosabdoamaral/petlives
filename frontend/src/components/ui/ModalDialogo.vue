<template>
  <CamadaDialogo variante="modal" :rotulo-id="idTitulo" :descricao-id="contexto ? idContexto : ''" :fechar-no-scrim="fecharNoScrim" :permite-fechar="permiteFechar" @fechar="$emit('fechar')">
    <div class="cabecalho">
      <h2 :id="idTitulo">{{ titulo }}</h2>
      <p v-if="contexto" :id="idContexto" class="contexto">{{ contexto }}</p>
    </div>
    <div class="corpo"><slot /></div>
    <div v-if="$slots.rodape" class="rodape"><slot name="rodape" /></div>
  </CamadaDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CamadaDialogo from './CamadaDialogo.vue'
import { novoId } from '@/utils/ids'

/**
 * Modal de 560 px (raio 32, título display 30). Renderize com `v-if` e ouça `@fechar` (Esc, scrim ou botão):
 * foco preso, Esc fecha, foco volta ao gatilho. Rodapé pelo slot `rodape`: "Cancelar" neutra 52 + confirmação
 * escura 52 (ação irreversível = botão escuro com verbo explícito, nunca vermelho). <900 px vira sheet inferior.
 * Use `permiteFechar=false` enquanto salva.
 */
@Component({ components: { CamadaDialogo }, emits: ['fechar'] })
export default class ModalDialogo extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  /** Linha de contexto de 15 px sob o título (ex.: "Thor · temperatura 39,8 °C…"). */
  @Prop({ default: '' }) readonly contexto!: string
  @Prop({ type: Boolean, default: true }) readonly fecharNoScrim!: boolean
  @Prop({ type: Boolean, default: true }) readonly permiteFechar!: boolean
  readonly idTitulo = novoId('modal-titulo')
  readonly idContexto = novoId('modal-contexto')
}
</script>

<style scoped>
.cabecalho h2 { font-size: var(--fs-modal-title); line-height: 1.15; }
.contexto { margin-top: 6px; font-size: 15px; color: var(--color-ink-2); line-height: 1.4; }
.corpo { display: flex; flex-direction: column; gap: 20px; min-height: 0; }
.rodape { display: flex; justify-content: flex-end; gap: 10px; flex-wrap: wrap; }
@media (max-width: 899px) { .rodape > * { flex: 1 1 auto; } }
</style>
