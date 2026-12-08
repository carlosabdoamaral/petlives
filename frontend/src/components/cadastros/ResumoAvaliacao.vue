<template>
  <article class="avaliacao" :aria-label="`Avaliação de ${data}`">
    <header class="topo">
      <div>
        <h3 class="titulo">{{ data }}</h3>
        <p class="autor">{{ avaliacao.authorship.author.name }}</p>
      </div>
      <SeloCorrigida v-if="avaliacao.corrected" />
    </header>

    <div class="indice">
      <template v-if="avaliacao.index">
        <span class="pontos">{{ formatarNumero(avaliacao.index.score, 0) }}<small>/100</small></span>
        <span class="faixa">Índice ambiental: {{ faixa }}</span>
        <span v-if="variacao !== null" class="variacao">
          <Icone :nome="variacao >= 0 ? 'arrow-up' : 'arrow-down'" :tamanho="14" />
          {{ variacao === 0 ? 'Igual à avaliação anterior' : `${variacao > 0 ? '+' : ''}${formatarNumero(variacao)} pontos desde a anterior` }}
        </span>
      </template>
      <span v-else class="faixa"><Icone nome="info" :tamanho="16" /> Índice não calculado: menos de {{ minimo }} itens avaliados.</span>
    </div>

    <ul class="contagem" aria-label="Resumo das notas">
      <li>{{ avaliacao.summary.adequate }} adequados</li>
      <li>{{ avaliacao.summary.partial }} parcialmente adequados</li>
      <li>{{ avaliacao.summary.inadequate }} inadequados</li>
      <li>{{ avaliacao.summary.notApplicable }} não se aplicam</li>
    </ul>

    <ul v-if="avaliacao.alerts.length" class="alertas" aria-label="Alertas gerados pela avaliação">
      <li v-for="a in avaliacao.alerts" :key="a.id" class="alerta">
        <SeloSeveridade :severidade="a.severity" />
        <span class="texto">{{ a.summary || a.ruleDescription }}</span>
        <SeloPendenteValidacao v-if="!a.ruleValidated" />
      </li>
    </ul>

    <p v-if="avaliacao.overallNote" class="observacao">{{ avaliacao.overallNote }}</p>
    <p v-if="avaliacao.corrected && avaliacao.correctionReason" class="motivo"><Icone nome="history" :tamanho="14" /> Motivo da correção: {{ avaliacao.correctionReason }}</p>

    <details class="itens">
      <summary>Ver itens avaliados ({{ avaliacao.items.length }})</summary>
      <table class="tabela">
        <caption class="so-leitor">Itens avaliados em {{ data }}</caption>
        <thead><tr><th scope="col">Item</th><th scope="col">Nota</th><th scope="col">Observação</th></tr></thead>
        <tbody>
          <tr v-for="i in avaliacao.items" :key="i.checklistItem.id">
            <th scope="row">{{ i.checklistItem.label }}<span v-if="i.checklistItem.critical" class="critico"> (crítico)</span></th>
            <td><span class="nota" :class="classeNota(i.rating)"><Icone :nome="iconeNota(i.rating)" :tamanho="14" /> {{ rotuloNota(i.rating) }}</span></td>
            <td>{{ i.note || '—' }}</td>
          </tr>
        </tbody>
      </table>
    </details>

    <slot name="acoes" />
  </article>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
import SeloPendenteValidacao from '@/components/ui/SeloPendenteValidacao.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import type { NomeIcone } from '@/data/icones'
import { ROTULO_NOTA_AMBIENTE } from '@/data/rotulosAdmin'
import type { EnvironmentAssessmentDto, NotaAmbiente } from '@/types/ambiente'
import { MINIMO_ITENS_INDICE, rotuloFaixa } from '@/utils/avaliacaoAmbiental'
import { formatarDataHora, formatarNumero } from '@/utils/formatacao'

const ICONE_NOTA: Record<NotaAmbiente, NomeIcone> = { ADEQUATE: 'check-circle', PARTIAL: 'alert-triangle', INADEQUATE: 'alert-octagon', NOT_APPLICABLE: 'minus' }

/** Uma avaliação ambiental registrada: índice, notas, alertas e itens. Só leitura; ações vão no slot `acoes`. */
@Component({ components: { Icone, SeloCorrigida, SeloPendenteValidacao, SeloSeveridade } })
export default class ResumoAvaliacao extends Vue {
  @Prop({ required: true }) readonly avaliacao!: EnvironmentAssessmentDto
  /** Diferença do índice em relação à avaliação anterior. */
  @Prop({ default: null }) readonly variacao!: number | null

  readonly formatarNumero = formatarNumero
  readonly minimo = MINIMO_ITENS_INDICE

  get data(): string {
    return formatarDataHora(this.avaliacao.authorship.eventAt)
  }
  get faixa(): string {
    const i = this.avaliacao.index
    return i ? rotuloFaixa(i.band, i.score) : ''
  }
  rotuloNota(n: NotaAmbiente): string {
    return ROTULO_NOTA_AMBIENTE[n] ?? n
  }
  iconeNota(n: NotaAmbiente): NomeIcone {
    return ICONE_NOTA[n] ?? 'info'
  }
  classeNota(n: NotaAmbiente): string {
    return n === 'INADEQUATE' ? 'ruim' : n === 'PARTIAL' ? 'meio' : 'bom'
  }
}
</script>

<style scoped>
.avaliacao { display: flex; flex-direction: column; gap: 10px; padding: 14px 16px; border-radius: var(--radius-kpi); background: var(--color-surface); box-shadow: var(--shadow-card); }
.topo { display: flex; justify-content: space-between; gap: 12px; align-items: flex-start; }
.titulo { margin: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.autor { margin: 2px 0 0; color: var(--color-ink-2); font-size: 14px; }
.indice { display: flex; flex-wrap: wrap; align-items: baseline; gap: 6px 14px; }
.pontos { font-family: var(--font-display); font-size: var(--fs-kpi); font-weight: 600; line-height: 1; }
.pontos small { font-size: var(--fs-lead); color: var(--color-ink-2); }
.faixa { display: inline-flex; align-items: center; gap: 6px; font-weight: 700; }
.variacao { display: inline-flex; align-items: center; gap: 4px; font-size: 14px; color: var(--color-ink-2); }
.contagem { display: flex; flex-wrap: wrap; gap: 6px 18px; margin: 0; padding: 0; list-style: none; font-size: 15px; }
.alertas { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.alerta { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.texto { flex: 1 1 220px; }
.observacao { margin: 0; }
.motivo { display: flex; gap: 6px; align-items: center; margin: 0; font-size: 14px; color: var(--color-corrected); }
.itens summary { cursor: pointer; font-weight: 700; min-height: 44px; display: flex; align-items: center; }
.tabela { width: 100%; border-collapse: collapse; font-size: 15px; }
.tabela th, .tabela td { text-align: left; padding: 8px 10px; border-bottom: 1px solid var(--color-sand); vertical-align: top; }
.tabela thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.tabela tbody th { font-weight: 400; }
.critico { font-weight: 700; color: var(--color-warning); }
.nota { display: inline-flex; align-items: center; gap: 4px; font-weight: 700; white-space: nowrap; }
.nota.bom { color: var(--color-pine-dark); }
.nota.meio { color: var(--color-warning); }
.nota.ruim { color: var(--color-critical); }
.so-leitor { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); white-space: nowrap; }
</style>
