<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Vacinas, partos previstos e execuções do plano alimentar.">
      <template #acoes>
        <GrupoFiltros :ativos="[estado.local, estado.especie].filter(Boolean).length">
          <FiltroSelect rotulo="Local" :opcoes="opcoesLocal" :model-value="estado.local" @update:model-value="(v: string) => mudar('local', v)" />
          <FiltroSelect rotulo="Espécie" :opcoes="opcoesEspecie" :model-value="estado.especie" @update:model-value="(v: string) => mudar('especie', v)" />
          <FiltroSelect rotulo="Período" :opcoes="opcoesPeriodo" :model-value="estado.periodo" @update:model-value="(v: string) => mudar('periodo', v)" />
        </GrupoFiltros>
      </template>
    </CabecalhoPagina>

    <Abas :abas="abas" :model-value="estado.aba" rotulo="Seções da agenda" @update:model-value="(v: string) => trocarAba(v as AbaAgenda)">
      <div class="conteudo">
        <!-- Sanitária -->
        <template v-if="estado.aba === 'sanitaria'">
          <Cartao :titulo="`Atrasadas${contagem(store.vencidas)}`">
            <TabelaLeitura
              :colunas="colunasVacina" :linhas="linhasVacina(store.vencidas.itens)" chave-linha="chave" rotulo-tabela="Vacinas atrasadas"
              :carregando="store.vencidas.carregando" :erro="mensagem(store.vencidas.erro)" :correlation-id="store.vencidas.erro?.correlationId ?? null"
              texto-vazio="Nenhuma vacina atrasada." icone-vazio="check-circle"
              :tem-mais="store.vencidas.temMais" :restantes="store.vencidas.restantes" :carregando-mais="store.vencidas.carregando && store.vencidas.itens.length > 0"
              @repetir="store.vencidas.carregarPrimeira()" @carregar-mais="store.vencidas.carregarMais()"
            >
              <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
              <template #celula-status="{ linha }"><StatusPrazo :texto="linha.status.texto" :severidade="linha.status.severidade" :apoio="linha.status.apoio" /></template>
              <template v-if="podeRegistrarVacina" #acoes-linha="{ linha }">
                <BotaoPl variante="tonal" :tamanho="40" :para="`/animais/${linha.animal.id}?aba=vacinas`" :aria-label="`Registrar vacina de ${linha.animal.name}`">Registrar vacina</BotaoPl>
              </template>
            </TabelaLeitura>
          </Cartao>
          <Cartao :titulo="`A vencer${contagem(store.aVencer)}`">
            <TabelaLeitura
              :colunas="colunasVacina" :linhas="linhasVacina(store.aVencer.itens)" chave-linha="chave" rotulo-tabela="Vacinas a vencer"
              :carregando="store.aVencer.carregando" :erro="mensagem(store.aVencer.erro)" :correlation-id="store.aVencer.erro?.correlationId ?? null"
              texto-vazio="Nenhuma vacina a vencer." icone-vazio="check-circle"
              :tem-mais="store.aVencer.temMais" :restantes="store.aVencer.restantes" :carregando-mais="store.aVencer.carregando && store.aVencer.itens.length > 0"
              @repetir="store.aVencer.carregarPrimeira()" @carregar-mais="store.aVencer.carregarMais()"
            >
              <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
              <template #celula-status="{ linha }"><StatusPrazo :texto="linha.status.texto" :severidade="linha.status.severidade" /></template>
              <template v-if="podeRegistrarVacina" #acoes-linha="{ linha }">
                <BotaoPl variante="tonal" :tamanho="40" :para="`/animais/${linha.animal.id}?aba=vacinas`" :aria-label="`Registrar vacina de ${linha.animal.name}`">Registrar vacina</BotaoPl>
              </template>
            </TabelaLeitura>
          </Cartao>
        </template>

        <!-- Reprodutiva -->
        <Cartao v-else-if="estado.aba === 'reprodutiva'" :titulo="`Partos previstos${contagem(store.partos)}`">
          <TabelaLeitura
            :colunas="colunasPartos" :linhas="linhasPartos" chave-linha="chave" rotulo-tabela="Partos previstos"
            :carregando="store.partos.carregando" :erro="mensagem(store.partos.erro)" :correlation-id="store.partos.erro?.correlationId ?? null"
            :texto-vazio="`Nenhum parto previsto nos próximos ${estado.periodo} dias.`" icone-vazio="calendar"
            :tem-mais="store.partos.temMais" :restantes="store.partos.restantes" :carregando-mais="store.partos.carregando && store.partos.itens.length > 0"
            @repetir="store.partos.carregarPrimeira()" @carregar-mais="store.partos.carregarMais()"
          >
            <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
          </TabelaLeitura>
        </Cartao>

        <!-- Plano alimentar -->
        <template v-else>
          <Cartao :titulo="`Execuções pendentes${contagem(store.pendentes)}`">
            <TabelaLeitura
              :colunas="colunasPendentes" :linhas="linhasPendentes" chave-linha="chave" rotulo-tabela="Execuções pendentes do plano alimentar"
              :carregando="store.pendentes.carregando" :erro="mensagem(store.pendentes.erro)" :correlation-id="store.pendentes.erro?.correlationId ?? null"
              texto-vazio="Nenhuma execução pendente." icone-vazio="check-circle"
              :tem-mais="store.pendentes.temMais" :restantes="store.pendentes.restantes" :carregando-mais="store.pendentes.carregando && store.pendentes.itens.length > 0"
              @repetir="store.pendentes.carregarPrimeira()" @carregar-mais="store.pendentes.carregarMais()"
            >
              <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
              <template #celula-status="{ linha }"><StatusPrazo :texto="linha.status.texto" :severidade="linha.status.severidade" /></template>
            </TabelaLeitura>
          </Cartao>

          <Cartao titulo="Aderência por animal">
            <EstadoErro v-if="estado.erroAderencia" :mensagem="mensagem(estado.erroAderencia)" :correlation-id="estado.erroAderencia.correlationId" @repetir="store.carregarAba(true)" />
            <Carregando v-else-if="estado.carregandoAderencia && !estado.aderencia" />
            <template v-else-if="estado.aderencia">
              <p class="geral"><strong>{{ formatarNumero(estado.aderencia.adherencePercent, 0) }}%</strong> de aderência nos últimos 7 dias ({{ estado.aderencia.done }} completas e {{ estado.aderencia.partial }} parciais de {{ estado.aderencia.expected }} execuções previstas)</p>
              <TabelaLeitura
                :colunas="colunasAderencia" :linhas="linhasAderencia" chave-linha="chave" rotulo-tabela="Aderência por animal"
                texto-vazio="Sem execuções previstas no período." icone-vazio="calendar"
              >
                <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
                <template #celula-percentual="{ linha }"><span class="percentual">{{ formatarNumero(linha.adherencePercent, 0) }}% de aderência</span></template>
              </TabelaLeitura>
            </template>
          </Cartao>
        </template>
      </div>
    </Abas>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import StatusPrazo from '@/components/agenda/StatusPrazo.vue'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import TabelaLeitura from '@/components/listas/TabelaLeitura.vue'
