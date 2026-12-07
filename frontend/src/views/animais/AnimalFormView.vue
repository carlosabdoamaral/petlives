<template>
  <div class="pagina com-rodape">
    <CabecalhoPagina :titulo="tituloPagina" :subtitulo="subtitulo" :migalhas="migalhas" />

    <Carregando v-if="carregandoTela" variante="cartao" :quantidade="3" />
    <EstadoErro v-else-if="erroTela" :mensagem="erroTela" @repetir="iniciar" />

    <form v-else class="formulario" novalidate @submit.prevent="salvar">
      <FaixaAviso v-if="resumoErros.length" tom="critico">
        <div role="alert">
          <strong>Corrija {{ resumoErros.length }} {{ resumoErros.length === 1 ? 'campo' : 'campos' }} para salvar.</strong>
          <ul class="resumo"><li v-for="r in resumoErros" :key="r.chave">{{ r.texto }}</li></ul>
        </div>
      </FaixaAviso>
      <FaixaAviso v-if="erroGeral" tom="critico"><span role="alert">{{ erroGeral }}</span></FaixaAviso>

      <FaixaAviso v-if="conflitos.length" tom="atencao">
        <div class="conflito" role="alert">
          <strong>Este cadastro foi alterado por outra pessoa enquanto você editava.</strong>
          <p>Nada foi salvo. Estes campos mudaram no servidor:</p>
          <ul>
            <li v-for="c in conflitos" :key="c.campo">
              <strong>{{ c.rotulo }}:</strong>
              <template v-if="c.valorServidor !== null"> o valor atual é {{ c.valorServidor }} (você digitou {{ c.seuValor }}).</template>
              <template v-else> foi alterado por outra pessoa.</template>
            </li>
          </ul>
          <div class="conflito-acoes">
            <BotaoPl variante="escura" :tamanho="44" icone="sync" :carregando="recarregando" @click="recarregarAnimal">Recarregar dados atuais</BotaoPl>
            <BotaoPl variante="texto" :tamanho="44" @click="conflitos = []">Continuar editando</BotaoPl>
          </div>
          <p class="apoio">Recarregar descarta o que você digitou e traz a versão mais recente do cadastro.</p>
        </div>
      </FaixaAviso>

      <Cartao titulo="Identificação básica">
        <div class="secao">
          <CampoTexto v-model="form.name" rotulo="Nome" :obrigatorio="true" :maxlength="120" :erro="erro('name')" id-campo="campo-name" />
          <CampoSelect v-model="form.speciesId" rotulo="Espécie" :opcoes="opcoesEspecie" placeholder="Escolha a espécie" :obrigatorio="true" :desabilitado="editando" :erro="erro('speciesId')" :apoio="editando ? 'A espécie não muda depois do cadastro.' : ''" id-campo="campo-speciesId" />
          <ControleSegmentado v-model="form.breedKind" :opcoes="opcoesTipoRaca" rotulo="Raça" />
          <CampoSelect v-if="form.breedKind === 'DEFINED'" v-model="form.breedId" rotulo="Raça definida" :opcoes="opcoesRaca" :placeholder="form.speciesId ? 'Escolha a raça' : 'Escolha a espécie primeiro'" :obrigatorio="true" :desabilitado="!form.speciesId" :erro="erro('breedId')" id-campo="campo-breedId" />
          <fieldset v-else-if="form.breedKind === 'CROSSBREED'" class="grupo">
            <legend>Raças do cruzamento (escolha 2 ou mais)</legend>
            <p v-if="!form.speciesId" class="apoio">Escolha a espécie primeiro.</p>
            <label v-for="r in racasDaEspecie" :key="r.id" class="marcar">
              <input v-model="form.breedOriginIds" type="checkbox" :value="r.id" />
              <span>{{ r.name }}</span>
            </label>
            <p v-if="erro('breedOriginIds')" class="erro-campo" role="alert">{{ erro('breedOriginIds') }}</p>
          </fieldset>
          <p v-else class="apoio">Sem raça definida (SRD): o animal é registrado sem raça.</p>
          <ControleSegmentado v-model="form.sex" :opcoes="opcoesSexo" rotulo="Sexo" />
          <ControleSegmentado v-if="editando" v-model="form.status" :opcoes="opcoesSituacao" rotulo="Situação" />
        </div>
      </Cartao>

      <Cartao titulo="Nascimento">
        <div class="secao">
          <ControleSegmentado v-model="modoNascimento" :opcoes="opcoesNascimento" rotulo="Tipo de data de nascimento" />
          <CampoTexto v-if="modoNascimento === 'real'" v-model="form.birthDate" rotulo="Data de nascimento" tipo="date" :erro="erro('birthDate')" id-campo="campo-birthDate" />
          <template v-else>
            <div class="duas">
              <CampoTexto v-model="idadeAnos" rotulo="Idade aproximada (anos)" inputmode="numeric" :maxlength="2" />
              <CampoTexto v-model="idadeMeses" rotulo="Meses" inputmode="numeric" :maxlength="2" />
            </div>
            <p class="apoio">{{ textoEstimativa }}</p>
          </template>
        </div>
      </Cartao>

      <Cartao titulo="Aparência">
        <div class="secao">
          <CampoSelect v-model="form.coatColorId" rotulo="Cor da pelagem" :opcoes="opcoesCor" placeholder="Não informada" :desabilitado="!form.speciesId" />
          <CampoTexto v-model="form.coatPattern" rotulo="Padrão da pelagem" :maxlength="120" />
          <CampoTexto v-model="form.hairType" rotulo="Tipo de pelo" :maxlength="120" />
          <CampoArea v-model="form.markingsDescription" rotulo="Resenha (marcas e manchas)" :linhas="3" :maxlength="500" />
        </div>
      </Cartao>

      <Cartao titulo="Identificações">
        <div class="secao">
          <ul v-if="editando && identificadoresAtuais.length" class="atuais" aria-label="Identificações cadastradas">
            <li v-for="i in identificadoresAtuais" :key="i.id"><strong>{{ rotuloTipoId(i.type) }}</strong> {{ i.value }} <span class="apoio">· {{ rotuloSituacaoId(i.status) }}</span></li>
          </ul>
          <div v-for="(i, n) in identificadores" :key="n" class="linha-id">
            <CampoSelect v-model="i.type" :rotulo="`Tipo da identificação ${n + 1}`" :opcoes="opcoesTipoId" />
            <CampoTexto v-model="i.value" :rotulo="`Número ${n + 1}`" inputmode="numeric" autocomplete="off" :erro="erroIdentificador(n)" />
            <BotaoPl variante="texto" :tamanho="44" :aria-label="`Remover identificação ${n + 1}`" @click="identificadores.splice(n, 1)">Remover</BotaoPl>
          </div>
          <BotaoPl variante="neutra" :tamanho="44" icone="plus" @click="adicionarIdentificador">Adicionar identificação</BotaoPl>
        </div>
      </Cartao>

      <Cartao v-if="mostraGenitores" titulo="Genitores">
        <div class="secao">
          <div v-for="g in genitores" :key="g.papel" class="genitor">
            <ControleSegmentado :model-value="modoGenitor[g.papel]" :opcoes="opcoesGenitor" :rotulo="`${g.rotulo}: tipo`" @update:model-value="trocarModoGenitor(g.papel, $event)" />
            <BuscaSelecao
              v-if="modoGenitor[g.papel] === 'interno'"
              :rotulo="`${g.rotulo} cadastrado${g.papel === 'mother' ? 'a' : ''}`"
              :opcoes="resultados[g.papel] ?? []"
              :selecionado="escolhidos[g.papel] ?? null"
              :carregando="buscando[g.papel] === true"
              :erro="erro(g.campoId)"
              :vazio-texto="`Nenhum${g.papel === 'mother' ? 'a fêmea' : ' macho'} da mesma espécie encontrad${g.papel === 'mother' ? 'a' : 'o'}.`"
              @buscar="buscarGenitor(g.papel, $event)"
              @selecionar="escolherGenitor(g.papel, $event)"
              @limpar="limparGenitor(g.papel)"
            />
            <template v-else>
              <CampoTexto v-model="form[g.nomeExterno]" :rotulo="`Nome ${g.papel === 'mother' ? 'da mãe' : 'do pai'} (externo)`" :erro="erro(g.campoExterno)" />
              <CampoTexto v-model="form[g.registroExterno]" rotulo="Registro (opcional)" />
            </template>
          </div>
          <p class="apoio">Um animal não pode ser genitor de si mesmo ou de um ancestral.</p>
        </div>
      </Cartao>

      <Cartao titulo="Tutor e local">
        <div class="secao">
          <BuscaSelecao
            v-if="mostraTutor"
            rotulo="Tutor"
            :opcoes="resultados.tutor ?? []"
            :selecionado="escolhidos.tutor ?? null"
            :carregando="buscando.tutor === true"
            :erro="erro('tutorId')"
            placeholder="Nome, telefone ou e-mail do tutor"
            vazio-texto="Nenhum tutor encontrado."
            @buscar="buscarTutor"
            @selecionar="escolherTutor"
            @limpar="limparTutor"
          />
          <p v-else-if="ehTutor" class="apoio">Você será registrado como tutor deste animal.</p>
          <CampoSelect v-model="empresaId" rotulo="Empresa" :opcoes="opcoesEmpresa" placeholder="Escolha a empresa" :obrigatorio="true" />
          <CampoSelect v-model="form.addressId" rotulo="Endereço" :opcoes="opcoesEndereco" :placeholder="empresaId ? 'Escolha o endereço' : 'Escolha a empresa primeiro'" :obrigatorio="true" :desabilitado="!empresaId" :erro="erro('addressId')" id-campo="campo-addressId" />
        </div>
      </Cartao>
    </form>

    <div v-if="!carregandoTela && !erroTela" class="rodape-fixo">
      <div class="botoes">
        <BotaoPl variante="neutra" :tamanho="52" @click="cancelar">Cancelar</BotaoPl>
        <BotaoPl variante="primaria" :tamanho="52" :carregando="salvando" :desabilitado="salvando" @click="salvar">Salvar animal</BotaoPl>
      </div>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import BuscaSelecao, { type OpcaoBusca } from '@/components/animal/BuscaSelecao.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Carregando from '@/components/ui/Carregando.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import { PAGINAS } from '@/data/paginas'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { adicionarIdentificador, atualizarAnimal, buscarAnimais, criarAnimal, obterAnimal } from '@/services/animais'
