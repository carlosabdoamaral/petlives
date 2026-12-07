<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :subtitulo="subtitulo">
      <template #acoes>
        <GrupoFiltros :ativos="[estado.local, estado.especie].filter(Boolean).length">
          <FiltroSelect rotulo="Local" :opcoes="opcoesLocal" :model-value="estado.local" @update:model-value="(v: string) => mudarFiltro('local', v)" />
          <FiltroSelect rotulo="Espécie" :opcoes="opcoesEspecie" :model-value="estado.especie" @update:model-value="(v: string) => mudarFiltro('especie', v)" />
        </GrupoFiltros>
      </template>
    </CabecalhoPagina>

    <EstadoErro v-if="estado.erroPainel && !estado.painel" :mensagem="mensagemPainel" :correlation-id="estado.erroPainel.correlationId" @repetir="recarregarPainel" />
    <Carregando v-else-if="!estado.painel" variante="cartao" :quantidade="3" />
    <div v-else class="grade-3 resumo">
      <CartaoResumo rotulo="Animais ativos" icone="paw" :valor="formatarNumero(estado.painel.animals.activeTotal)" :apoio="apoioAnimais" />
      <CartaoResumo rotulo="Atendimentos da semana" icone="stethoscope" :valor="formatarNumero(estado.painel.encounters.week)" :apoio="`${formatarNumero(estado.painel.encounters.today)} hoje`" />
      <CartaoResumo rotulo="Alertas abertos" icone="alert-circle" :valor="formatarNumero(estado.painel.alerts.activeTotal)" :apoio="resumoSeveridades(estado.painel.alerts)" />
    </div>

    <FaixaAviso v-if="mostrarFaixaConflitos" tom="atencao">
      {{ textoConflitos }}
      <template #acao><BotaoPl variante="escura" :tamanho="44" para="/sincronizacao">Revisar</BotaoPl></template>
    </FaixaAviso>

    <Cartao titulo="Central de alertas" class="central">
      <template #acoes>
        <ControleSegmentado :opcoes="abas" :model-value="estado.aba" rotulo="Situação dos alertas" modo="abas" controla="painel-alertas" :compacto="true" @update:model-value="(v: string) => mudarAba(v as AbaAlertas)" />
      </template>

      <div id="painel-alertas" role="tabpanel" :aria-label="`Alertas: ${rotuloAba}`">
      <EstadoErro v-if="alertas.erro && alertas.itens.length === 0" :mensagem="mensagemAlertas" :correlation-id="alertas.erro.correlationId" @repetir="recarregarAlertas" />
      <Carregando v-else-if="alertas.carregando && !alertas.carregado" />
      <EstadoVazio v-else-if="alertas.vazio" :titulo="textoVazioAlertas" icone="check-circle" />
      <ul v-else class="lista-alertas" :aria-label="`Alertas: ${rotuloAba}`" :aria-busy="alertas.carregando ? 'true' : undefined">
        <LinhaAlerta
          v-for="a in alertas.itens"
          :key="a.id"
          :alerta="a"
          :pode-tratar="podeTratar"
          :ocupado="estado.emAcao.includes(a.id)"
          @reconhecer="reconhecer(a)"
          @resolver="(nota: string) => resolver(a, nota)"
          @descartar="abrirDescarte(a)"
        />
      </ul>
      <ListaCarregarMais :tem-mais="alertas.temMais" :restantes="alertas.restantes" :carregando="alertas.carregando" :erro="alertas.itens.length > 0 && alertas.erro ? mensagemAlertas : ''" :contagem="true" @carregar="alertas.carregarMais()" />
      </div>

      <p class="rodape-alertas">Alertas são sinalizações de apoio; a conduta é do veterinário. Descartar exige motivo e fica na auditoria.</p>
    </Cartao>

    <div v-if="!estado.painel && !estado.erroPainel" class="grade-3 inferior" aria-hidden="true">
      <Carregando variante="cartao" :quantidade="3" />
      <Carregando variante="cartao" :quantidade="3" />
      <Carregando variante="cartao" :quantidade="3" />
    </div>
    <div v-if="estado.painel" class="grade-3 inferior">
      <Cartao titulo="Agenda sanitária">
        <EstadoVazio v-if="estado.painel.sanitaryAgenda.length === 0" titulo="Nenhuma vacina atrasada ou a vencer em 30 dias." icone="calendar" />
        <ul v-else class="itens">
          <li v-for="v in estado.painel.sanitaryAgenda" :key="`${v.animal.id}-${v.vaccine.id}-${v.dueDate}`" class="item">
            <div class="item-texto">
              <RouterLink :to="`/animais/${v.animal.id}`" class="item-nome">{{ v.animal.name }}</RouterLink>
              <span class="item-apoio">{{ v.vaccine.name }} · {{ v.doseLabel }}</span>
            </div>
            <StatusPrazo :texto="statusVacina(v).texto" :severidade="statusVacina(v).severidade" :apoio="statusVacina(v).apoio" />
          </li>
        </ul>
        <BotaoPl variante="texto" :tamanho="44" para="/agenda?aba=sanitaria">Ver agenda</BotaoPl>
      </Cartao>

      <Cartao titulo="Partos previstos">
        <EstadoVazio v-if="estado.painel.expectedBirths.length === 0" titulo="Nenhum parto previsto nos próximos 60 dias." icone="calendar" />
        <ul v-else class="itens">
          <li v-for="p in estado.painel.expectedBirths" :key="p.sourceEventId" class="item">
            <div class="item-texto">
              <RouterLink :to="`/animais/${p.animal.id}`" class="item-nome">{{ p.animal.name }}</RouterLink>
              <span class="item-apoio">{{ p.animal.speciesName }} · dia {{ p.gestationDay }} de {{ p.gestationLengthDays }}</span>
            </div>
            <span class="item-data">{{ formatarDataCurta(p.expectedBirthDate) }}</span>
          </li>
        </ul>
        <BotaoPl variante="texto" :tamanho="44" para="/agenda?aba=reprodutiva">Ver agenda</BotaoPl>
      </Cartao>

      <Cartao titulo="Plano alimentar">
        <div class="aderencia">
          <span class="aderencia-valor">{{ aderencia }}</span>
          <span class="aderencia-texto">aderência nos últimos 7 dias</span>
        </div>
        <p class="pendentes">{{ textoPendentes }}</p>
        <ul v-if="estado.painel.feeding.pendingToday.length > 0" class="itens">
          <li v-for="e in estado.painel.feeding.pendingToday" :key="`${e.planItemId}-${e.scheduledAt}`" class="item">
            <div class="item-texto">
              <RouterLink :to="`/animais/${e.animal.id}`" class="item-nome">{{ e.animal.name }}</RouterLink>
              <span class="item-apoio">{{ e.food.name }} · {{ formatarHora(e.scheduledAt) }}</span>
            </div>
            <StatusPrazo :texto="statusExecucao(e).texto" :severidade="statusExecucao(e).severidade" />
          </li>
        </ul>
        <BotaoPl variante="texto" :tamanho="44" para="/agenda?aba=alimentar">Ver agenda</BotaoPl>
      </Cartao>
    </div>

    <ModalDescartarAlerta v-if="alertaEmDescarte" :alerta="alertaEmDescarte" :motivos="estado.motivos" :salvando="descartando" :erro="erroDescarte" @confirmar="confirmarDescarte" @fechar="fecharDescarte" />
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import StatusPrazo from '@/components/agenda/StatusPrazo.vue'
import LinhaAlerta from '@/components/alertas/LinhaAlerta.vue'
import ModalDescartarAlerta from '@/components/alertas/ModalDescartarAlerta.vue'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import Cartao from '@/components/ui/Cartao.vue'
import CartaoResumo from '@/components/ui/CartaoResumo.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro } from '@/services/api'
import { LayoutStore } from '@/stores/LayoutStore'
import { PainelStore } from '@/stores/PainelStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AbaAlertas, AlertDto, DadosDescarte } from '@/types/alertaDto'
import type { OpcaoUi } from '@/types/ui'
import { statusExecucao, statusVacina } from '@/utils/agenda'
import { formatarDataCurta, formatarDataExtensa, formatarHora, formatarNumero, hoje } from '@/utils/formatacao'
import { resumoSeveridades } from '@/utils/rotulos'