import Abas from '@/components/ui/Abas.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import Cartao from '@/components/ui/Cartao.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro, type ProblemaApi } from '@/services/api'
import { AgendaStore, abaValida, PERIODOS, type AbaAgenda } from '@/stores/AgendaStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { ExpectedBirthItem, PendingExecutionItem, VaccineAgendaItem } from '@/types/agenda'
import type { AbaUi, ColunaCrud, OpcaoUi } from '@/types/ui'
import { statusExecucao, statusVacina } from '@/utils/agenda'
import { formatarData, formatarDataHoraCurta, formatarHora, formatarNumero } from '@/utils/formatacao'

const ABAS: AbaUi[] = [
  { chave: 'sanitaria', rotulo: 'Sanitária' },
  { chave: 'reprodutiva', rotulo: 'Reprodutiva' },
  { chave: 'alimentar', rotulo: 'Plano alimentar' },
]

const textoQuery = (v: unknown): string => (typeof v === 'string' ? v : Array.isArray(v) && typeof v[0] === 'string' ? v[0] : '')

/**
 * Agenda (telas.md §3.12): sanitária (vacinas atrasadas e a vencer), reprodutiva (partos previstos) e plano alimentar
 * (execuções pendentes e aderência). Aba e filtros ficam na URL (`?aba=&local=&especie=&periodo=`).
 * Dados: V4, Q3, F8 e F7 (contratos §7.4 a §7.6), via `AgendaStore`.
 */
@Component({ components: { RouterLink, StatusPrazo, FiltroSelect, GrupoFiltros, TabelaLeitura, Abas, BotaoPl, CabecalhoPagina, Carregando, Cartao, EstadoErro } })
export default class AgendaView extends Vue {
  readonly titulo: string = PAGINAS.agenda.titulo
  readonly abas = ABAS
  readonly store = AgendaStore.instancia
  readonly sessao = SessaoStore.instancia
  readonly formatarNumero = formatarNumero

