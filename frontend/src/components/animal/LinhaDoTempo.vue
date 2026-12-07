<template>
  <Cartao titulo="Linha do tempo">
    <p class="nota"><Icone nome="lock" :tamanho="16" /> Registros são imutáveis: uma correção cria nova versão e mantém a original.</p>
    <div class="filtros">
      <ControleSegmentado :model-value="filtro" :opcoes="opcoesFiltro" rotulo="Filtrar por tipo de registro" modo="abas" :controla="idPainel" :compacto="true" @update:model-value="$emit('update:filtro', $event)" />
    </div>
    <div :id="idPainel" role="tabpanel" aria-label="Registros do animal">
    <Carregando v-if="carregando && itens.length === 0" :quantidade="4" />
    <EstadoErro v-else-if="erro && itens.length === 0" :mensagem="erro" @repetir="$emit('repetir')" />
    <EstadoVazio v-else-if="itens.length === 0" titulo="Nenhum registro ainda." apoio="Os atendimentos, vacinas, eventos e execuções do plano aparecem aqui." icone="history" />
    <ol v-else class="trilho" aria-label="Registros do animal, do mais recente para o mais antigo">
      <ItemLinhaDoTempo v-for="i in itens" :key="`${i.kind}-${i.id}`" :item="i" :pode-corrigir="podeCorrigir" @corrigir="$emit('corrigir', $event)" />
    </ol>
    <ListaCarregarMais :tem-mais="temMais" :restantes="restantes" :carregando="carregando && itens.length > 0" :erro="itens.length > 0 ? erro : ''" rotulo="Carregar anteriores" :contagem="true" @carregar="$emit('carregar')" />
    </div>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Cartao from '@/components/ui/Cartao.vue'
import Icone from '@/components/ui/Icone.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import ItemLinhaDoTempo from './ItemLinhaDoTempo.vue'
import type { TimelineItem } from '@/types/clinico'
import type { OpcaoUi } from '@/types/ui'
import { novoId } from '@/utils/ids'
import { FILTROS_LINHA_DO_TEMPO } from '@/utils/linhaDoTempo'

/** Cartão "Linha do tempo" (H1): itens por cursor, filtro por tipo e "Carregar anteriores (N)". */
@Component({ components: { Cartao, Icone, Carregando, EstadoErro, EstadoVazio, ControleSegmentado, ListaCarregarMais, ItemLinhaDoTempo }, emits: ['update:filtro', 'carregar', 'repetir', 'corrigir'] })
export default class LinhaDoTempo extends Vue {
  @Prop({ default: () => [] }) readonly itens!: TimelineItem[]
  @Prop({ default: 'todos' }) readonly filtro!: string
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ type: Boolean, default: false }) readonly temMais!: boolean
  @Prop({ default: 0 }) readonly restantes!: number
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly idPainel = novoId('linha-tempo')
  readonly opcoesFiltro: OpcaoUi[] = FILTROS_LINHA_DO_TEMPO.map((f) => ({ valor: f.valor, rotulo: f.rotulo }))
}
</script>

<style scoped>
.nota { display: flex; align-items: center; gap: 8px; font-size: var(--fs-support); color: var(--color-ink-2); margin-bottom: 16px; }
.filtros { margin: -6px -6px 14px; padding: 6px; overflow-x: auto; }
.trilho { margin: 0; padding: 0; list-style: none; }
</style>