const ABAS: OpcaoUi[] = [
  { valor: 'ACTIVE', rotulo: 'Em andamento' },
  { valor: 'DISMISSED', rotulo: 'Descartados' },
  { valor: 'RESOLVED', rotulo: 'Resolvidos' },
]
const VAZIO_POR_ABA: Record<AbaAlertas, string> = {
  ACTIVE: 'Nenhum alerta em andamento.',
  DISMISSED: 'Nenhum alerta descartado.',
  RESOLVED: 'Nenhum alerta resolvido.',
}

const textoQuery = (v: unknown): string => (typeof v === 'string' ? v : Array.isArray(v) && typeof v[0] === 'string' ? v[0] : '')

/**
 * Painel "Hoje" (2A) e Descartar alerta (2B), telas.md §3.4 e §3.5. Dados: `GET /dashboard/today` e `GET /alerts`
 * (contratos §8.1 e §8.2), via `PainelStore`. Local e Espécie ficam na URL (`?local=&especie=`).
 */
@Component({
  components: {
    RouterLink, StatusPrazo, LinhaAlerta, ModalDescartarAlerta, FiltroSelect, GrupoFiltros, BotaoPl, CabecalhoPagina, Carregando, Cartao, CartaoResumo,
    ControleSegmentado, EstadoErro, EstadoVazio, FaixaAviso, ListaCarregarMais,
  },
})
export default class PainelView extends Vue {
  readonly titulo: string = PAGINAS.painel.titulo
  readonly abas = ABAS
  readonly store = PainelStore.instancia
  readonly sessao = SessaoStore.instancia
  readonly layout = LayoutStore.instancia

