<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :subtitulo="subtitulo">
      <template #acoes>
        <BotaoPl v-if="podeGerenciar" :tamanho="48" icone="plus" @click="adicionar">Adicionar {{ info.singular }}</BotaoPl>
        <BotaoPl v-else-if="podeSugerir" variante="tonal" :tamanho="48" icone="plus" @click="abrirFormulario('sugestao', null)">Sugerir novo item</BotaoPl>
      </template>
    </CabecalhoPagina>

    <div class="seletor">
      <CampoSelect id-campo="seletor-catalogo" rotulo="Catálogo" :opcoes="opcoesCatalogo" :model-value="info.slug" @update:model-value="(v: string | null) => irPara(v ?? '')" />
    </div>

    <FaixaAviso v-if="leitura" tom="info"><span>Catálogo da semente clínica, somente leitura. Mudanças entram por uma nova versão da semente, aprovada pela equipe veterinária.</span></FaixaAviso>
    <FaixaAviso v-else-if="!ehAdmin" tom="info"><span>Você consulta os catálogos em leitura. Use “Sugerir alteração” para propor mudanças ao administrador, com justificativa.</span></FaixaAviso>

    <ListaSugestoes
      v-if="ehAdmin && editavel"
      :sugestoes="sugestoesLista.itens"
      :total="sugestoesLista.totalCount"
      :carregando="sugestoesLista.carregando && !sugestoesLista.carregado"
      :erro="sugestoesLista.erro ? mensagemDeErro(sugestoesLista.erro) : ''"
      @aceitar="aceitarSugestao"
      @rejeitar="(s: CatalogSuggestionDto) => { alvoRejeitar = s; notaRejeicao = ''; erroAcao = '' }"
      @repetir="sugestoesLista.carregarPrimeira()"
    />

    <FaixaAviso v-if="erroPacote && modoPacote" tom="atencao">
      <span>{{ erroPacote }}</span>
      <template #acao><BotaoPl variante="escura" :tamanho="44" @click="carregarPacote">Tentar de novo</BotaoPl></template>
    </FaixaAviso>

    <TabelaCrud
      :key="info.slug"
      :colunas="colunas"
      :linhas="linhas"
      :chave-linha="chaveLinha"
      :campo-rotulo-linha="info.slug === 'regras-alerta' ? 'code' : 'name'"
      :rotulo-tabela="info.rotulo"
      :placeholder-busca="`Buscar em ${info.rotulo.toLowerCase()}`"
      :busca="busca"
      :permite-inativos="modoPaginado"
      :mostrar-inativos="mostrarInativos"
      :somente-leitura="!podeGerenciar"
      :com-historico="modoPaginado && info.versionado"
      :carregando="carregandoLista"
      :erro="erroLista"
      :correlation-id="lista.erro ? lista.erro.correlationId : null"
      :tem-mais="modoPaginado && lista.temMais"
      :restantes="lista.restantes"
      :carregando-mais="modoPaginado && lista.carregando && lista.carregado"
      :erro-mais="modoPaginado && lista.erro && lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :total="totalTabela"
      :texto-vazio="`Nenhum item encontrado em ${info.rotulo.toLowerCase()}.`"
      @buscar="buscar"
      @update:mostrar-inativos="alternarInativos"
      @editar="(l: Record<string, unknown>) => editar(l as ItemCatalogo)"
      @acao="aoAcionar"
      @carregar-mais="lista.carregarMais()"
      @repetir="recarregar"
    >
      <template #filtros>
        <CampoSelect v-if="temEspecie" id-campo="filtro-especie" rotulo="Espécie" placeholder="Todas as espécies" :opcoes="especies" :model-value="especieFiltro" @update:model-value="(v: string | null) => filtrarEspecie(v ?? '')" />
        <label v-if="temValidacao" class="filtro-pendentes">
          <input type="checkbox" :checked="apenasPendentes" @change="alternarPendentes(($event.target as HTMLInputElement).checked)" />
          <span>Somente pendentes de validação</span>
        </label>
      </template>

      <template #celula-validado="{ linha }">
        <SeloPendenteValidacao v-if="linha.validated === false" />
        <span v-else-if="linha.validated === true" class="validado"><Icone nome="check-circle" :tamanho="16" /> Validado</span>
        <span v-else>—</span>
      </template>
      <template #celula-versao="{ linha }">
        <span class="versao">{{ rotuloVersao(linha as ItemCatalogo) }}</span>
        <span v-if="!ehVigente(linha as ItemCatalogo)" class="retirada"><Icone nome="history" :tamanho="14" /> Retirada{{ linha.retiredAt ? ` em ${formatarData(linha.retiredAt as string)}` : '' }}</span>
      </template>
      <template #celula-severity="{ linha }"><SeloSeveridade :severidade="linha.severity as Severity" /></template>

      <template #acoes-linha="{ linha }">
        <BotaoPl v-if="podeGerenciar && linha.validated === false" variante="texto" :tamanho="40" @click="validar(linha as ItemCatalogo)">Marcar como validado</BotaoPl>
        <BotaoPl v-if="podeSugerir" variante="tonal" :tamanho="40" @click="abrirFormulario('sugestao', linha as ItemCatalogo)">Sugerir alteração</BotaoPl>
      </template>
    </TabelaCrud>

    <FormularioCrud
      v-if="formAberto"
      :key="`${formAberto}-${editado?.id ?? 'novo'}`"
      :model-value="valores"
      :secoes="secoesForm"
      modo="painel"
      :titulo="tituloForm"
      :contexto="contextoForm"
      :erros="errosForm"
      :erro-geral="erroGeral"
      :salvando="salvando"
      :rotulo-salvar="formAberto === 'sugestao' ? 'Enviar sugestão' : 'Salvar'"
      @update:model-value="(v: Record<string, unknown>) => aoAlterarForm(v)"
      @salvar="salvar"
      @cancelar="formAberto = null"
    >
      <template #topo>
        <FaixaAviso v-if="formAberto === 'admin' && editado && info.versionado" tom="info">
          <span>Salvar cria a versão {{ (editado.ruleVersion ?? 1) + 1 }} e retira a {{ rotuloVersao(editado) }}. Registros e alertas já gerados continuam ligados à versão que usaram.</span>
        </FaixaAviso>
        <FaixaAviso v-if="formAberto === 'sugestao'" tom="info"><span>A sugestão vai para o administrador. Nada muda no catálogo até ele aceitar.</span></FaixaAviso>
      </template>
      <template #extra>
        <DosesVacinaEditor v-if="info.api === 'vaccines'" :doses="doses" :erro="erroDoses" @update:doses="(d: DoseVacina[]) => (doses = d)" />
        <CampoArea
          v-if="info.api === 'alert-rules' && formAberto === 'sugestao'"
          id-campo="params-json"
          rotulo="Parâmetros da regra (JSON)"
          :linhas="8"
          :model-value="paramsJson"
          :erro="errosParams.join(' ')"
          apoio="Vocabulário fechado do motor de regras. O administrador revisa antes de aplicar."
          @update:model-value="(v: string | null) => (paramsJson = v ?? '')"
        />
      </template>
    </FormularioCrud>

    <PainelLateral v-if="itemHistorico" :titulo="`Versões de ${itemHistorico.code}`" :contexto="String(itemHistorico.name ?? '')" @fechar="itemHistorico = null">
      <HistoricoVersoes :versoes="versoes" :campos="def?.camposDiff ?? []" :carregando="carregandoVersoes" :erro="erroVersoes" @repetir="abrirHistorico(itemHistorico)" />
    </PainelLateral>

    <ModalDialogo v-if="alvoInativar" :titulo="`Inativar ${nomeDe(alvoInativar)}?`" :contexto="textoInativar" :permite-fechar="!processando" @fechar="alvoInativar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoInativar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarInativar">Inativar</BotaoPl>
      </template>
    </ModalDialogo>

    <ModalDialogo v-if="alvoRejeitar" titulo="Rejeitar sugestão?" contexto="O veterinário vê o motivo. Nada muda no catálogo." :permite-fechar="!processando" @fechar="alvoRejeitar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <CampoArea id-campo="nota-rejeicao" rotulo="Motivo da rejeição" obrigatorio :model-value="notaRejeicao" :erro="erroNota" @update:model-value="(v: string | null) => (notaRejeicao = v ?? '')" />
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoRejeitar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarRejeicao">Rejeitar sugestão</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import DosesVacinaEditor from '@/components/cadastros/DosesVacinaEditor.vue'
import HistoricoVersoes from '@/components/cadastros/HistoricoVersoes.vue'
import ListaSugestoes from '@/components/cadastros/ListaSugestoes.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import PainelLateral from '@/components/ui/PainelLateral.vue'
import SeloPendenteValidacao from '@/components/ui/SeloPendenteValidacao.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import { CATALOGOS, catalogoPorSlug, type InfoCatalogo } from '@/data/catalogos'
import {
  CHAVE_PACOTE,
  DEFS_CATALOGO,
  DEFS_LEITURA,
  dosesIniciais,
  dosesParaRequisicao,
  montarCorpo,
  secoesDoFormulario,
  validarDoses,
  valoresIniciais,
  unidadeSugerida,
  type CampoCatalogo,
  type DefCatalogo,
  type Valores,
} from '@/data/catalogosCampos'
import { PAGINAS } from '@/data/paginas'
import { catalogosAdmin, lerPacoteCatalogos, sugestoes } from '@/services/catalogosAdmin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { descreverErro, mensagemDeAcao } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { Severity } from '@/types/alerta'
import type { CatalogSuggestionDto, DoseVacina, ItemCatalogo, NomeCatalogoApi, PacoteCatalogos } from '@/types/admin'
import type { FieldError } from '@/types/api'
import type { ColunaCrud, OpcaoUi, SecaoCrud } from '@/types/ui'
import { formatarData } from '@/utils/formatacao'
import { lerParamsJson, paramsParaJson, validarParams } from '@/utils/paramsRegra'
import { ehVigente, montarHistoricoVersoes, rotuloVersao, type VersaoCatalogo } from '@/utils/versoesCatalogo'
import { uuidV7 } from '@/utils/uuid'

