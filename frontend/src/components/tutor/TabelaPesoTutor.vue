<template>
  <div class="peso">
    <EstadoVazio v-if="pontos.length === 0" titulo="Nenhuma pesagem registrada." apoio="As pesagens feitas pela clínica aparecem aqui." icone="file-chart" />
    <template v-else>
      <p v-if="serie.current" class="atual">Peso atual: <strong>{{ formatarMedida(serie.current.value, serie.unit) }}</strong> em {{ formatarData(serie.current.eventAt) }}</p>
      <svg v-if="pontos.length > 1" class="grafico" viewBox="0 0 300 100" role="img" :aria-label="descricao" preserveAspectRatio="none">
        <polyline :points="linha" fill="none" stroke="var(--color-pine-dark)" stroke-width="2.5" vector-effect="non-scaling-stroke" />
        <circle v-for="(p, i) in coordenadas" :key="i" :cx="p.x" :cy="p.y" r="3" fill="var(--color-pine-dark)" />
      </svg>
      <table class="tabela">
        <caption class="so-leitor">Pesagens do animal, da mais recente para a mais antiga</caption>
        <thead><tr><th scope="col">Data</th><th scope="col" class="num">Peso</th><th scope="col">Observação</th></tr></thead>
        <tbody>
          <tr v-for="p in recentes" :key="p.measurementId">
            <th scope="row">{{ formatarData(p.eventAt) }}</th>
            <td class="num">{{ formatarMedida(p.value, serie.unit) }}</td>
            <td>{{ p.corrected ? 'Corrigida' : '' }}</td>
          </tr>
        </tbody>
      </table>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import type { SeriePesoTutor } from '@/types/tutorArea'
import { formatarData, formatarMedida } from '@/utils/formatacao'

/**
 * Evolução do peso do animal (H2): gráfico simples e tabela. O tutor não vê faixa de referência nem avaliação clínica
 * (contratos §2.3): só os valores medidos.
 */
@Component({ components: { EstadoVazio } })
export default class TabelaPesoTutor extends Vue {
  @Prop({ required: true }) readonly serie!: SeriePesoTutor

  readonly formatarData = formatarData
  readonly formatarMedida = formatarMedida

  get pontos(): SeriePesoTutor['points'] {
    return [...this.serie.points].sort((a, b) => a.eventAt.localeCompare(b.eventAt))
  }
  get recentes(): SeriePesoTutor['points'] {
    return [...this.pontos].reverse()
  }
  get coordenadas(): { x: number; y: number }[] {
    const valores = this.pontos.map((p) => p.value)
    const min = Math.min(...valores)
    const max = Math.max(...valores)
    const faixa = max - min || 1
    const n = this.pontos.length
    return this.pontos.map((p, i) => ({ x: 8 + (i / Math.max(n - 1, 1)) * 284, y: 90 - ((p.value - min) / faixa) * 80 }))
  }
  get linha(): string {
    return this.coordenadas.map((c) => `${c.x.toFixed(1)},${c.y.toFixed(1)}`).join(' ')
  }
  get descricao(): string {
    const p = this.pontos
    return `Evolução do peso: de ${formatarMedida(p[0].value, this.serie.unit)} em ${formatarData(p[0].eventAt)} a ${formatarMedida(p[p.length - 1].value, this.serie.unit)} em ${formatarData(p[p.length - 1].eventAt)}.`
  }
}
</script>

<style scoped>
.peso { display: flex; flex-direction: column; gap: 14px; }
.atual { margin: 0; font-size: var(--fs-lead); }
.grafico { width: 100%; height: 140px; background: var(--color-ground); border-radius: 18px; }
.tabela { width: 100%; border-collapse: collapse; font-size: 15px; }
.tabela th, .tabela td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--color-sand); }
.tabela thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.tabela tbody th { font-weight: 400; }
.num { text-align: right !important; font-variant-numeric: tabular-nums; }
.so-leitor { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
</style>