import { listarEmpresas, listarEnderecos } from '@/services/catalogos'
import { buscarTutores } from '@/services/tutores'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AnimalDetail, AnimalPatchRequest, Sexo, SituacaoAnimal, TipoIdentificador, SituacaoIdentificador } from '@/types/animal'
import type { MigalhaUi, OpcaoUi } from '@/types/ui'
import {
  ROTULO_CAMPO_ANIMAL,
  camposApi,
  camposEmConflito,
  corpoCriacao,
  dataPorIdade,
  descreverConflitos,
  diffAnimal,
  errosPorIdentificador,
  formDeAnimal,
  formVazio,
  idadeDeData,
  validarIdentificador,
  type CamposApi,
  type ConflitoCampo,
  type FormAnimal,
  type IdentificadorForm,
} from '@/utils/animalForm'
import { ROTULO_IDENTIFICADOR, ROTULO_SEXO, ROTULO_SITUACAO, ROTULO_TIPO_RACA } from '@/utils/animal'
import { formatarData, hoje } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'

type Papel = 'mother' | 'father'
type ModoGenitor = 'interno' | 'externo'

interface ConfigGenitor {
  papel: Papel
  rotulo: string
  campoId: string
  campoExterno: string
  nomeExterno: 'motherExternalName' | 'fatherExternalName'
  registroExterno: 'motherExternalRegistry' | 'fatherExternalRegistry'
  sexo: Sexo
}

