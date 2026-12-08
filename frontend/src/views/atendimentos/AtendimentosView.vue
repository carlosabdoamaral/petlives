<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Atendimentos registrados no app e no portal, dos mais recentes aos mais antigos.">
      <template #acoes>
        <GrupoFiltros :ativos="[estado.local, estado.especie, estado.comAlertas].filter(Boolean).length">
          <FiltroSelect rotulo="Período" :opcoes="periodos" :model-value="estado.periodo" @update:model-value="(v: string) => mudar('periodo', v)" />
          <FiltroSelect rotulo="Local" :opcoes="opcoesLocal" :model-value="estado.local" @update:model-value="(v: string) => mudar('local', v)" />
          <FiltroSelect rotulo="Espécie" :opcoes="opcoesEspecie" :model-value="estado.especie" @update:model-value="(v: string) => mudar('especie', v)" />
          <label class="com-alertas">
            <input type="checkbox" :checked="estado.comAlertas" @change="(e: Event) => mudar('comAlertas', (e.target as HTMLInputElement).checked)" />
            <span>Com alertas</span>
          </label>
        </GrupoFiltros>
      </template>
    </CabecalhoPagina>

    <Cartao>
      <TabelaLeitura
        :colunas="colunas" :linhas="linhas" chave-linha="id" rotulo-tabela="Atendimentos"
        :carregando="lista.carregando && lista.itens.length === 0" :erro="lista.erro && lista.itens.length === 0 ? mensagemErro : ''" :correlation-id="lista.erro?.correlationId ?? null"
        texto-vazio="Nenhum atendimento no período." apoio-vazio="Ajuste os filtros para ver outros atendimentos." icone-vazio="stethoscope"
        :tem-mais="lista.temMais" :restantes="lista.restantes" :carregando-mais="lista.carregando && lista.itens.length > 0" :erro-mais="lista.erro && lista.itens.length > 0 ? mensagemErro : ''" :total="lista.carregado ? lista.totalCount : null"
        @repetir="recarregar" @carregar-mais="lista.carregarMais()"
      >
        <template #vazio-acao>
          <BotaoPl v-if="store.temFiltroAtivo" variante="tonal" :tamanho="44" @click="limparFiltros">Limpar filtros</BotaoPl>
        </template>
        <template #celula-animal="{ linha }"><RouterLink :to="`/animais/${linha.animal.id}`" class="link">{{ linha.animal.name }}</RouterLink></template>
        <template #celula-origem="{ linha }"><span class="origem">{{ origemCurta(linha.authorship.sourceDevice) }}</span></template>
        <template #celula-alertas="{ linha }">
          <SeloSeveridade v-if="linha.resumoAlertas" :severidade="linha.resumoAlertas.severidade" :texto="linha.resumoAlertas.texto" />
          <span v-else class="sem">Sem alertas</span>
        </template>
        <template #celula-sincronizacao="{ linha }">
          <span class="selos">
            <span v-if="linha.authorship.recordedOffline" class="selo-offline"><Icone nome="cloud-off" :tamanho="16" /><span>Registrado offline</span></span>
            <SeloCorrigida v-if="linha.corrigido" />
            <span v-if="!linha.authorship.recordedOffline && !linha.corrigido" class="sem">—</span>
          </span>
        </template>
      </TabelaLeitura>
    </Cartao>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import TabelaLeitura from '@/components/listas/TabelaLeitura.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Icone from '@/components/ui/Icone.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro } from '@/services/api'
import { AtendimentosStore, PERIODO_PADRAO_ATENDIMENTO, PERIODOS_ATENDIMENTO } from '@/stores/AtendimentosStore'
import { PESO_SEVERIDADE, type Severity } from '@/types/alerta'
import type { EncounterDto } from '@/types/atendimento'
import type { ColunaCrud, OpcaoUi } from '@/types/ui'
import { formatarDataHora } from '@/utils/formatacao'
import { nomeAutor, origemCurta } from '@/utils/rotulos'

const textoQuery = (v: unknown): string => (typeof v === 'string' ? v : Array.isArray(v) && typeof v[0] === 'string' ? v[0] : '')

/** Maior severidade entre os alertas do atendimento, com a contagem no texto ("2 alertas"). */
function resumirAlertas(e: EncounterDto): { severidade: Severity; texto: string } | null {
  const alertas = e.alerts ?? []
  if (alertas.length === 0) return null
  const maior = alertas.reduce<Severity>((m, a) => (PESO_SEVERIDADE[a.severity] > PESO_SEVERIDADE[m] ? a.severity : m), alertas[0].severity)
  const rotulo = maior === 'CRITICAL' ? 'Crítico' : maior === 'WARNING' ? 'Atenção' : 'Informativo'
  return { severidade: maior, texto: alertas.length === 1 ? `1 alerta · ${rotulo}` : `${alertas.length} alertas · ${rotulo}` }
}