type ModoForm = 'admin' | 'sugestao'

/**
 * Catálogos (telas.md §3.14, contratos §5.3, §5.4, §6.2). Uma tela para todos os catálogos, guiada por `:tipo`.
 * - ADMIN: lista por cursor (K1), cria e edita (K3/K4), inativa (K5), valida (K6) e analisa sugestões (K7/K8).
 *   Catálogos versionados (faixas, limites, regras): editar cria uma nova versão; o histórico mostra todas (ADR-015).
 * - VET: leitura do pacote W3 (só linhas ativas) e "Sugerir alteração" (W4).
 * - Catálogos da semente (escalas, gestação...): só leitura pelo pacote W3.
 * `validated=false` mostra "Pendente de validação veterinária".
 */
@Component({
  components: { BotaoPl, CabecalhoPagina, CampoArea, CampoSelect, DosesVacinaEditor, FaixaAviso, FormularioCrud, HistoricoVersoes, Icone, ListaSugestoes, ModalDialogo, PainelLateral, SeloPendenteValidacao, SeloSeveridade, TabelaCrud },
})
export default class CatalogosView extends Vue {
  readonly mensagemDeErro = mensagemDeErro
  readonly rotuloVersao = rotuloVersao
  readonly ehVigente = ehVigente
  readonly formatarData = formatarData