  alertaEmDescarte: AlertDto | null = null
  descartando = false
  erroDescarte = ''

  // Expostos ao template.
  readonly formatarNumero = formatarNumero
  readonly formatarDataCurta = formatarDataCurta
  readonly formatarHora = formatarHora
  readonly resumoSeveridades = resumoSeveridades
  readonly statusVacina = statusVacina
  readonly statusExecucao = statusExecucao

  get estado() {
    return this.store.estado
  }
  get alertas() {
    return this.store.alertas
  }
  get podeTratar(): boolean {
    return this.sessao.pode('alerta.tratar')
  }

  get subtitulo(): string {
    const p = this.estado.painel
    const data = formatarDataExtensa(p?.date ?? hoje())
    if (!p) return data
    return p.lastSyncAt ? `${data} · sincronizado às ${formatarHora(p.lastSyncAt)}` : `${data} · sem sincronização recebida`
  }
  get opcoesLocal(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os locais' }, ...this.estado.locais.map((l) => ({ valor: l.id, rotulo: l.name }))]
  }
  get opcoesEspecie(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todas as espécies' }, ...this.estado.especies.map((e) => ({ valor: e.id, rotulo: e.name }))]
  }
  get mensagemPainel(): string {
    return this.estado.erroPainel ? mensagemDeErro(this.estado.erroPainel) : ''
  }
  get mensagemAlertas(): string {
    return this.alertas.erro ? mensagemDeErro(this.alertas.erro) : ''
  }
  get apoioAnimais(): string {
    const p = this.estado.painel
    if (!p) return ''
    return [...p.animals.bySpecies]
      .sort((a, b) => b.count - a.count)
      .slice(0, 3)
      .map((s) => `${formatarNumero(s.count)} ${s.namePlural.toLowerCase()}`)
      .join(' · ')
  }
  get mostrarFaixaConflitos(): boolean {
    return !!this.estado.painel && this.estado.painel.syncConflicts.open > 0 && this.sessao.pode('sincronizacao.ver')
  }
  get textoConflitos(): string {
    const n = this.estado.painel?.syncConflicts.open ?? 0
    return n === 1 ? '1 item em conflito de sincronização exige revisão' : `${n} itens em conflito de sincronização exigem revisão`
  }
  get rotuloAba(): string {
    return ABAS.find((a) => a.valor === this.estado.aba)?.rotulo ?? ''
  }
  get textoVazioAlertas(): string {
    return VAZIO_POR_ABA[this.estado.aba]
  }
  get aderencia(): string {
    const v = this.estado.painel?.feeding.adherence7dPercent
    return v === null || v === undefined ? '—' : `${formatarNumero(v, 0)}%`
  }
  get textoPendentes(): string {
    const n = this.estado.painel?.feeding.pendingTodayCount ?? 0
    if (n === 0) return 'Nenhuma execução pendente hoje'
    return n === 1 ? '1 execução pendente hoje' : `${n} execuções pendentes hoje`
  }

