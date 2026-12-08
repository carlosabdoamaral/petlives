<template>
  <ul class="lista" aria-label="Refeições de hoje">
    <li v-for="o in ocorrencias" :key="`${o.planItemId}-${o.scheduledAt}`" class="item" :class="o.state.toLowerCase()">
      <div class="texto">
        <p class="titulo">{{ o.food.name }} · {{ formatarHora(o.scheduledAt) }}</p>
        <p class="apoio">Previsto: {{ formatarNumero(o.plannedQuantity) }} {{ o.unit }}</p>
        <p class="estado">
          <Icone :nome="icone(o.state)" :tamanho="16" />
          {{ ROTULO_ESTADO_OCORRENCIA[o.state] }}<template v-if="o.state === 'LATE' && o.lateMinutes"> há {{ atraso(o.lateMinutes) }}</template>
          <template v-if="o.state === 'PARTIAL' && o.execution?.actualQuantity !== null && o.execution"> ({{ formatarNumero(o.execution.actualQuantity) }} {{ o.unit }})</template>
          <template v-if="o.state === 'NOT_DONE' && o.execution?.notDoneReason"> ({{ o.execution.notDoneReason }})</template>
          <template v-if="o.execution?.corrected"> · corrigida</template>
        </p>
      </div>
      <div class="acoes">
        <template v-if="!o.execution">
          <BotaoPl variante="primaria" :tamanho="44" :desabilitado="desabilitado" @click="$emit('feita', o)">Feita</BotaoPl>
          <BotaoPl variante="tonal" :tamanho="44" :desabilitado="desabilitado" @click="$emit('registrar', o)">Em parte ou não feita</BotaoPl>
        </template>
        <BotaoPl v-else-if="ehMarcacaoDoTutor(o)" variante="neutra" :tamanho="44" :desabilitado="desabilitado" @click="$emit('corrigir', o)">Corrigir</BotaoPl>
        <span v-else class="apoio">Registrada pela clínica.</span>
      </div>
    </li>
  </ul>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { EstadoOcorrencia, OcorrenciaAlimentar } from '@/types/tutorArea'
import { formatarHora, formatarNumero } from '@/utils/formatacao'
import { ROTULO_ESTADO_OCORRENCIA, ehMarcacaoDoTutor } from '@/utils/tutorArea'

const ICONE: Record<EstadoOcorrencia, NomeIcone> = { PENDING: 'dot-circle', LATE: 'alert-triangle', DONE: 'check-circle', PARTIAL: 'check', NOT_DONE: 'x' }

/**
 * Checklist da alimentação do dia (telas.md §3.20). Cada refeição mostra o estado em texto e ícone.
 * Eventos: `feita` (marca sem perguntar), `registrar` (abre o diálogo de parcial/não feita) e `corrigir`
 * (só para o que o próprio tutor marcou: não há "desmarcar", a correção guarda o motivo).
 */
@Component({ components: { BotaoPl, Icone }, emits: ['feita', 'registrar', 'corrigir'] })
export default class ChecklistAlimentar extends Vue {
  @Prop({ default: () => [] }) readonly ocorrencias!: OcorrenciaAlimentar[]
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean

  readonly ROTULO_ESTADO_OCORRENCIA = ROTULO_ESTADO_OCORRENCIA
  readonly formatarHora = formatarHora
  readonly formatarNumero = formatarNumero
  readonly ehMarcacaoDoTutor = ehMarcacaoDoTutor

  icone(e: EstadoOcorrencia): NomeIcone {
    return ICONE[e]
  }
  atraso(min: number): string {
    return min >= 60 ? `${Math.floor(min / 60)} h${min % 60 ? ` ${min % 60} min` : ''}` : `${min} min`
  }
}
</script>

<style scoped>
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 12px; }
.item { display: flex; flex-wrap: wrap; justify-content: space-between; gap: 12px; padding: 14px 16px; border-radius: 20px; background: var(--color-ground); }
.item.late { box-shadow: inset 0 0 0 2px var(--color-warning); }
.texto { min-width: 0; flex: 1 1 240px; }
.titulo { margin: 0; font-weight: 700; font-size: 17px; }
.apoio { margin: 2px 0 0; color: var(--color-ink-2); font-size: 15px; }
.estado { margin: 6px 0 0; display: flex; align-items: center; gap: 6px; font-weight: 700; }
.late .estado { color: var(--color-warning); }
.done .estado, .partial .estado { color: var(--color-pine-dark); }
.not_done .estado { color: var(--color-critical); }
.acoes { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
</style>