  // dados
  pacote: PacoteCatalogos | null = null
  carregandoPacote = false
  erroPacote = ''
  lista: PaginadorCursor<ItemCatalogo> = catalogosAdmin.paginador('species', () => ({}))
  sugestoesLista: PaginadorCursor<CatalogSuggestionDto> = sugestoesPaginador()
  busca = ''
  mostrarInativos = false
  apenasPendentes = false
  especieFiltro = ''

  // formulário
  formAberto: ModoForm | null = null
  editado: ItemCatalogo | null = null
  valores: Valores = {}
  doses: DoseVacina[] = []
  paramsJson = ''
  errosForm: FieldError[] = []
  errosParams: string[] = []
  erroDoses = ''
  erroGeral = ''
  salvando = false

  // histórico, inativação, rejeição
  itemHistorico: ItemCatalogo | null = null
  versoes: VersaoCatalogo[] = []
  carregandoVersoes = false
  erroVersoes = ''
  alvoInativar: ItemCatalogo | null = null
  alvoRejeitar: CatalogSuggestionDto | null = null
  notaRejeicao = ''
  erroNota = ''
  processando = false
  erroAcao = ''

  // ------------------------------------------------------------ contexto

  get sessao(): SessaoStore {
    return SessaoStore.instancia
  }
  get info(): InfoCatalogo {
    return catalogoPorSlug(this.$route.params.tipo) ?? CATALOGOS[0]
  }
  get def(): DefCatalogo | null {
    return DEFS_CATALOGO[this.info.api] ?? null
  }
  get ehAdmin(): boolean {
    return this.sessao.perfil === 'ADMIN'
  }
  get leitura(): boolean {
    return this.info.somenteLeitura === true
  }
  get editavel(): boolean {
    return !this.leitura
  }
  get podeGerenciar(): boolean {
    return this.editavel && this.sessao.pode('catalogo.gerenciar')
  }
  get podeSugerir(): boolean {
    return this.editavel && this.sessao.pode('catalogo.sugerir')
  }
  /** ADMIN em catálogo editável usa a API administrativa paginada; os demais casos leem o pacote W3. */
  get modoPaginado(): boolean {
    return this.podeGerenciar
  }
  get modoPacote(): boolean {
    return !this.modoPaginado
  }
  get titulo(): string {
    return PAGINAS.catalogos.titulo
  }
  get subtitulo(): string {
    return this.info.rotulo
  }
  get opcoesCatalogo(): OpcaoUi[] {
    return CATALOGOS.map((c) => ({ valor: c.slug, rotulo: c.somenteLeitura ? `${c.rotulo} (somente leitura)` : c.rotulo }))
  }
  get especies(): OpcaoUi[] {
    const lista = this.pacote?.species
    return Array.isArray(lista) ? (lista as ItemCatalogo[]).map((e) => ({ valor: e.id, rotulo: String(e.name ?? e.code) })) : []
  }

