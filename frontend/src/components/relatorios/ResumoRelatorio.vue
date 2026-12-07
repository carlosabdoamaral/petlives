<template>
  <div class="resumo">
    <p class="periodo">{{ resumo.label }} · {{ formatarData(resumo.from) }} a {{ formatarData(resumo.to) }}</p>

    <div class="cartoes">
      <CartaoResumo rotulo="Animais" :valor="resumo.animals.total" icone="paw" :apoio="apoioEspecies" />
      <CartaoResumo rotulo="Atendimentos" :valor="resumo.encounters.total" icone="stethoscope" />
      <CartaoResumo rotulo="Alertas" :valor="resumo.alerts.total" icone="alert-triangle" :apoio="apoioAlertas" />
      <CartaoResumo rotulo="Vacinas aplicadas" :valor="resumo.vaccinations.applied" icone="calendar" :apoio="`${resumo.vaccinations.overdueAtEnd} em atraso no fim do período`" />
      <CartaoResumo rotulo="Nascimentos" :valor="resumo.reproduction.births" icone="paw" :apoio="`${resumo.reproduction.offspringAlive} filhotes vivos · ${resumo.reproduction.pregnanciesActiveAtEnd} gestações ativas`" />
      <CartaoResumo rotulo="Aderência alimentar" :valor="aderencia" icone="list" />
    </div>

    <section v-if="resumo.animals.bySpecies.length" class="bloco" aria-labelledby="r-especies">
      <h3 id="r-especies" class="titulo">Animais por espécie</h3>
      <table class="tabela">
        <thead><tr><th scope="col">Espécie</th><th scope="col" class="num">Animais</th></tr></thead>
        <tbody><tr v-for="e in resumo.animals.bySpecies" :key="e.speciesCode"><th scope="row">{{ e.namePlural }}</th><td class="num">{{ e.count }}</td></tr></tbody>
      </table>
    </section>

    <section v-if="resumo.measurements.length" class="bloco" aria-labelledby="r-medidas">
      <h3 id="r-medidas" class="titulo">Aferições</h3>
      <table class="tabela">
        <thead>
          <tr><th scope="col">Parâmetro</th><th scope="col" class="num">Registros</th><th scope="col" class="num">Fora da faixa</th><th scope="col" class="num">Média</th><th scope="col" class="num">Mínimo</th><th scope="col" class="num">Máximo</th></tr>
        </thead>
        <tbody>
          <tr v-for="m in resumo.measurements" :key="m.type">
            <th scope="row">{{ ROTULO_TIPO_MEDIDA[m.type] ?? m.type }}</th>
            <td class="num">{{ m.count }}</td>
            <td class="num">{{ m.outOfRange }}</td>
            <td class="num">{{ medida(m.mean, m.unit) }}</td>
            <td class="num">{{ medida(m.min, m.unit) }}</td>
            <td class="num">{{ medida(m.max, m.unit) }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section v-if="resumo.alerts.byRule.length" class="bloco" aria-labelledby="r-regras">
      <h3 id="r-regras" class="titulo">Alertas por regra</h3>
      <table class="tabela">
        <thead><tr><th scope="col">Regra</th><th scope="col" class="num">Alertas</th><th scope="col" class="num">Descartados</th></tr></thead>
        <tbody><tr v-for="r in resumo.alerts.byRule" :key="r.ruleCode"><th scope="row">{{ r.ruleCode }}</th><td class="num">{{ r.count }}</td><td class="num">{{ r.dismissed }}</td></tr></tbody>
      </table>
    </section>

    <section v-if="resumo.encounters.byVet.length" class="bloco" aria-labelledby="r-vets">
      <h3 id="r-vets" class="titulo">Atendimentos por veterinário</h3>
      <table class="tabela">
        <thead><tr><th scope="col">Veterinário</th><th scope="col" class="num">Atendimentos</th></tr></thead>
        <tbody><tr v-for="(v, i) in resumo.encounters.byVet" :key="v.vet.id ?? i"><th scope="row">{{ v.vet.name }}</th><td class="num">{{ v.count }}</td></tr></tbody>
      </table>
    </section>

    <p v-if="resumo.environment" class="ambiente">
      <Icone nome="building" :tamanho="16" />
      {{ resumo.environment.assessments }} avaliações ambientais{{ resumo.environment.lastAssessmentAt ? `, a última em ${formatarData(resumo.environment.lastAssessmentAt)}` : '' }}.
    </p>

    <EstadoVazio v-if="vazio" titulo="Nenhum dado para esses filtros." icone="file-chart" />
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CartaoResumo from '@/components/ui/CartaoResumo.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import Icone from '@/components/ui/Icone.vue'
import { ROTULO_TIPO_MEDIDA } from '@/data/rotulosAdmin'
import type { ReportSummaryResponse } from '@/types/relatorios'
import { formatarData, formatarMedida, formatarNumero } from '@/utils/formatacao'

/** Pré-visualização do resumo do período (G1): totais e tabelas. Só props. */
@Component({ components: { CartaoResumo, EstadoVazio, Icone } })
export default class ResumoRelatorio extends Vue {
  @Prop({ required: true }) readonly resumo!: ReportSummaryResponse

  readonly ROTULO_TIPO_MEDIDA = ROTULO_TIPO_MEDIDA
  readonly formatarData = formatarData

  get aderencia(): string {
    const a = this.resumo.feeding.adherencePercent
    return a === null ? '—' : `${formatarNumero(a, 0)}%`
  }
  get apoioEspecies(): string {
    return this.resumo.animals.bySpecies.map((e) => `${e.count} ${e.namePlural.toLowerCase()}`).join(' · ')
  }
  get apoioAlertas(): string {
    const s = this.resumo.alerts.bySeverity
    return `${s.CRITICAL ?? 0} críticos · ${s.WARNING ?? 0} de atenção · ${s.INFO ?? 0} informativos`
  }
  get vazio(): boolean {
    const r = this.resumo
    return r.animals.total === 0 && r.encounters.total === 0 && r.alerts.total === 0 && r.measurements.length === 0
  }
  medida(v: number | null, unidade: string): string {
    return v === null ? '—' : formatarMedida(v, unidade)
  }
}
</script>

<style scoped>
.resumo { display: flex; flex-direction: column; gap: 22px; }
.periodo { margin: 0; color: var(--color-ink-2); font-weight: 700; }
.cartoes { display: grid; grid-template-columns: repeat(auto-fill, minmax(min(240px, 100%), 1fr)); gap: 16px; }
.bloco { display: flex; flex-direction: column; gap: 8px; overflow-x: auto; }
.titulo { margin: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.tabela { width: 100%; border-collapse: collapse; font-size: 15px; }
.tabela th, .tabela td { text-align: left; padding: 10px 12px; border-bottom: 1px solid var(--color-sand); }
.tabela thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.tabela tbody th { font-weight: 400; }
.num { text-align: right !important; font-variant-numeric: tabular-nums; }
.ambiente { display: flex; align-items: center; gap: 8px; margin: 0; }
</style>