const GENITORES: ConfigGenitor[] = [
  { papel: 'mother', rotulo: 'Mãe', campoId: 'motherId', campoExterno: 'motherExternal', nomeExterno: 'motherExternalName', registroExterno: 'motherExternalRegistry', sexo: 'FEMALE' },
  { papel: 'father', rotulo: 'Pai', campoId: 'fatherId', campoExterno: 'fatherExternal', nomeExterno: 'fatherExternalName', registroExterno: 'fatherExternalRegistry', sexo: 'MALE' },
]

/**
 * Cadastrar e editar animal (telas.md §3.7; N3 criar, N4 editar com `baseVersion`, N7 identificadores).
 * - Raça definida, SRD ou cruzamento (2+ raças); nascimento real ou estimado (idade aproximada); pelagem; várias
 *   identificações (microchip e SISBOV com 15 dígitos; duplicidade volta da API por linha); genitores internos ou externos;
 *   tutor por busca (Admin/Vet); empresa e endereço.
 * - Edição envia só os campos alterados. 409 `field-conflict` (ADR-009): nada é aplicado; a tela mostra quais campos mudaram
 *   no servidor e deixa recarregar o cadastro ou continuar editando.
 * - Tutor (perfil) cria com campos limitados: sem busca de tutor (o servidor força o próprio) e sem genitores.
 */