  // ------------------------------------------------------------ lista

  get colunas(): ColunaCrud[] {
    if (this.leitura) return DEFS_LEITURA[this.info.pacote ?? '']?.colunas ?? []
    return this.def?.colunas({ especies: this.especies }) ?? []
  }
  get chaveLinha(): string {
    return this.leitura ? (DEFS_LEITURA[this.info.pacote ?? '']?.chaveLinha ?? 'id') : 'id'
  }
  get temEspecie(): boolean {
    return this.colunas.some((c) => c.chave === 'speciesId')
  }
  get temValidacao(): boolean {
    return this.colunas.some((c) => c.chave === 'validado')
  }
  get chavePacote(): string {
    return this.leitura ? (this.info.pacote ?? '') : (CHAVE_PACOTE[this.info.api] ?? '')
  }
  /** Linhas do pacote filtradas no cliente (VET e catálogos da semente). */
  get linhasPacote(): ItemCatalogo[] {
    const bruto = this.pacote?.[this.chavePacote]
    let itens = Array.isArray(bruto) ? (bruto as ItemCatalogo[]) : []
    const q = this.busca.trim().toLowerCase()
    if (q) {
      const campos = this.def?.camposBusca ?? ['code', 'name', 'label', 'condition', 'fieldPath']
      itens = itens.filter((i) => campos.some((c) => String(i[c] ?? '').toLowerCase().includes(q)))
    }
    if (this.apenasPendentes) itens = itens.filter((i) => i.validated === false)
    if (this.especieFiltro) itens = itens.filter((i) => i.speciesId === this.especieFiltro)
    return itens
  }
  get linhas(): ItemCatalogo[] {
    return this.modoPaginado ? this.lista.itens : this.linhasPacote
  }
  get carregandoLista(): boolean {
    return this.modoPaginado ? this.lista.carregando && !this.lista.carregado : this.carregandoPacote && !this.pacote
  }
  get erroLista(): string {
    if (this.modoPaginado) return this.lista.erro && !this.lista.carregado ? mensagemDeErro(this.lista.erro) : ''
    return this.erroPacote && !this.pacote ? this.erroPacote : ''
  }
  get totalTabela(): number | null {
    if (this.modoPaginado) return this.lista.carregado ? this.lista.totalCount : null
    return this.pacote ? this.linhasPacote.length : null
  }

  // ------------------------------------------------------------ ciclo de vida

  created(): void {
    this.reconstruirPaginadores()
  }
  mounted(): void {
    void this.carregarPacote()
    this.iniciar()
  }

  @Watch('$route.params.tipo')
  aoMudarTipo(): void {
    this.iniciar()
  }

