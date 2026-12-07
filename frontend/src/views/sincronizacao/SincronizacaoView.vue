<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :subtitulo="subtitulo" />

    <IndicadorSincronizacao v-if="abertos.carregado" :estado="store.totalAbertos > 0 ? 'conflito' : 'sincronizado'" :quantidade="store.totalAbertos" />

    <div class="barra">
      <ControleSegmentado :opcoes="abas" :model-value="estado.aba" rotulo="Situação dos conflitos" modo="abas" controla="painel-conflitos" :compacto="true" @update:model-value="(v: string) => mudarAba(v as EstadoConflito)" />
      <GrupoFiltros class="filtros" :ativos="[estado.entidade, estado.local, estado.dispositivo].filter(Boolean).length">
        <FiltroSelect rotulo="Entidade" :opcoes="opcoesEntidade" :model-value="estado.entidade" @update:model-value="(v: string) => store.definirFiltros({ entidade: v })" />
        <FiltroSelect rotulo="Local" :opcoes="opcoesLocal" :model-value="estado.local" @update:model-value="(v: string) => store.definirFiltros({ local: v })" />
        <FiltroSelect rotulo="Dispositivo" :opcoes="opcoesDispositivo" :model-value="estado.dispositivo" @update:model-value="(v: string) => store.definirFiltros({ dispositivo: v })" />
      </GrupoFiltros>
    </div>

    <div id="painel-conflitos" class="painel-aba" role="tabpanel" :aria-label="estado.aba === 'OPEN' ? 'Conflitos em aberto' : 'Conflitos resolvidos'">
    <EstadoErro v-if="paginador.erro && paginador.itens.length === 0" :mensagem="mensagemErro" :correlation-id="paginador.erro.correlationId" @repetir="store.carregar()" />
    <Carregando v-else-if="paginador.carregando && !paginador.carregado" />
    <Cartao v-else-if="paginador.vazio">
      <EstadoVazio
        :titulo="estado.aba === 'OPEN' ? 'Nenhum conflito em aberto. Tudo sincronizado.' : 'Nenhum conflito resolvido.'"
        :icone="estado.aba === 'OPEN' ? 'check-circle' : 'history'"
      />
    </Cartao>

    <div v-else class="layout" :class="{ 'detalhe-aberto': detalheAberto }">
      <section class="lista" aria-label="Conflitos">
        <ul>
          <li v-for="g in grupos" :key="g.chave">
            <button type="button" class="item" :class="{ ativo: g.chave === estado.selecionado }" :aria-current="g.chave === estado.selecionado ? 'true' : undefined" @click="abrir(g.chave)">
              <span class="item-topo">
                <SeloEstadoAlerta v-if="estado.aba === 'RESOLVED'" estado="RESOLVED" />
                <SeloSeveridade v-else severidade="WARNING" texto="Conflito" />
              </span>
              <span class="item-titulo">{{ g.entityLabel }}</span>
              <span class="item-apoio">{{ g.conflitos.length === 1 ? '1 campo divergente' : `${g.conflitos.length} campos divergentes` }}</span>
              <span class="item-apoio">{{ rotuloOrigem(g.sourceDevice) }} · {{ nomeAutor(g.clientAuthor) }} · {{ formatarDataHoraCurta(g.detectedAt) }}</span>
            </button>
          </li>
        </ul>
        <ListaCarregarMais :tem-mais="paginador.temMais" :restantes="paginador.restantes" :carregando="paginador.carregando" :erro="paginador.itens.length > 0 && paginador.erro ? mensagemErro : ''" :contagem="true" @carregar="store.carregarMais()" />
      </section>

      <section v-if="grupo" class="detalhe" :aria-label="`Detalhe do conflito: ${grupo.entityLabel}`">
        <BotaoPl class="voltar" variante="texto" :tamanho="44" icone="chevron-left" @click="voltar">Voltar</BotaoPl>
        <header class="detalhe-topo">
          <h2>{{ grupo.entityLabel }}</h2>
          <p class="apoio">Detectado em {{ formatarDataHora(grupo.detectedAt) }} · {{ rotuloOrigem(grupo.sourceDevice) }} · {{ nomeAutor(grupo.clientAuthor) }}</p>
        </header>

        <article v-for="c in grupo.conflitos" :key="c.id" class="campo" :aria-label="tituloCampo(c)">
          <header class="campo-topo">
            <h3>{{ tituloCampo(c) }}</h3>
            <span class="tipo"><Icone :nome="c.kind === 'DIVERGENT_CORRECTION' ? 'history' : 'alert-triangle'" :tamanho="16" /><span>{{ rotuloTipo(c.kind) }}</span></span>
          </header>

          <!-- Comparação lado a lado (campos de cadastro e edição de registro excluído) -->
          <table v-if="c.kind !== 'DIVERGENT_CORRECTION'" class="comparacao">
            <caption class="sr-only">Servidor e dispositivo: {{ tituloCampo(c) }}</caption>
            <thead>
              <tr><th scope="col"><span class="sr-only">Item</span></th><th scope="col">Servidor</th><th scope="col">Dispositivo</th></tr>
            </thead>
            <tbody>
              <tr><th scope="row">Valor</th><td class="valor">{{ valorServidor(c) }}</td><td class="valor">{{ valorDispositivo(c) }}</td></tr>
              <tr><th scope="row">Autor</th><td>{{ nomeAutor(c.serverAuthor) }}</td><td>{{ nomeAutor(c.clientAuthor) }}</td></tr>
              <tr><th scope="row">Origem</th><td>Servidor</td><td>{{ rotuloOrigem(c.sourceDevice) }}</td></tr>
            </tbody>
          </table>

          <!-- Em aberto: escolha por cartão clicável -->
          <fieldset v-if="estado.aba === 'OPEN' && c.kind !== 'DIVERGENT_CORRECTION'" class="escolha" :disabled="!podeResolver || estado.resolvendo">
            <legend class="sr-only">Valor a manter em {{ tituloCampo(c) }}</legend>
            <label v-for="o in opcoesEscolha(c)" :key="o.resolution" class="opcao" :class="{ marcada: escolhido(c.id, o.resolution) }">
              <input type="radio" :name="`escolha-${c.id}`" :value="o.resolution" :checked="escolhido(c.id, o.resolution)" @change="escolher(c.id, { resolution: o.resolution })" />
              <span class="opcao-texto">{{ o.rotulo }}</span>
              <span v-if="escolhido(c.id, o.resolution)" class="selecionado"><Icone nome="check-circle" :tamanho="20" /><span>Selecionado</span></span>
            </label>
          </fieldset>

          <!-- Correções divergentes: escolha entre as versões concorrentes -->
          <fieldset v-else-if="estado.aba === 'OPEN'" class="escolha" :disabled="!podeResolver || estado.resolvendo">
            <legend class="sr-only">Versão a manter em {{ tituloCampo(c) }}</legend>
            <label v-for="v in c.competingVersions ?? []" :key="v.id" class="opcao" :class="{ marcada: versaoEscolhida(c.id, v.id) }">
              <input type="radio" :name="`escolha-${c.id}`" :value="v.id" :checked="versaoEscolhida(c.id, v.id)" @change="escolher(c.id, { resolution: 'CHOOSE_VERSION', chosenVersionId: v.id })" />
              <span class="opcao-texto">
                <strong>{{ nomeAutor(v.author) }}</strong> · {{ formatarDataHoraCurta(v.recordedAt) }}
                <span v-if="v.correctionReason" class="versao-motivo">Motivo da correção: {{ v.correctionReason }}</span>
                <span class="versao-dados">{{ resumoDados(v.data) }}</span>
              </span>
              <span v-if="versaoEscolhida(c.id, v.id)" class="selecionado"><Icone nome="check-circle" :tamanho="20" /><span>Selecionado</span></span>
            </label>
            <p v-if="!c.competingVersions || c.competingVersions.length === 0" class="apoio">Este conflito não trouxe versões para comparar. Atualize a lista.</p>
          </fieldset>

          <!-- Resolvido: somente leitura -->
          <p v-if="estado.aba === 'RESOLVED'" class="resolucao">
            <Icone nome="check-circle" :tamanho="20" />
            <span><strong>{{ textoResolucao(c) }}</strong><br />{{ c.resolvedBy ? `Resolvido por ${nomeAutor(c.resolvedBy)}` : 'Resolvido' }} em {{ formatarDataHora(c.resolvedAt) }}</span>
          </p>
        </article>

        <template v-if="estado.aba === 'OPEN'">
          <p v-if="estado.erro" class="falha" role="alert">
            <Icone nome="alert-triangle" :tamanho="20" />
            <span>{{ estado.erro }}</span>
            <BotaoPl variante="escura" :tamanho="40" @click="store.atualizar()">Atualizar</BotaoPl>
          </p>
          <p class="nota">O valor não escolhido fica preservado no histórico e na auditoria.</p>
          <div class="acoes">
            <BotaoPl v-if="podeResolver" variante="primaria" :tamanho="48" :desabilitado="!completo" :carregando="estado.resolvendo" @click="resolver">Resolver conflito</BotaoPl>
            <BotaoPl variante="texto" :tamanho="48" :desabilitado="estado.resolvendo" @click="resolverDepois">Resolver depois</BotaoPl>
          </div>
        </template>
      </section>
    </div>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import Cartao from '@/components/ui/Cartao.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import Icone from '@/components/ui/Icone.vue'