@Component({ components: { BuscaSelecao, BotaoPl, CabecalhoPagina, Cartao, CampoArea, CampoSelect, CampoTexto, Carregando, ControleSegmentado, EstadoErro, FaixaAviso } })
export default class AnimalFormView extends Vue {
  readonly sessao = SessaoStore.instancia
  readonly catalogo = CatalogoStore.instancia
  readonly layout = LayoutStore.instancia
  readonly genitores = GENITORES

  animalOriginal: AnimalDetail | null = null
  originalApi: CamposApi | null = null
  form: FormAnimal = formVazio()
  identificadores: IdentificadorForm[] = []
  modoNascimento: 'real' | 'estimada' = 'real'
  idadeAnos = ''
  idadeMeses = ''
  modoGenitor: Record<Papel, ModoGenitor> = { mother: 'interno', father: 'interno' }

  empresaId = ''
  empresas: OpcaoUi[] = []
  enderecos: OpcaoUi[] = []

  resultados: Record<string, OpcaoBusca[]> = {}
  buscando: Record<string, boolean> = {}
  escolhidos: Record<string, OpcaoBusca | null> = {}

  carregandoTela = true
  erroTela = ''
  salvando = false
  recarregando = false
  erroGeral = ''
  errosCampo: Record<string, string> = {}
  errosIdentificador = new Map<number, string>()
  conflitos: ConflitoCampo[] = []
  private idCriacao: string | null = null

  readonly opcoesSexo: OpcaoUi[] = (['MALE', 'FEMALE', 'UNKNOWN'] as Sexo[]).map((valor) => ({ valor, rotulo: valor === 'UNKNOWN' ? 'Indefinido' : ROTULO_SEXO[valor] }))
  readonly opcoesSituacao: OpcaoUi[] = (['ACTIVE', 'INACTIVE', 'DECEASED'] as SituacaoAnimal[]).map((valor) => ({ valor, rotulo: ROTULO_SITUACAO[valor] }))
  readonly opcoesTipoRaca: OpcaoUi[] = [
    { valor: 'DEFINED', rotulo: 'Raça definida' },
    { valor: 'UNDEFINED', rotulo: 'SRD' },
    { valor: 'CROSSBREED', rotulo: ROTULO_TIPO_RACA.CROSSBREED },
  ]
  readonly opcoesNascimento: OpcaoUi[] = [
    { valor: 'real', rotulo: 'Data real' },
    { valor: 'estimada', rotulo: 'Estimada' },
  ]
  readonly opcoesGenitor: OpcaoUi[] = [
    { valor: 'interno', rotulo: 'Animal cadastrado' },
    { valor: 'externo', rotulo: 'Externo' },
  ]
  readonly opcoesTipoId: OpcaoUi[] = (Object.keys(ROTULO_IDENTIFICADOR) as TipoIdentificador[])
    .filter((t) => t !== 'NAME')
    .map((valor) => ({ valor, rotulo: ROTULO_IDENTIFICADOR[valor] }))

  // ---------------------------------------------------------------- derivados