  /** Recria os paginadores para o catálogo atual. Os filtros leem o estado do componente a cada carga. */
  reconstruirPaginadores(): void {
    const api = this.info.api as NomeCatalogoApi
    this.lista = catalogosAdmin.paginador(api, () => ({
      q: this.busca || undefined,
      speciesId: this.especieFiltro || undefined,
      validated: this.apenasPendentes ? false : undefined,
      includeRetired: this.info.versionado && this.mostrarInativos ? true : undefined,
      active: !this.info.versionado && !this.mostrarInativos ? true : undefined,
    }))
    this.sugestoesLista = sugestoesPaginador(() => this.info.api)
  }

  iniciar(): void {
    this.busca = ''
    this.mostrarInativos = false
    this.apenasPendentes = false
    this.especieFiltro = ''
    this.formAberto = null
    this.itemHistorico = null
    this.reconstruirPaginadores()
    if (this.modoPaginado) {
      void this.lista.carregarPrimeira()
      void this.sugestoesLista.carregarPrimeira()
    }
  }

  async carregarPacote(): Promise<void> {
    this.carregandoPacote = true
    this.erroPacote = ''
    try {
      this.pacote = await lerPacoteCatalogos()
    } catch (e) {
      this.erroPacote = mensagemDeErro(e)
    } finally {
      this.carregandoPacote = false
    }
  }

  recarregar(): void {
    if (this.modoPaginado) void this.lista.carregarPrimeira()
    else void this.carregarPacote()
  }
  buscar(texto: string): void {
    this.busca = texto
    if (this.modoPaginado) void this.lista.carregarPrimeira()
  }
  filtrarEspecie(v: string): void {
    this.especieFiltro = v
    if (this.modoPaginado) void this.lista.carregarPrimeira()
  }
  alternarPendentes(v: boolean): void {
    this.apenasPendentes = v
    if (this.modoPaginado) void this.lista.carregarPrimeira()
  }
  alternarInativos(v: boolean): void {
    this.mostrarInativos = v
    void this.lista.carregarPrimeira()
  }
  irPara(slug: string): void {
    if (slug && slug !== this.info.slug) void this.$router.push(`/cadastros/catalogos/${slug}`)
  }
  nomeDe(i: ItemCatalogo): string {
    return String(i.name ?? i.label ?? i.code)
  }

  // ------------------------------------------------------------ formulário

  get camposForm(): CampoCatalogo[] {
    return this.def?.campos({ especies: this.especies }) ?? []
  }
  get secoesForm(): SecaoCrud[] {
    const secoes = secoesDoFormulario(this.camposForm, this.editado !== null)
    if (this.formAberto === 'sugestao') secoes.push({ titulo: 'Justificativa', campos: [{ chave: 'justificativa', rotulo: 'Por que sugerir esta alteração?', tipo: 'area', obrigatorio: true, linhas: 3, apoio: 'Cite a fonte ou a situação de campo.' }] })
    return secoes
  }
  get tituloForm(): string {
    if (this.formAberto === 'sugestao') return this.editado ? 'Sugerir alteração' : `Sugerir ${this.info.singular}`
    return this.editado ? `Editar ${this.info.singular}` : `Adicionar ${this.info.singular}`
  }
  get contextoForm(): string {
    return this.editado ? `${this.nomeDe(this.editado)} · ${this.editado.code}` : this.info.rotulo
  }
  get textoInativar(): string {
    return this.info.versionado
      ? 'A versão em uso é retirada e o item deixa de gerar novos alertas e referências. Os registros existentes são mantidos.'
      : 'Ele deixa de aparecer em novos cadastros, mas os registros existentes são mantidos.'
  }

  adicionar(): void {
    if (this.info.formulario === 'pagina') void this.$router.push('/cadastros/catalogos/regras-alerta/nova')
    else this.abrirFormulario('admin', null)
  }
  editar(item: ItemCatalogo): void {
    if (this.info.formulario === 'pagina') void this.$router.push(`/cadastros/catalogos/regras-alerta/${encodeURIComponent(item.id)}/editar`)
    else this.abrirFormulario('admin', item)
  }

  abrirFormulario(modo: ModoForm, item: ItemCatalogo | null): void {
    this.formAberto = modo
    this.editado = item
    this.valores = { ...valoresIniciais(this.camposForm, item), ...(modo === 'sugestao' ? { justificativa: '' } : {}) }
    this.doses = dosesIniciais(item)
    this.paramsJson = paramsParaJson((item?.params as Record<string, unknown> | undefined) ?? {})
    this.errosForm = []
    this.errosParams = []
    this.erroDoses = ''
    this.erroGeral = ''
  }