import IndicadorSincronizacao from '@/components/ui/IndicadorSincronizacao.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import SeloEstadoAlerta from '@/components/ui/SeloEstadoAlerta.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro } from '@/services/api'
import { ConflitosStore } from '@/stores/ConflitosStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { EscolhaConflito, EstadoConflito, ResolucaoConflito, SyncConflictDto, TipoConflito } from '@/types/conflito'
import type { OpcaoUi } from '@/types/ui'
import { formatarDataHora, formatarDataHoraCurta } from '@/utils/formatacao'
import { ENTIDADES_FILTRO, formatarValor, nomeAutor, ORIGENS, rotuloEntidade, rotuloOrigem } from '@/utils/rotulos'

const TIPOS: Record<TipoConflito, string> = {
  FIELD: 'Campo divergente',
  EDIT_AFTER_DELETE: 'Edição de registro excluído',
  DIVERGENT_CORRECTION: 'Correções divergentes',
}

/**
 * Central de conflitos de sincronização (telas.md §3.13, contratos §8.3). Lista de registros em conflito à esquerda
 * (agrupados por registro: "2 campos divergentes") e comparação servidor × dispositivo à direita, com escolha por
 * cartão clicável (selecionado = borda + ícone + texto "Selecionado"). "Resolver conflito" envia um S3 por campo.
 * Abaixo de 1200 px (--bp-medium) a lista ocupa a tela e o detalhe abre em seguida, com "Voltar".
 */