  get animalId(): string {
    return String(this.$route.params.id ?? '')
  }
  get editando(): boolean {
    return this.animalId !== ''
  }
  get ehTutor(): boolean {
    return this.sessao.perfil === 'TUTOR'
  }
  get mostraTutor(): boolean {
    return !this.ehTutor && this.sessao.pode('tutor.verDadosPessoais')
  }
  get mostraGenitores(): boolean {
    return !this.ehTutor
  }
  get tituloPagina(): string {
    return this.editando ? PAGINAS.animalEditar?.titulo ?? 'Editar animal' : PAGINAS.animalNovo?.titulo ?? 'Cadastrar animal'
  }
  get subtitulo(): string {
    return this.editando && this.animalOriginal ? this.animalOriginal.name : 'Preencha os dados do animal. Campos com (obrigatório) precisam de valor.'
  }
  get migalhas(): MigalhaUi[] {
    const base: MigalhaUi[] = [{ rotulo: 'Animais', para: '/animais' }]
    if (this.editando) return [...base, { rotulo: this.animalOriginal?.name ?? 'Animal', para: `/animais/${this.animalId}` }, { rotulo: 'Editar' }]
    return [...base, { rotulo: 'Cadastrar' }]
  }
  get opcoesEspecie(): OpcaoUi[] {
    return (this.catalogo.dados?.species ?? []).map((s) => ({ valor: s.id, rotulo: s.name }))
  }
  get racasDaEspecie() {
    return this.catalogo.racasDaEspecie(this.form.speciesId)
  }
  get opcoesRaca(): OpcaoUi[] {
    return this.racasDaEspecie.map((r) => ({ valor: r.id, rotulo: r.name }))
  }
  get opcoesCor(): OpcaoUi[] {
    return (this.catalogo.dados?.coatColors ?? []).filter((c) => c.speciesId === this.form.speciesId).map((c) => ({ valor: c.id, rotulo: c.name }))
  }
  get opcoesEmpresa(): OpcaoUi[] {
    return this.empresas
  }
  get opcoesEndereco(): OpcaoUi[] {
    return this.enderecos
  }
  get identificadoresAtuais() {
    return this.animalOriginal?.identifiers ?? []
  }
  get textoEstimativa(): string {
    if (!this.form.birthDate) return 'Informe a idade aproximada. O sistema grava uma data estimada, marcada como "estimada".'
    return `Data estimada gravada: ${formatarData(this.form.birthDate)} (estimada).`
  }
  get resumoErros(): { chave: string; texto: string }[] {
    const lista: { chave: string; texto: string }[] = []
    for (const [campo, msg] of Object.entries(this.errosCampo)) {
      const rotulo = (ROTULO_CAMPO_ANIMAL as Record<string, string>)[campo] ?? (campo === 'speciesId' ? 'Espécie' : campo)
      lista.push({ chave: campo, texto: `${rotulo}: ${msg}` })
    }
    this.errosIdentificador.forEach((msg, n) => lista.push({ chave: `identifiers-${n}`, texto: `Identificação ${n + 1}: ${msg}` }))
    return lista
  }

  rotuloTipoId(t: TipoIdentificador): string {
    return ROTULO_IDENTIFICADOR[t]
  }
  rotuloSituacaoId(s: SituacaoIdentificador): string {
    return s === 'ACTIVE' ? 'ativo' : s === 'LOST' ? 'perdido' : 'substituído'
  }
  erro(campo: string): string {
    return this.errosCampo[campo] ?? ''
  }
  erroIdentificador(n: number): string {
    return this.errosIdentificador.get(n) ?? ''
  }

  // ---------------------------------------------------------------- carga

  async mounted(): Promise<void> {
    await this.iniciar()
  }

  async iniciar(): Promise<void> {
    this.carregandoTela = true
    this.erroTela = ''
    try {
      const [animal] = await Promise.all([this.editando ? obterAnimal(this.animalId) : Promise.resolve(null), this.catalogo.carregar(), this.carregarEmpresas()])
      if (!this.catalogo.dados) throw this.catalogo.estado.erro ?? new ProblemaApi({ status: 0 })
      if (animal) await this.preencher(animal)
      else await this.preencherNovo()
    } catch (e) {
      this.erroTela = mensagemDeErro(e)
    } finally {
      this.carregandoTela = false
    }
  }

  private async carregarEmpresas(): Promise<void> {
    const p = await listarEmpresas()
    this.empresas = p.items.map((e) => ({ valor: e.id, rotulo: e.tradeName || e.legalName }))
  }

  private async carregarEnderecos(): Promise<void> {
    if (!this.empresaId) {
      this.enderecos = []
      return
    }
    const p = await listarEnderecos(this.empresaId)
    this.enderecos = p.items.map((e) => ({ valor: e.id, rotulo: e.name }))
  }

  private async preencherNovo(): Promise<void> {
    this.form = formVazio()
    this.identificadores = [{ type: 'MICROCHIP', value: '', appliedAt: '' }]
    if (this.empresas.length === 1) {
      this.empresaId = this.empresas[0].valor
      await this.carregarEnderecos()
      if (this.enderecos.length === 1) this.form.addressId = this.enderecos[0].valor
    }
  }