  /** Ao escolher o parâmetro, sugere a unidade SI quando ela ainda está vazia. */
  aoAlterarForm(v: Valores): void {
    if (v.quantity !== this.valores.quantity && 'unit' in v && !String(v.unit ?? '').trim()) v = { ...v, unit: unidadeSugerida(v.quantity) }
    this.valores = v
  }

  /** Acrescenta ao corpo os campos que não passam pelo FormularioCrud (doses e parâmetros). */
  private extrasDoCorpo(): Record<string, unknown> {
    const extras: Record<string, unknown> = {}
    this.erroDoses = ''
    this.errosParams = []
    if (this.info.api === 'vaccines') {
      this.erroDoses = validarDoses(this.doses)
      const codigo = String(this.editado?.code ?? this.valores.code ?? '').trim().toUpperCase()
      const novas = dosesParaRequisicao(this.doses, codigo)
      if (!this.editado || chaveDoses(novas) !== chaveDoses(dosesIniciais(this.editado))) extras.doses = novas
    }
    if (this.info.api === 'alert-rules' && this.formAberto === 'sugestao') {
      const r = lerParamsJson(this.paramsJson)
      const tipo = String(this.valores.type ?? '')
      if (tipo !== 'RANGE' && tipo !== 'TREND' && tipo !== 'SCHEDULE') this.errosParams = ['Escolha o tipo da regra antes de informar os parâmetros.']
      else if ('erro' in r) this.errosParams = [r.erro]
      else {
        const v = validarParams(tipo, r.valor)
        this.errosParams = v.map((x) => (x.chave ? `${x.chave}: ${x.mensagem}` : x.mensagem))
        if (v.length === 0) extras.params = r.valor
      }
    }
    return extras
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erroGeral = ''
    const extras = this.extrasDoCorpo()
    const { corpo, erros } = montarCorpo(this.camposForm, this.valores, this.editado, extras)
    if (this.formAberto === 'sugestao' && !String(this.valores.justificativa ?? '').trim()) erros.push({ field: 'justificativa', code: 'REQUIRED', message: 'Explique por que sugerir esta alteração.' })
    this.errosForm = erros
    if (erros.length > 0 || this.erroDoses || this.errosParams.length > 0) return
    this.salvando = true
    try {
      if (this.formAberto === 'sugestao') await this.enviarSugestao(corpo)
      else await this.gravar(corpo)
    } catch (e) {
      const d = descreverErro(e)
      this.errosForm = d.campos
      this.erroGeral = d.geral
    } finally {
      this.salvando = false
    }
  }

  private async gravar(corpo: Record<string, unknown>): Promise<void> {
    const api = this.info.api as NomeCatalogoApi
    if (this.editado) {
      if (Object.keys(corpo).length <= 1) {
        this.erroGeral = 'Nenhuma alteração para salvar.'
        return
      }
      const r = await catalogosAdmin.atualizar(api, this.editado.id, corpo, this.info.versionado)
      LayoutStore.instancia.mostrarAviso(r.criouVersao ? `Nova versão v${r.item.ruleVersion ?? (this.editado.ruleVersion ?? 1) + 1} criada. A anterior foi retirada.` : 'Item salvo.')
    } else {
      await catalogosAdmin.criar(api, { id: uuidV7(), ...corpo })
      LayoutStore.instancia.mostrarAviso('Item criado. Fica pendente de validação veterinária.')
    }
    this.formAberto = null
    if (api === 'species') void this.carregarPacote()
    await this.lista.carregarPrimeira()
  }

  private async enviarSugestao(payload: Record<string, unknown>): Promise<void> {
    await sugestoes.criar({
      catalog: this.info.api,
      ...(this.editado ? { targetId: this.editado.id } : {}),
      payload,
      justification: String(this.valores.justificativa).trim(),
    })
    this.formAberto = null
    LayoutStore.instancia.mostrarAviso('Sugestão enviada ao administrador.')
  }

  // ------------------------------------------------------------ ações de linha

  aoAcionar(e: { chave: string; linha: Record<string, unknown> }): void {
    const item = e.linha as ItemCatalogo
    if (e.chave === 'historico') void this.abrirHistorico(item)
    else if (e.chave === 'inativar') {
      this.erroAcao = ''
      this.alvoInativar = item
    } else if (e.chave === 'reativar') void this.reativar(item)
  }