@Component({
  components: {
    FiltroSelect, GrupoFiltros, BotaoPl, CabecalhoPagina, Carregando, Cartao, ControleSegmentado, EstadoErro, EstadoVazio, Icone,
    IndicadorSincronizacao, ListaCarregarMais, SeloEstadoAlerta, SeloSeveridade,
  },
})
export default class SincronizacaoView extends Vue {
  readonly titulo: string = PAGINAS.sincronizacao.titulo
  readonly store = ConflitosStore.instancia
  readonly sessao = SessaoStore.instancia
  readonly nomeAutor = nomeAutor
  readonly rotuloOrigem = rotuloOrigem
  readonly formatarDataHora = formatarDataHora
  readonly formatarDataHoraCurta = formatarDataHoraCurta

  /** Só em telas estreitas: true mostra o detalhe no lugar da lista. */
  detalheAberto = false

  get estado() {
    return this.store.estado
  }
  get abertos() {
    return this.store.abertos
  }
  get paginador() {
    return this.store.paginador
  }
  get grupos() {
    return this.store.grupos
  }
  get grupo() {
    return this.store.grupoSelecionado
  }
  get completo(): boolean {
    return this.store.grupoCompleto(this.grupo)
  }
  get podeResolver(): boolean {
    return this.sessao.pode('sincronizacao.resolver')
  }
  get mensagemErro(): string {
    return this.paginador.erro ? mensagemDeErro(this.paginador.erro) : ''
  }
  get subtitulo(): string {
    const n = this.store.totalAbertos
    if (n === 0) return 'Nenhum conflito aguardando revisão.'
    return n === 1 ? '1 conflito aguardando revisão' : `${n} conflitos aguardando revisão`
  }
  get abas(): OpcaoUi[] {
    return [{ valor: 'OPEN', rotulo: `Em aberto (${this.store.totalAbertos})` }, { valor: 'RESOLVED', rotulo: 'Resolvidos' }]
  }
  get opcoesEntidade(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todas as entidades' }, ...ENTIDADES_FILTRO.map((e) => ({ valor: e, rotulo: rotuloEntidade(e) }))]
  }
  get opcoesLocal(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os locais' }, ...this.estado.locais.map((l) => ({ valor: l.id, rotulo: l.name }))]
  }
  get opcoesDispositivo(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os dispositivos' }, ...ORIGENS.map((d) => ({ valor: d, rotulo: rotuloOrigem(d) }))]
  }

