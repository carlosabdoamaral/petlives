<template>
  <CamadaDialogo variante="painel" :rotulo-id="idTitulo" :descricao-id="contexto ? idContexto : ''" :permite-fechar="permiteFechar" @fechar="$emit('fechar')">
    <header class="topo">
      <div class="titulos">
        <h2 :id="idTitulo">{{ titulo }}</h2>
        <p v-if="contexto" :id="idContexto" class="contexto">{{ contexto }}</p>
      </div>
      <button type="button" class="fechar" aria-label="Fechar" @click="$emit('fechar')"><Icone nome="x" :tamanho="20" /></button>
    </header>
    <div v-if="$slots.abas" class="abas"><slot name="abas" /></div>
    <div class="corpo"><slot /></div>
    <footer v-if="$slots.rodape" class="rodape"><slot name="rodape" /></footer>
  </CamadaDialogo>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CamadaDialogo from './CamadaDialogo.vue'
import Icone from './Icone.vue'
import { novoId } from '@/utils/ids'

/**
 * Painel lateral (drawer) de 520 px à direita, para criar/editar em Cadastros (telas.md §3.14).
 * Renderize com `v-if` e ouça `@fechar`. Slots: padrão (corpo com rolagem), `abas` (ex.: Dados | Histórico),
 * `rodape` ("Cancelar" neutra + "Salvar" primária). <900 px ocupa a página inteira.
 */
@Component({ components: { CamadaDialogo, Icone }, emits: ['fechar'] })
export default class PainelLateral extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  @Prop({ default: '' }) readonly contexto!: string
  @Prop({ type: Boolean, default: true }) readonly permiteFechar!: boolean
  readonly idTitulo = novoId('painel-titulo')
  readonly idContexto = novoId('painel-contexto')
}
</script>

<style scoped>
.topo { display: flex; align-items: flex-start; justify-content: space-between; gap: 12px; flex: none; }
.titulos h2 { font-size: var(--fs-modal-title); line-height: 1.15; }
.contexto { margin-top: 4px; font-size: var(--fs-support); color: var(--color-ink-2); }
.fechar { flex: none; width: 44px; height: 44px; border: 0; border-radius: 50%; background: var(--color-sand); color: var(--color-ink); display: inline-flex; align-items: center; justify-content: center; }
.abas { flex: none; }
.corpo { flex: 1; min-height: 0; overflow: auto; display: flex; flex-direction: column; gap: 16px; padding: 6px; margin: -6px; }
.rodape { flex: none; display: flex; justify-content: flex-end; gap: 8px; padding-top: 4px; flex-wrap: wrap; }
@media (max-width: 899px) { .rodape { padding-bottom: env(safe-area-inset-bottom); } .rodape > * { flex: 1 1 120px; } }
</style>