/**
 * Atendimentos (telas.md §3.11): lista por cursor com filtros Período, Local, Espécie e "Com alertas"
 * (`GET /encounters`, contratos §7.1), com "Carregar mais". O nome do animal abre a ficha. Filtros na URL.
 */
@Component({ components: { RouterLink, FiltroSelect, GrupoFiltros, TabelaLeitura, BotaoPl, CabecalhoPagina, Cartao, Icone, SeloCorrigida, SeloSeveridade } })
export default class AtendimentosView extends Vue {
  readonly titulo: string = PAGINAS.atendimentos.titulo
  readonly periodos = PERIODOS_ATENDIMENTO
  readonly store = AtendimentosStore.instancia
  readonly origemCurta = origemCurta

  readonly colunas: ColunaCrud[] = [
    { chave: 'startedAt', rotulo: 'Data e hora', formatar: (v) => formatarDataHora(v as string) },
    { chave: 'animal', rotulo: 'Animal', titulo: true },
    { chave: 'animal.speciesName', rotulo: 'Espécie' },
    { chave: 'address.name', rotulo: 'Local' },
    { chave: 'autor', rotulo: 'Autor' },
    { chave: 'origem', rotulo: 'Origem' },
    { chave: 'alertas', rotulo: 'Alertas' },
    { chave: 'sincronizacao', rotulo: 'Sincronização' },
  ]

  get estado() {
    return this.store.estado
  }
  get lista() {
    return this.store.lista
  }
  get mensagemErro(): string {
    return this.lista.erro ? mensagemDeErro(this.lista.erro) : ''
  }
  get opcoesLocal(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os locais' }, ...this.estado.locais.map((l) => ({ valor: l.id, rotulo: l.name }))]
  }
  get opcoesEspecie(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todas as espécies' }, ...this.estado.especies.map((e) => ({ valor: e.id, rotulo: e.name }))]
  }
  get linhas(): Record<string, unknown>[] {
    return this.lista.itens.map((e: EncounterDto) => ({
      ...e,
      autor: nomeAutor(e.vet),
      resumoAlertas: resumirAlertas(e),
      corrigido: (e.measurements ?? []).some((m) => m.corrected),
    }))
  }

  mounted(): void {
    void this.store.iniciar(this.filtrosDaUrl())
  }

  private filtrosDaUrl() {
    const q = this.$route.query
    return { periodo: textoQuery(q.periodo), local: textoQuery(q.local), especie: textoQuery(q.especie), comAlertas: textoQuery(q.comAlertas) === 'true' }
  }

  @Watch('$route.query')
  aoMudarConsulta(): void {
    if (this.$route.name !== 'atendimentos') return
    void this.store.definirFiltros(this.filtrosDaUrl())
  }

  mudar(campo: 'periodo' | 'local' | 'especie' | 'comAlertas', valor: string | boolean): void {
    const query = { ...this.$route.query }
    if (valor === '' || valor === false || (campo === 'periodo' && valor === PERIODO_PADRAO_ATENDIMENTO)) delete query[campo]
    else query[campo] = String(valor)
    void this.$router.replace({ query }) // o watcher de $route.query aplica o filtro
  }

  limparFiltros(): void {
    void this.$router.replace({ query: {} }) // o watcher volta aos filtros padrão
  }

  recarregar(): void {
    void this.lista.carregarPrimeira()
  }
}
</script>

<style scoped>
.link { font-weight: 700; color: var(--color-ink); text-underline-offset: 3px; }
.com-alertas { display: inline-flex; align-items: center; gap: 8px; min-height: var(--touch-min); font-size: var(--fs-button); }
.com-alertas input { width: 22px; height: 22px; accent-color: var(--color-pine); }
.origem { display: inline-block; padding: 2px 10px; border-radius: var(--radius-badge-state); background: var(--color-sand); font-size: 13px; font-weight: 700; color: var(--color-ink-2); }
.selos { display: inline-flex; gap: 6px; flex-wrap: wrap; }
.sem { color: var(--color-ink-3); font-size: 14px; }
.selo-offline { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-severity); background: var(--color-offline-bg); color: var(--color-offline); font-size: 13px; font-weight: 700; white-space: nowrap; }
</style>