  async abrirHistorico(item: ItemCatalogo): Promise<void> {
    this.itemHistorico = item
    this.carregandoVersoes = true
    this.erroVersoes = ''
    this.versoes = []
    try {
      this.versoes = montarHistoricoVersoes(await catalogosAdmin.historicoDeVersoes(this.info.api as NomeCatalogoApi, item.code))
    } catch (e) {
      this.erroVersoes = mensagemDeErro(e)
    } finally {
      this.carregandoVersoes = false
    }
  }

  async confirmarInativar(): Promise<void> {
    const item = this.alvoInativar
    if (!item || this.processando) return
    this.processando = true
    this.erroAcao = ''
    try {
      await catalogosAdmin.inativar(this.info.api as NomeCatalogoApi, item.id)
      this.alvoInativar = null
      LayoutStore.instancia.mostrarAviso(`${this.nomeDe(item)} foi inativado.`)
      await this.lista.carregarPrimeira()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }

  async reativar(item: ItemCatalogo): Promise<void> {
    if (this.info.versionado) {
      LayoutStore.instancia.mostrarAviso('Para restaurar uma versão retirada, edite o item e salve: isso cria uma nova versão.')
      return
    }
    try {
      await catalogosAdmin.atualizar(this.info.api as NomeCatalogoApi, item.id, { baseVersion: item.version, active: true }, false)
      LayoutStore.instancia.mostrarAviso(`${this.nomeDe(item)} foi reativado.`)
      await this.lista.carregarPrimeira()
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
    }
  }

  async validar(item: ItemCatalogo): Promise<void> {
    try {
      await catalogosAdmin.validar(this.info.api as NomeCatalogoApi, item.id)
      LayoutStore.instancia.mostrarAviso('Validação registrada com o seu nome e a data de hoje.')
      await this.lista.carregarPrimeira()
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
    }
  }

  // ------------------------------------------------------------ sugestões (ADMIN)

  async aceitarSugestao(s: CatalogSuggestionDto): Promise<void> {
    try {
      await sugestoes.revisar(s.id, { decision: 'ACCEPT' })
      LayoutStore.instancia.mostrarAviso('Sugestão aceita e aplicada ao catálogo.')
      await Promise.all([this.sugestoesLista.carregarPrimeira(), this.lista.carregarPrimeira()])
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
      void this.sugestoesLista.carregarPrimeira()
    }
  }

  async confirmarRejeicao(): Promise<void> {
    const s = this.alvoRejeitar
    if (!s || this.processando) return
    this.erroNota = this.notaRejeicao.trim() ? '' : 'Explique o motivo da rejeição.'
    if (this.erroNota) return
    this.processando = true
    this.erroAcao = ''
    try {
      await sugestoes.revisar(s.id, { decision: 'REJECT', reviewNote: this.notaRejeicao.trim() })
      this.alvoRejeitar = null
      LayoutStore.instancia.mostrarAviso('Sugestão rejeitada.')
      await this.sugestoesLista.carregarPrimeira()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }
}

/** Identidade das doses para detectar mudança (o PATCH substitui o conjunto inteiro). */
function chaveDoses(doses: DoseVacina[]): string {
  return JSON.stringify(doses.map((d) => [d.label.trim(), d.ageWeeks ?? null, d.intervalDaysFromPrevious ?? null]))
}

/** Paginador das sugestões pendentes de um catálogo (K7). O nome do catálogo é lido a cada carga. */
function sugestoesPaginador(catalogo: () => string = () => ''): PaginadorCursor<CatalogSuggestionDto> {
  return sugestoes.paginador(() => ({ status: 'PENDING', catalog: catalogo() || undefined }))
}
</script>

<style scoped>
.seletor { max-width: 420px; }
.filtro-pendentes { display: inline-flex; align-items: center; gap: 8px; min-height: 44px; font-size: 15px; }
.filtro-pendentes input { width: 22px; height: 22px; accent-color: var(--color-pine); }
.validado { display: inline-flex; align-items: center; gap: 6px; font-weight: 700; font-size: 14px; color: var(--color-pine-dark); }
.versao { font-weight: 700; margin-right: 8px; }
.retirada { display: inline-flex; align-items: center; gap: 4px; padding: 2px 8px; border-radius: var(--radius-pill); background: var(--color-corrected-bg); color: var(--color-corrected); font-size: 12px; font-weight: 700; }
</style>
