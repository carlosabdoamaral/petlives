<template>
  <div class="vacinas">
    <EstadoVazio v-if="vacinacoes.length === 0" titulo="Nenhuma vacina registrada." apoio="As vacinas aplicadas pela clínica aparecem aqui." icone="calendar" />
    <template v-else>
      <section v-if="proximas.length" aria-labelledby="vac-proximas">
        <h3 id="vac-proximas" class="titulo">Próximas doses</h3>
        <ul class="lista">
          <li v-for="v in proximas" :key="`p-${v.id}`" class="item">
            <p class="nome">{{ v.vaccine.name }}</p>
            <p class="apoio">
              {{ formatarData(v.nextDoseDueDate) }}
              <span class="prazo" :class="classe(v)"><Icone v-if="classe(v) !== 'info'" nome="alert-triangle" :tamanho="14" /> {{ prazo(v).texto }}</span>
            </p>
          </li>
        </ul>
      </section>
      <section aria-labelledby="vac-historico">
        <h3 id="vac-historico" class="titulo">Histórico</h3>
        <ul class="lista">
          <li v-for="v in historico" :key="v.id" class="item">
            <p class="nome">{{ v.vaccine.name }}<span v-if="v.doseLabel"> · {{ v.doseLabel }}</span></p>
            <p class="apoio">Aplicada em {{ formatarData(v.authorship.eventAt) }}{{ v.responsibleVet.name ? ` por ${v.responsibleVet.name}` : '' }}</p>
            <p class="apoio">Lote {{ v.lotNumber }}{{ v.manufacturer ? ` · ${v.manufacturer}` : '' }}<span v-if="v.corrected"> · corrigida</span></p>
          </li>
        </ul>
      </section>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import Icone from '@/components/ui/Icone.vue'
import type { VacinacaoTutor } from '@/types/tutorArea'
import { classificarPrazo, formatarData, type PrazoClassificado } from '@/utils/formatacao'

/** Histórico de vacinas e próximas doses do animal (V2), só leitura. */
@Component({ components: { EstadoVazio, Icone } })
export default class ListaVacinasTutor extends Vue {
  @Prop({ default: () => [] }) readonly vacinacoes!: VacinacaoTutor[]

  readonly formatarData = formatarData

  get historico(): VacinacaoTutor[] {
    return [...this.vacinacoes].sort((a, b) => b.authorship.eventAt.localeCompare(a.authorship.eventAt))
  }
  /** Próxima dose de cada vacina: só da aplicação mais recente dela. */
  get proximas(): VacinacaoTutor[] {
    const maisRecentes = new Map<string, VacinacaoTutor>()
    for (const v of this.historico) if (!maisRecentes.has(v.vaccine.id)) maisRecentes.set(v.vaccine.id, v)
    return [...maisRecentes.values()].filter((v) => v.nextDoseDueDate).sort((a, b) => String(a.nextDoseDueDate).localeCompare(String(b.nextDoseDueDate)))
  }
  prazo(v: VacinacaoTutor): PrazoClassificado {
    return classificarPrazo(String(v.nextDoseDueDate))
  }
  classe(v: VacinacaoTutor): string {
    return (this.prazo(v).severidade ?? 'INFO').toLowerCase()
  }
}
</script>

<style scoped>
.vacinas { display: flex; flex-direction: column; gap: 22px; }
.titulo { margin: 0 0 10px; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 10px; }
.item { padding: 12px 16px; border-radius: 18px; background: var(--color-ground); }
.nome { margin: 0; font-weight: 700; }
.apoio { margin: 2px 0 0; color: var(--color-ink-2); font-size: 15px; }
.prazo { font-weight: 700; margin-left: 6px; display: inline-flex; align-items: center; gap: 4px; }
.prazo.warning { color: var(--color-warning); }
.prazo.critical { color: var(--color-critical); }
.prazo.info { color: var(--color-info); }
</style>