  private async preencher(a: AnimalDetail): Promise<void> {
    this.animalOriginal = a
    this.form = formDeAnimal(a)
    // `coat.color` vem como código; o PATCH usa o id do catálogo.
    const cor = a.coat.color ? this.catalogo.dados?.coatColors.find((c) => c.code === a.coat.color?.code && c.speciesId === a.species.id) : null
    this.form.coatColorId = cor?.id ?? ''
    this.originalApi = camposApi(this.form)
    this.identificadores = []
    this.modoNascimento = a.birthDateEstimated ? 'estimada' : 'real'
    if (a.birthDateEstimated && a.birthDate) {
      const i = idadeDeData(a.birthDate, hoje())
      this.idadeAnos = String(i.anos)
      this.idadeMeses = String(i.meses)
    }
    this.modoGenitor = { mother: a.motherExternal && !a.mother ? 'externo' : 'interno', father: a.fatherExternal && !a.father ? 'externo' : 'interno' }
    this.escolhidos = {
      mother: a.mother ? { valor: a.mother.id, rotulo: a.mother.name } : null,
      father: a.father ? { valor: a.father.id, rotulo: a.father.name } : null,
      tutor: a.tutor ? { valor: a.tutor.id, rotulo: a.tutor.name } : null,
    }
    this.empresaId = a.address.companyId
    await this.carregarEnderecos()
  }

  async recarregarAnimal(): Promise<void> {
    if (!this.editando) return
    this.recarregando = true
    try {
      const a = await obterAnimal(this.animalId)
      await this.preencher(a)
      this.conflitos = []
      this.errosCampo = {}
      this.erroGeral = ''
      this.layout.mostrarAviso('Cadastro recarregado com os dados atuais.')
    } catch (e) {
      this.erroGeral = mensagemDeErro(e)
    } finally {
      this.recarregando = false
    }
  }

  // ---------------------------------------------------------------- reações do formulário

  @Watch('empresaId')
  async aoTrocarEmpresa(nova: string, antiga: string): Promise<void> {
    if (antiga !== '' && nova !== antiga) this.form.addressId = ''
    try {
      await this.carregarEnderecos()
    } catch {
      this.enderecos = []
    }
  }

  @Watch('form.speciesId')
  aoTrocarEspecie(nova: string, antiga: string): void {
    if (antiga === '' || nova === antiga) return
    this.form.breedId = ''
    this.form.breedOriginIds = []
    this.form.coatColorId = ''
    for (const g of GENITORES) this.limparGenitor(g.papel)
  }

  @Watch('modoNascimento')
  aoTrocarModoNascimento(): void {
    this.form.birthDate = ''
    this.form.birthDateEstimated = this.modoNascimento === 'estimada'
    this.idadeAnos = ''
    this.idadeMeses = ''
  }

  @Watch('idadeAnos')
  aoMudarIdadeAnos(): void {
    this.recalcularEstimativa()
  }

  @Watch('idadeMeses')
  aoMudarIdadeMeses(): void {
    this.recalcularEstimativa()
  }

  private recalcularEstimativa(): void {
    if (this.modoNascimento !== 'estimada') return
    const anos = /^\d{1,2}$/.test(this.idadeAnos.trim()) ? Number(this.idadeAnos) : null
    const meses = this.idadeMeses.trim() === '' ? 0 : /^\d{1,2}$/.test(this.idadeMeses.trim()) ? Number(this.idadeMeses) : null
    if ((anos === null && this.idadeMeses.trim() === '') || meses === null) {
      this.form.birthDate = ''
      return
    }
    this.form.birthDate = dataPorIdade(anos ?? 0, meses, hoje())
    this.form.birthDateEstimated = true
  }

  adicionarIdentificador(): void {
    this.identificadores.push({ type: 'MICROCHIP', value: '', appliedAt: '' })
  }

  trocarModoGenitor(papel: Papel, modo: string): void {
    this.modoGenitor[papel] = modo as ModoGenitor
    if (modo === 'externo') this.limparGenitor(papel)
    else {
      const g = GENITORES.find((x) => x.papel === papel) as ConfigGenitor
      this.form[g.nomeExterno] = ''
      this.form[g.registroExterno] = ''
    }
  }