  mounted(): void {
    void this.store.iniciar()
  }

  mudarAba(aba: EstadoConflito): void {
    this.detalheAberto = false
    void this.store.definirAba(aba)
  }
  abrir(chave: string): void {
    this.store.selecionar(chave)
    this.detalheAberto = true
  }
  voltar(): void {
    this.detalheAberto = false
  }
  resolverDepois(): void {
    this.detalheAberto = false
  }
  async resolver(): Promise<void> {
    const g = this.grupo
    if (!g) return
    const ok = await this.store.resolverGrupo(g)
    if (ok) this.detalheAberto = false
  }

  escolher(conflitoId: string, e: EscolhaConflito): void {
    this.store.escolher(conflitoId, e)
  }
  escolhido(conflitoId: string, r: ResolucaoConflito): boolean {
    return this.estado.escolhas[conflitoId]?.resolution === r
  }
  versaoEscolhida(conflitoId: string, versaoId: string): boolean {
    const e = this.estado.escolhas[conflitoId]
    return e?.resolution === 'CHOOSE_VERSION' && e.chosenVersionId === versaoId
  }

  tituloCampo(c: SyncConflictDto): string {
    return c.fieldLabel ?? c.field ?? TIPOS[c.kind]
  }
  rotuloTipo(k: TipoConflito): string {
    return TIPOS[k]
  }
  valorServidor(c: SyncConflictDto): string {
    return c.kind === 'EDIT_AFTER_DELETE' ? 'Registro excluído' : formatarValor(c.serverValue)
  }
  valorDispositivo(c: SyncConflictDto): string {
    return formatarValor(c.clientValue)
  }
  opcoesEscolha(c: SyncConflictDto): { resolution: 'KEEP_SERVER' | 'USE_CLIENT'; rotulo: string }[] {
    if (c.kind === 'EDIT_AFTER_DELETE') {
      return [
        { resolution: 'KEEP_SERVER', rotulo: 'Manter o registro excluído' },
        { resolution: 'USE_CLIENT', rotulo: 'Restaurar e usar as alterações do dispositivo' },
      ]
    }
    return [
      { resolution: 'KEEP_SERVER', rotulo: 'Manter valor do servidor' },
      { resolution: 'USE_CLIENT', rotulo: 'Usar valor do dispositivo' },
    ]
  }
  /** Primeiros campos de uma versão concorrente: "campo: valor · campo: valor". */
  resumoDados(data: Record<string, unknown>): string {
    return Object.entries(data ?? {})
      .slice(0, 6)
      .map(([k, v]) => `${k}: ${formatarValor(v)}`)
      .join(' · ')
  }
  /** "Valor escolhido: dispositivo (32,4 kg)". */
  textoResolucao(c: SyncConflictDto): string {
    const valor = formatarValor(c.resolvedValue)
    switch (c.resolution) {
      case 'KEEP_SERVER':
        return `Valor escolhido: servidor (${valor})`
      case 'USE_CLIENT':
        return `Valor escolhido: dispositivo (${valor})`
      case 'CUSTOM':
        return `Valor informado na resolução (${valor})`
      case 'CHOOSE_VERSION':
        return 'Versão escolhida entre as correções divergentes'
      default:
        return 'Conflito resolvido'
    }
  }
}
</script>

<style scoped>
.painel-aba { display: flex; flex-direction: column; gap: var(--page-gap); min-width: 0; }
.barra { display: flex; flex-wrap: wrap; align-items: flex-end; justify-content: space-between; gap: 16px 24px; }
.filtros { min-width: 0; }
@media (max-width: 899px) { .filtros { flex: 1 1 100%; } }
.layout { display: grid; grid-template-columns: 360px minmax(0, 1fr); gap: var(--grid-gap); align-items: start; }
.lista { background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: 12px; min-width: 0; }
.lista ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
.item { width: 100%; display: flex; flex-direction: column; align-items: flex-start; gap: 4px; padding: 10px 14px; border: 0; border-radius: 14px; background: transparent; text-align: left; min-height: 48px; }
.item:hover { background: var(--color-ground); }
.item.ativo { background: var(--color-sand); }
.item-titulo { font-size: var(--fs-lead); font-weight: 700; }
.item-apoio { font-size: var(--fs-small); color: var(--color-ink-2); }

