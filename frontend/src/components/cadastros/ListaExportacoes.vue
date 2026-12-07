<template>
  <ul class="lista" aria-label="Exportações para dados">
    <li v-for="r in execucoes" :key="r.id" class="item">
      <div class="linha">
        <span class="estado" :class="classe(r.status)"><Icone :nome="icone(r.status)" :tamanho="16" /> {{ ROTULO[r.status] }}</span>
        <span>{{ r.trigger === 'MANUAL' ? 'Manual' : 'Agendada' }}</span>
        <time :datetime="r.startedAt">{{ formatarDataHora(r.startedAt) }}</time>
        <span v-if="r.triggeredBy?.name" class="quem">{{ r.triggeredBy.name }}</span>
      </div>
      <p v-if="r.finishedAt" class="apoio">Terminou em {{ formatarDataHora(r.finishedAt) }}{{ total(r) !== null ? ` · ${total(r)} linhas` : '' }}</p>
      <p v-if="r.status === 'FAILED' && r.errorMessage" class="erro">{{ r.errorMessage }}</p>
    </li>
  </ul>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { DataExportRunDto, StatusExportacao } from '@/types/admin'
import { formatarDataHora } from '@/utils/formatacao'

const ROTULO: Record<StatusExportacao, string> = { RUNNING: 'Em andamento', SUCCEEDED: 'Concluída', FAILED: 'Falhou' }
const ICONE: Record<StatusExportacao, NomeIcone> = { RUNNING: 'sync', SUCCEEDED: 'check-circle', FAILED: 'alert-octagon' }

/** Execuções da exportação incremental para dados (contratos §5.6 X2). Estado sempre com ícone e texto. */
@Component({ components: { Icone } })
export default class ListaExportacoes extends Vue {
  @Prop({ default: () => [] }) readonly execucoes!: DataExportRunDto[]

  readonly ROTULO = ROTULO
  readonly formatarDataHora = formatarDataHora

  icone(s: StatusExportacao): NomeIcone {
    return ICONE[s]
  }
  classe(s: StatusExportacao): string {
    return s === 'FAILED' ? 'falha' : s === 'RUNNING' ? 'andamento' : 'ok'
  }
  total(r: DataExportRunDto): number | null {
    return r.rowCounts ? Object.values(r.rowCounts).reduce((a, b) => a + b, 0) : null
  }
}
</script>

<style scoped>
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
.item { padding: 12px 16px; border-radius: 18px; background: var(--color-ground); display: flex; flex-direction: column; gap: 4px; }
.linha { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 14px; }
.estado { display: inline-flex; align-items: center; gap: 6px; padding: 2px 10px; border-radius: var(--radius-pill); font-weight: 700; font-size: 14px; }
.estado.ok { background: var(--color-pine-light); color: var(--color-pine-dark); }
.estado.andamento { background: var(--color-info-bg); color: var(--color-info); }
.estado.falha { background: var(--color-critical-bg); color: var(--color-critical); }
.quem, .apoio { color: var(--color-ink-2); font-size: 14px; margin: 0; }
.erro { margin: 0; color: var(--color-critical); font-size: 14px; overflow-wrap: anywhere; }
</style>