  readonly colunasVacina: ColunaCrud[] = [
    { chave: 'animal', rotulo: 'Animal', titulo: true },
    { chave: 'vacina', rotulo: 'Vacina · dose' },
    { chave: 'dueDate', rotulo: 'Data prevista', formatar: (v) => formatarData(v as string) },
    { chave: 'status', rotulo: 'Situação' },
    { chave: 'address.name', rotulo: 'Local' },
  ]
  readonly colunasPartos: ColunaCrud[] = [
    { chave: 'animal', rotulo: 'Animal', titulo: true },
    { chave: 'situacao', rotulo: 'Gestação' },
    { chave: 'expectedBirthDate', rotulo: 'Data prevista', formatar: (v) => formatarData(v as string) },
    { chave: 'address.name', rotulo: 'Local' },
  ]
  readonly colunasPendentes: ColunaCrud[] = [
    { chave: 'animal', rotulo: 'Animal', titulo: true },
    { chave: 'item', rotulo: 'Item · horário' },
    { chave: 'status', rotulo: 'Situação' },
  ]
  readonly colunasAderencia: ColunaCrud[] = [
    { chave: 'animal', rotulo: 'Animal', titulo: true },
    { chave: 'expected', rotulo: 'Previstas', formatar: (v) => formatarNumero(v as number, 0) },
    { chave: 'executed', rotulo: 'Executadas', formatar: (v) => formatarNumero(v as number, 0) },
    { chave: 'percentual', rotulo: 'Aderência' },
  ]

  get estado() {
    return this.store.estado
  }
  get opcoesLocal(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os locais' }, ...this.estado.locais.map((l) => ({ valor: l.id, rotulo: l.name }))]
  }
  get opcoesEspecie(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todas as espécies' }, ...this.estado.especies.map((e) => ({ valor: e.id, rotulo: e.name }))]
  }
  get opcoesPeriodo(): OpcaoUi[] {
    return PERIODOS[this.estado.aba].opcoes
  }
  get podeRegistrarVacina(): boolean {
    return this.sessao.pode('vacina.registrar')
  }
  get linhasPartos(): Record<string, unknown>[] {
    return this.store.partos.itens.map((p: ExpectedBirthItem) => ({ ...p, chave: p.sourceEventId, situacao: `${p.animal.speciesName} · dia ${p.gestationDay} de ${p.gestationLengthDays}` }))
  }
  get linhasPendentes(): Record<string, unknown>[] {
    const comData = this.estado.periodo === '7d'
    return this.store.pendentes.itens.map((e: PendingExecutionItem) => ({
      ...e,
      chave: `${e.planItemId}-${e.scheduledAt}`,
      item: `${e.food.name} · ${comData ? formatarDataHoraCurta(e.scheduledAt) : formatarHora(e.scheduledAt)}`,
      status: statusExecucao(e),
    }))
  }
  get linhasAderencia(): Record<string, unknown>[] {
    return this.store.aderenciaPorAnimal.map((a) => ({ ...a, chave: a.animal.id }))
  }

  linhasVacina(itens: VaccineAgendaItem[]): Record<string, unknown>[] {
    return itens.map((v) => ({ ...v, chave: `${v.animal.id}-${v.vaccine.id}-${v.dueDate}`, vacina: `${v.vaccine.name} · ${v.doseLabel}`, status: statusVacina(v) }))
  }
  /** " (3)" depois do título quando há total carregado. */
  contagem(p: { carregado: boolean; totalCount: number }): string {
    return p.carregado ? ` (${p.totalCount})` : ''
  }
  mensagem(e: ProblemaApi | null): string {
    return e ? mensagemDeErro(e) : ''
  }

  mounted(): void {
    const q = this.$route.query
    const aba = abaValida(q.aba)
    void this.store.iniciar(aba, textoQuery(q.local), textoQuery(q.especie), textoQuery(q.periodo))
  }

  @Watch('$route.query')
  aoMudarConsulta(): void {
    if (this.$route.name !== 'agenda') return
    const q = this.$route.query
    const aba = abaValida(q.aba)
    if (aba !== this.estado.aba) {
      void this.store.definirAba(aba)
      return
    }
    const periodo = textoQuery(q.periodo) || PERIODOS[aba].padrao
    void this.store.definirFiltros({ local: textoQuery(q.local), especie: textoQuery(q.especie), periodo })
  }

  trocarAba(aba: AbaAgenda): void {
    const { periodo: _periodo, ...resto } = this.$route.query
    void this.$router.replace({ query: { ...resto, aba } }) // o watcher de $route.query aplica a aba
  }

  mudar(campo: 'local' | 'especie' | 'periodo', valor: string): void {
    const query = { ...this.$route.query }
    if (valor && !(campo === 'periodo' && valor === PERIODOS[this.estado.aba].padrao)) query[campo] = valor
    else delete query[campo]
    void this.$router.replace({ query }) // o watcher de $route.query aplica o filtro
  }
}
</script>

<style scoped>
.conteudo { display: flex; flex-direction: column; gap: var(--page-gap); padding-top: var(--space-4); }
.link { font-weight: 700; color: var(--color-ink); text-underline-offset: 3px; }
.geral { font-size: var(--fs-lead); margin-bottom: 12px; }
.percentual { font-weight: 700; font-variant-numeric: tabular-nums; }
</style>