  mounted(): void {
    void this.store.iniciar(textoQuery(this.$route.query.local), textoQuery(this.$route.query.especie))
  }

  /** Voltar/avançar no histórico ou link externo com outros filtros. */
  @Watch('$route.query')
  aoMudarConsulta(): void {
    if (this.$route.name !== 'painel') return
    void this.store.definirFiltros(textoQuery(this.$route.query.local), textoQuery(this.$route.query.especie))
  }

  mudarFiltro(campo: 'local' | 'especie', valor: string): void {
    const query = { ...this.$route.query }
    if (valor) query[campo] = valor
    else delete query[campo]
    void this.$router.replace({ query })
    void this.store.definirFiltros(campo === 'local' ? valor : this.estado.local, campo === 'especie' ? valor : this.estado.especie)
  }

  mudarAba(aba: AbaAlertas): void {
    void this.store.definirAba(aba)
  }
  recarregarPainel(): void {
    void this.store.carregarPainel()
  }
  recarregarAlertas(): void {
    void this.store.carregarAlertas()
  }

  reconhecer(a: AlertDto): void {
    void this.store.reconhecer(a)
  }
  resolver(a: AlertDto, nota: string): void {
    void this.store.resolver(a, nota)
  }

  async abrirDescarte(a: AlertDto): Promise<void> {
    this.erroDescarte = ''
    if (!(await this.store.garantirMotivos())) {
      this.layout.mostrarAviso('Não foi possível carregar os motivos de descarte. Tente de novo.')
      return
    }
    this.alertaEmDescarte = a
  }
  fecharDescarte(): void {
    if (this.descartando) return
    this.alertaEmDescarte = null
    this.erroDescarte = ''
  }
  async confirmarDescarte(dados: DadosDescarte): Promise<void> {
    const alerta = this.alertaEmDescarte
    if (!alerta) return
    this.descartando = true
    this.erroDescarte = ''
    const r = await this.store.descartar(alerta, dados)
    this.descartando = false
    if (r.ok || r.recarregado) {
      this.alertaEmDescarte = null
      return
    }
    this.erroDescarte = r.mensagem
  }
}
</script>

<style scoped>
.resumo { align-items: stretch; }
.central { container-type: inline-size; }
.lista-alertas { list-style: none; margin: 0; padding: 0; }
.rodape-alertas { margin-top: 16px; font-size: var(--fs-small); color: var(--color-ink-3); }
.inferior { align-items: stretch; }
.itens { list-style: none; margin: 0 0 8px; padding: 0; }
.item { display: flex; justify-content: space-between; align-items: flex-start; gap: 12px; padding: 12px 0; border-bottom: 1px solid var(--color-line); }
.item:last-child { border-bottom: 0; }
.item-texto { display: flex; flex-direction: column; min-width: 0; }
.item-nome { font-size: 16px; font-weight: 700; color: var(--color-ink); text-underline-offset: 3px; }
.item-apoio { font-size: var(--fs-small); color: var(--color-ink-3); }
.item-data { font-size: 14px; font-weight: 700; font-variant-numeric: tabular-nums; white-space: nowrap; }
.aderencia { display: flex; align-items: center; gap: 16px; margin: 4px 0 12px; }
.aderencia-valor { font-family: var(--font-display); font-weight: var(--display-weight); letter-spacing: var(--display-tracking); font-size: var(--fs-value-xl); line-height: 1; font-variant-numeric: tabular-nums; }
.aderencia-texto { font-size: 15px; color: var(--color-ink-2); }
.pendentes { font-size: 14px; font-weight: 700; margin-bottom: 4px; }
</style>