  async buscarGenitor(papel: Papel, q: string): Promise<void> {
    const g = GENITORES.find((x) => x.papel === papel) as ConfigGenitor
    this.buscando[papel] = true
    try {
      const p = await buscarAnimais(q, this.form.speciesId ? { speciesId: this.form.speciesId } : {})
      this.resultados[papel] = p.items
        .filter((a) => a.sex === g.sexo && a.id !== this.animalId)
        .map((a) => ({ valor: a.id, rotulo: a.name, apoio: a.breed?.name ?? a.species.name }))
    } catch {
      this.resultados[papel] = []
    } finally {
      this.buscando[papel] = false
    }
  }
  escolherGenitor(papel: Papel, o: OpcaoBusca): void {
    this.escolhidos[papel] = o
    if (papel === 'mother') this.form.motherId = o.valor
    else this.form.fatherId = o.valor
  }
  limparGenitor(papel: Papel): void {
    this.escolhidos[papel] = null
    this.resultados[papel] = []
    if (papel === 'mother') this.form.motherId = ''
    else this.form.fatherId = ''
  }

  async buscarTutor(q: string): Promise<void> {
    this.buscando.tutor = true
    try {
      const p = await buscarTutores(q, this.empresaId || undefined)
      this.resultados.tutor = p.items.map((t) => ({ valor: t.id, rotulo: t.name, apoio: t.phone ?? t.email ?? undefined }))
    } catch {
      this.resultados.tutor = []
    } finally {
      this.buscando.tutor = false
    }
  }
  escolherTutor(o: OpcaoBusca): void {
    this.escolhidos.tutor = o
    this.form.tutorId = o.valor
  }
  limparTutor(): void {
    this.escolhidos.tutor = null
    this.resultados.tutor = []
    this.form.tutorId = ''
  }

  // ---------------------------------------------------------------- validação e envio

  private validar(): boolean {
    const e: Record<string, string> = {}
    const f = this.form
    if (f.name.trim() === '') e.name = 'Informe o nome do animal.'
    if (!f.speciesId) e.speciesId = 'Escolha a espécie.'
    if (f.breedKind === 'DEFINED' && !f.breedId) e.breedId = 'Escolha a raça ou use SRD.'
    if (f.breedKind === 'CROSSBREED' && f.breedOriginIds.length < 2) e.breedOriginIds = 'Escolha pelo menos 2 raças.'
    if (!f.addressId) e.addressId = 'Escolha o endereço.'
    if (f.birthDate && f.birthDate > hoje()) e.birthDate = 'A data de nascimento não pode ser futura.'
    if (this.modoNascimento === 'estimada' && this.idadeAnos.trim() === '' && this.idadeMeses.trim() !== '' && !f.birthDate) e.birthDate = 'Informe a idade aproximada.'
    if (this.editando && f.motherId === this.animalId) e.motherId = 'Um animal não pode ser genitor de si mesmo.'
    if (this.editando && f.fatherId === this.animalId) e.fatherId = 'Um animal não pode ser genitor de si mesmo.'
    this.errosCampo = e

    const ids = new Map<number, string>()
    this.identificadores.forEach((i, n) => {
      const m = validarIdentificador(i.type, i.value)
      if (m) ids.set(n, m)
    })
    this.errosIdentificador = ids
    return Object.keys(e).length === 0 && ids.size === 0
  }

