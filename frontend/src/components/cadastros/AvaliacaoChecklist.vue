<template>
  <div class="checklist">
    <fieldset v-for="g in grupos" :key="g.rotulo" class="grupo">
      <legend class="titulo-grupo">{{ g.rotulo }}</legend>
      <div v-for="item in g.itens" :key="item.id" class="item" :class="{ critico: item.critical }">
        <div class="cabeca">
          <span :id="`${uid}-${item.id}`" class="rotulo">{{ item.label }}</span>
          <span v-if="item.critical" class="selo-critico"><Icone nome="alert-triangle" :tamanho="14" /> Item crítico</span>
        </div>
        <ControleSegmentado compacto :rotulo="item.label" :opcoes="opcoesNota" :model-value="respostas[item.id]?.rating ?? null" @update:model-value="(v: string | null) => alterar(item.id, { rating: v as NotaAmbiente })" />
        <CampoTexto
          :id-campo="`${uid}-obs-${item.id}`"
          rotulo="Observação (opcional)"
          :maxlength="500"
          :desabilitado="desabilitado"
          :erro="erros[item.id] ?? ''"
          :model-value="respostas[item.id]?.note ?? ''"
          @update:model-value="(v: string | number | null) => alterar(item.id, { note: String(v ?? '') })"
        />
      </div>
    </fieldset>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import Icone from '@/components/ui/Icone.vue'
import { ROTULO_NOTA_AMBIENTE } from '@/data/rotulosAdmin'
import type { ItemChecklistAmbiente, NotaAmbiente, RespostaItemAmbiente } from '@/types/ambiente'
import type { OpcaoUi } from '@/types/ui'
import { agruparChecklist, type GrupoChecklist, type RespostasAmbiente } from '@/utils/avaliacaoAmbiental'
import { novoId } from '@/utils/ids'

/**
 * Checklist da avaliação ambiental: itens agrupados, nota em escala de 4 níveis e observação.
 * Só props e eventos (`update:respostas` com o mapa completo). Nada é salvo aqui.
 */
@Component({ components: { CampoTexto, ControleSegmentado, Icone }, emits: ['update:respostas'] })
export default class AvaliacaoChecklist extends Vue {
  @Prop({ default: () => [] }) readonly itens!: ItemChecklistAmbiente[]
  @Prop({ default: () => ({}) }) readonly respostas!: RespostasAmbiente
  /** Erros por id do item. */
  @Prop({ default: () => ({}) }) readonly erros!: Record<string, string>
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean

  readonly uid = novoId('amb')
  readonly opcoesNota: OpcaoUi[] = (Object.keys(ROTULO_NOTA_AMBIENTE) as NotaAmbiente[]).map((n) => ({ valor: n, rotulo: ROTULO_NOTA_AMBIENTE[n] }))

  get grupos(): GrupoChecklist[] {
    return agruparChecklist(this.itens)
  }

  alterar(id: string, parte: Partial<RespostaItemAmbiente>): void {
    const atual = this.respostas[id] ?? { rating: null, note: '' }
    this.$emit('update:respostas', { ...this.respostas, [id]: { ...atual, ...parte } })
  }
}
</script>

<style scoped>
.checklist { display: flex; flex-direction: column; gap: 24px; }
.grupo { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: 14px; }
.titulo-grupo { padding: 0; margin-bottom: 8px; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.item { display: flex; flex-direction: column; gap: 10px; padding: 14px 16px; border-radius: 20px; background: var(--color-ground); }
.item.critico { box-shadow: inset 0 0 0 2px var(--color-warning); }
.cabeca { display: flex; flex-wrap: wrap; align-items: center; gap: 8px 12px; }
.rotulo { font-weight: 700; font-size: 16px; }
.selo-critico { display: inline-flex; align-items: center; gap: 4px; padding: 2px 10px; border-radius: var(--radius-pill); background: var(--color-warning-bg); color: var(--color-warning); font-size: 13px; font-weight: 700; }
</style>
