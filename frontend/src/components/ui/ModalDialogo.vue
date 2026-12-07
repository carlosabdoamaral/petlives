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
 * Modal de 520 px (raio `--radius-modal`, título `--fs-modal-title`). Renderize com `v-if` e ouça `@fechar` (Esc, scrim ou botão):
 * foco preso, Esc fecha, foco volta ao gatilho. Rodapé pelo slot `rodape`: "Cancelar" neutra + confirmação
 * escura (ação irreversível = botão escuro com verbo explícito, nunca vermelho). <900 px vira sheet inferior.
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
.contexto { margin-top: 4px; font-size: var(--fs-support); color: var(--color-ink-2); line-height: 1.4; }
.corpo { display: flex; flex-direction: column; gap: 16px; min-height: 0; }
.rodape { display: flex; justify-content: flex-end; gap: 8px; flex-wrap: wrap; }
/* Sheet no mobile: rodapé fica colado na base e os botões dividem a largura. */
@media (max-width: 899px) {
  .rodape { position: sticky; bottom: -28px; z-index: 1; margin: 0 -24px -28px; padding: 12px 24px max(16px, env(safe-area-inset-bottom)); background: var(--color-surface); box-shadow: 0 -1px 0 var(--color-line); }
  .rodape > * { flex: 1 1 140px; }
}
</style>