  private aplicarErrosDaApi(p: ProblemaApi): void {
    const e: Record<string, string> = {}
    for (const fe of p.erros) {
      if (/^identifiers\[/.test(fe.field)) continue
      if (!(fe.field in e)) e[fe.field] = fe.message
    }
    this.errosCampo = e
    this.errosIdentificador = errosPorIdentificador(p.erros)
    if (Object.keys(e).length === 0 && this.errosIdentificador.size === 0) this.erroGeral = mensagemDeErro(p)
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erroGeral = ''
    this.conflitos = []
    if (!this.validar()) {
      void this.$nextTick(() => document.querySelector<HTMLElement>('[role="alert"]')?.scrollIntoView?.({ block: 'center' }))
      return
    }
    this.salvando = true
    try {
      if (this.editando) await this.salvarEdicao()
      else await this.salvarCriacao()
    } catch (e) {
      this.tratarErro(e)
    } finally {
      this.salvando = false
    }
  }

  private async salvarCriacao(): Promise<void> {
    this.idCriacao ??= uuidV7()
    const corpo = corpoCriacao(this.form, this.identificadores, { id: this.idCriacao, enviarTutor: this.mostraTutor })
    const criado = await criarAnimal(corpo)
    this.layout.mostrarAviso('Animal cadastrado.')
    await this.$router.push(`/animais/${criado.id}`)
  }

  private async salvarEdicao(): Promise<void> {
    const original = this.originalApi
    const animal = this.animalOriginal
    if (!original || !animal) return
    const alteracoes = diffAnimal(original, camposApi(this.form))
    const novos = this.identificadores.filter((i) => i.value.trim() !== '')
    if (Object.keys(alteracoes).length === 0 && novos.length === 0) {
      this.erroGeral = 'Nenhuma alteração para salvar.'
      return
    }
    // Campo apagado vai como `null` (o contrato não diz como limpar um campo: ver lacunas no relatório).
    if (Object.keys(alteracoes).length > 0) await atualizarAnimal(animal.id, { ...alteracoes, baseVersion: animal.version } as unknown as AnimalPatchRequest)
    for (const i of novos) await adicionarIdentificador(animal.id, { id: uuidV7(), type: i.type, value: i.value.trim(), ...(i.appliedAt ? { appliedAt: i.appliedAt } : {}) })
    this.layout.mostrarAviso('Cadastro salvo.')
    await this.$router.push(`/animais/${animal.id}`)
  }

  private tratarErro(e: unknown): void {
    if (e instanceof ProblemaApi && e.status === 409 && e.slug === 'field-conflict') {
      this.conflitos = descreverConflitos(e.erros, camposApi(this.form))
      if (this.conflitos.length === 0) this.erroGeral = 'Este cadastro foi alterado por outra pessoa. Recarregue os dados atuais para continuar.'
      return
    }
    if (e instanceof ProblemaApi && (e.status === 400 || e.status === 409 || e.status === 422) && e.erros.length > 0) {
      this.aplicarErrosDaApi(e)
      // Identificador duplicado: o reenvio precisa de novo id para não ser tratado como repetição.
      this.idCriacao = null
      return
    }
    this.erroGeral = mensagemDeErro(e)
  }

  cancelar(): void {
    void this.$router.push(this.editando ? `/animais/${this.animalId}` : '/animais')
  }
}
</script>

<style scoped>
.com-rodape { padding-bottom: 150px; }
.formulario { display: flex; flex-direction: column; gap: var(--grid-gap); max-width: 720px; }
.secao { display: flex; flex-direction: column; gap: 18px; padding-bottom: 12px; }
.duas { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.grupo { border: 0; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.grupo legend { font-weight: 700; padding: 0; margin-bottom: 6px; }
.marcar { display: flex; align-items: center; gap: 12px; min-height: 44px; }
.marcar input { width: 22px; height: 22px; accent-color: var(--color-pine); }
.apoio { margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); }
.erro-campo { margin: 0; font-size: var(--fs-support); color: var(--color-critical); }
.resumo { margin: 6px 0 0; padding-left: 20px; }
.conflito { display: flex; flex-direction: column; gap: 8px; }
.conflito p { margin: 0; }
.conflito ul { margin: 0; padding-left: 20px; }
.conflito-acoes { display: flex; flex-wrap: wrap; gap: 8px; }
.atuais { margin: 0; padding-left: 20px; display: flex; flex-direction: column; gap: 4px; }
.linha-id { display: grid; grid-template-columns: 200px 1fr auto; gap: 12px; align-items: start; }
.genitor { display: flex; flex-direction: column; gap: 12px; padding-bottom: 8px; }
.rodape-fixo {
  position: fixed; left: var(--sidebar-width); right: 0; bottom: 0; z-index: 5; display: flex; justify-content: flex-end;
  padding: 12px 48px 16px; background: var(--color-ground); box-shadow: 0 -1px 0 var(--color-line);
}
.botoes { display: flex; gap: 10px; }
@media (max-width: 899px) {
  .rodape-fixo { left: 0; padding: 12px 16px 16px; }
  .botoes { display: grid; grid-template-columns: 1fr 1fr; width: 100%; }
  .linha-id { grid-template-columns: 1fr; }
}
</style>