.detalhe { display: flex; flex-direction: column; gap: 16px; min-width: 0; }
.voltar { display: none; align-self: flex-start; }
.detalhe-topo h2 { font-size: var(--fs-h2); }
.campo { background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: var(--card-padding); display: flex; flex-direction: column; gap: 12px; }
.campo-topo { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
.campo-topo h3 { font-size: var(--fs-lead); }
.tipo { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-severity); background: var(--color-warning-bg); color: var(--color-warning); font-size: 13px; font-weight: 700; }
.comparacao { width: 100%; border-collapse: collapse; table-layout: fixed; }
.comparacao th, .comparacao td { text-align: left; padding: 8px 10px; font-size: var(--fs-button); border-bottom: 1px solid var(--color-line); overflow-wrap: anywhere; vertical-align: top; }
.comparacao thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.comparacao tbody th { width: 28%; font-weight: 400; color: var(--color-ink-3); font-size: var(--fs-support); }
.comparacao tbody tr:last-child th, .comparacao tbody tr:last-child td { border-bottom: 0; }
.valor { font-weight: 700; }

.escolha { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: 10px; }
.opcao { position: relative; display: flex; align-items: center; justify-content: space-between; gap: 12px; min-height: 56px; padding: 12px 18px; border-radius: 18px; border: 2px solid var(--color-line); background: var(--color-surface); cursor: pointer; }
.opcao:hover { background: var(--color-ground); }
.opcao.marcada { border-color: var(--color-pine); background: var(--color-pine-light); }
.opcao:focus-within { outline: var(--focus-ring); outline-offset: 2px; }
.opcao input { position: absolute; opacity: 0; width: 1px; height: 1px; }
.opcao-texto { display: flex; flex-direction: column; gap: 2px; font-size: 16px; min-width: 0; }
.selecionado { display: inline-flex; align-items: center; gap: 6px; font-size: 14px; font-weight: 700; color: var(--color-pine-dark); white-space: nowrap; }
.versao-motivo, .versao-dados { font-size: var(--fs-small); color: var(--color-ink-2); overflow-wrap: anywhere; }
fieldset:disabled .opcao { cursor: not-allowed; }
.resolucao { display: flex; align-items: flex-start; gap: 10px; padding: 12px 16px; border-radius: 16px; background: var(--color-pine-light); color: var(--color-pine-dark); font-size: 15px; }
.falha { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; padding: 12px 16px; border-radius: 16px; background: var(--color-warning-bg); color: var(--color-warning); font-size: 15px; font-weight: 700; }
.falha span { flex: 1; min-width: 200px; }
.nota { font-size: var(--fs-small); color: var(--color-ink-3); }
.acoes { display: flex; gap: 12px; flex-wrap: wrap; }

/* Mestre-detalhe só cabe em 1200 px ou mais; abaixo, lista e detalhe se alternam com "Voltar". */
@media (max-width: 1199px) {
  .layout { grid-template-columns: minmax(0, 1fr); }
  .layout .detalhe { display: none; }
  .layout.detalhe-aberto .lista { display: none; }
  .layout.detalhe-aberto .detalhe { display: flex; }
  .voltar { display: inline-flex; }
}
@media (max-width: 899px) {
  .campo { padding: 16px; }
  /* Tabela vira dois cartões empilhados: Servidor e Dispositivo. */
  .comparacao, .comparacao tbody, .comparacao tr, .comparacao th, .comparacao td { display: block; width: 100%; }
  .comparacao thead { display: none; }
  .comparacao tbody tr { padding: 10px 0; border-bottom: 1px solid var(--color-line); }
  .comparacao tbody th { width: 100%; padding: 0; border: 0; font-size: var(--fs-small); }
  .comparacao tbody td { padding: 2px 0; border: 0; }
  .comparacao tbody td:nth-of-type(1)::before { content: 'Servidor: '; color: var(--color-ink-3); font-weight: 400; }
  .comparacao tbody td:nth-of-type(2)::before { content: 'Dispositivo: '; color: var(--color-ink-3); font-weight: 400; }
  .acoes :deep(.botao-pl) { flex: 1 1 auto; }
}
</style>
