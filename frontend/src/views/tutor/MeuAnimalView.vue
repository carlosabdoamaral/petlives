<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="animal ? animal.name : titulo" :subtitulo="subtitulo" :migalhas="migalhas" />

    <Carregando v-if="carregando" variante="cartao" :quantidade="1" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />

    <Abas v-else-if="animal" :abas="abas" :model-value="aba" rotulo="Seções do animal" @update:model-value="trocarAba">
      <Cartao v-if="aba === 'vacinas'">
        <Carregando v-if="vacinas.carregando" :quantidade="3" />
        <EstadoErro v-else-if="vacinas.erro" :mensagem="vacinas.erro" @repetir="carregarVacinas" />
        <ListaVacinasTutor v-else :vacinacoes="vacinas.dados" />
      </Cartao>

      <Cartao v-else-if="aba === 'alimentacao'">
        <Carregando v-if="alimentacao.carregando" :quantidade="3" />
        <EstadoErro v-else-if="alimentacao.erro" :mensagem="alimentacao.erro" @repetir="carregarAlimentacao" />
        <EstadoVazio v-else-if="!plano" titulo="Nenhum plano alimentar vigente." apoio="Quando a clínica registrar o plano, ele aparece aqui." icone="list" />
        <div v-else class="alimentacao">
          <section aria-labelledby="alim-plano">
            <h3 id="alim-plano" class="titulo">Plano em vigor (versão {{ plano.currentVersion.versionNumber }})</h3>
            <p v-if="plano.currentVersion.instructions" class="apoio">{{ plano.currentVersion.instructions }}</p>
            <ul class="itens-plano">
              <li v-for="i in plano.currentVersion.items" :key="i.id">
                <strong>{{ i.food.name }}</strong>: {{ formatarNumero(i.quantity) }} {{ i.unit }} às {{ i.scheduleTimes.join(', ') }}<span v-if="i.notes"> · {{ i.notes }}</span>
              </li>
            </ul>
          </section>
          <section aria-labelledby="alim-hoje">
            <h3 id="alim-hoje" class="titulo">Hoje · {{ resumoHoje.feitas }} de {{ resumoHoje.total }} feitas</h3>
            <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
            <EstadoVazio v-if="alimentacao.ocorrencias.length === 0" titulo="Nenhuma refeição prevista para hoje." icone="list" />
            <ChecklistAlimentar v-else :ocorrencias="alimentacao.ocorrencias" :desabilitado="salvando" @feita="marcarFeita" @registrar="abrirRegistro" @corrigir="abrirCorrecao" />
          </section>
        </div>
      </Cartao>

      <Cartao v-else-if="aba === 'peso'">
        <Carregando v-if="peso.carregando" :quantidade="3" />
        <EstadoErro v-else-if="peso.erro" :mensagem="peso.erro" @repetir="carregarPeso" />
        <TabelaPesoTutor v-else-if="peso.serie" :serie="peso.serie" />
      </Cartao>

      <Cartao v-else>
        <dl class="dados">
          <div><dt>Nome</dt><dd>{{ animal.name }}</dd></div>
          <div><dt>Espécie</dt><dd>{{ animal.species.name }}</dd></div>
          <div><dt>Raça</dt><dd>{{ animal.breed ? animal.breed.name : textoRaca }}</dd></div>
          <div><dt>Sexo</dt><dd>{{ ROTULO_SEXO[animal.sex] ?? animal.sex }}</dd></div>
          <div><dt>Nascimento</dt><dd>{{ animal.birthDate ? `${formatarData(animal.birthDate)}${animal.birthDateEstimated ? ' (estimado)' : ''}` : 'Não informado' }}</dd></div>
          <div><dt>Local</dt><dd>{{ animal.address.name }}</dd></div>
          <div v-if="animal.coat.color"><dt>Pelagem</dt><dd>{{ animal.coat.color.label }}</dd></div>
          <div v-for="i in animal.identifiers" :key="i.id"><dt>{{ i.type }}</dt><dd>{{ i.value }}</dd></div>
        </dl>
        <p class="apoio">Para corrigir algum dado, fale com a clínica.</p>
      </Cartao>
    </Abas>

    <ExecucaoAlimentarDialogo
      v-if="dialogo"
      :ocorrencia="dialogo.ocorrencia"
      :form="form"
      :erros="errosForm"
      :processando="salvando"
      :erro="erroDialogo"
      @update:form="(f: FormExecucao) => (form = f)"
      @confirmar="confirmarDialogo"
      @fechar="dialogo = null"
    />
    <ModalCorrigirExecucao v-if="correcao" :ocorrencia="correcao" :salvando="salvando" :erro="erroDialogo" @fechar="correcao = null" @confirmar="confirmarCorrecao" />
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import ModalCorrigirExecucao from '@/components/animal/ModalCorrigirExecucao.vue'
import ChecklistAlimentar from '@/components/tutor/ChecklistAlimentar.vue'
import ExecucaoAlimentarDialogo from '@/components/tutor/ExecucaoAlimentarDialogo.vue'
import ListaVacinasTutor from '@/components/tutor/ListaVacinasTutor.vue'
import TabelaPesoTutor from '@/components/tutor/TabelaPesoTutor.vue'
import Abas from '@/components/ui/Abas.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import { PAGINAS } from '@/data/paginas'
import { ROTULO_SEXO } from '@/data/rotulosAdmin'
import { mensagemDeErro } from '@/services/api'
import { mensagemDeAcao } from '@/services/erros'
import { tutorArea } from '@/services/tutorArea'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnimalDetalheTutor, FeedingExecutionCorrectionRequest, OcorrenciaAlimentar, PlanoAlimentarTutor, SeriePesoTutor, VacinacaoTutor } from '@/types/tutorArea'
import type { AbaUi, MigalhaUi } from '@/types/ui'
import { formatarData, formatarIdade, formatarNumero, lerDecimal } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'
import { formExecucaoVazio, montarCorrecao, montarExecucao, resumoDoDia, validarExecucao, type ErrosExecucao, type FormExecucao } from '@/utils/tutorArea'

type ChaveAba = 'vacinas' | 'alimentacao' | 'peso' | 'dados'
const ABAS: AbaUi[] = [
  { chave: 'vacinas', rotulo: 'Vacinas' },
  { chave: 'alimentacao', rotulo: 'Plano alimentar' },
  { chave: 'peso', rotulo: 'Peso' },
  { chave: 'dados', rotulo: 'Dados' },
]

/**
 * Ficha simplificada do tutor (telas.md §3.20): vacinas, plano alimentar com checklist do dia, peso e dados.
 * Sem alertas, sem faixas de referência, sem dados de outros animais. Marcar a refeição usa F6; corrigir a própria
 * marcação usa R5 (motivo obrigatório): não existe "desmarcar", o histórico fica guardado.
 */
@Component({ components: { Abas, CabecalhoPagina, Cartao, ChecklistAlimentar, Carregando, EstadoErro, EstadoVazio, ExecucaoAlimentarDialogo, FaixaAviso, ListaVacinasTutor, ModalCorrigirExecucao, TabelaPesoTutor } })
export default class MeuAnimalView extends Vue {
  readonly titulo: string = PAGINAS.meusAnimais.titulo
  readonly abas = ABAS
  readonly ROTULO_SEXO = ROTULO_SEXO
  readonly formatarData = formatarData
  readonly formatarNumero = formatarNumero

  animal: AnimalDetalheTutor | null = null
  carregando = true
  erro = ''
  vacinas: { carregando: boolean; erro: string; dados: VacinacaoTutor[]; carregado: boolean } = { carregando: false, erro: '', dados: [], carregado: false }
  alimentacao: { carregando: boolean; erro: string; planos: PlanoAlimentarTutor[]; ocorrencias: OcorrenciaAlimentar[]; carregado: boolean } = { carregando: false, erro: '', planos: [], ocorrencias: [], carregado: false }
  peso: { carregando: boolean; erro: string; serie: SeriePesoTutor | null; carregado: boolean } = { carregando: false, erro: '', serie: null, carregado: false }

  dialogo: { ocorrencia: OcorrenciaAlimentar } | null = null
  /** Ocorrência cuja marcação está sendo corrigida (R5). */
  correcao: OcorrenciaAlimentar | null = null
  form: FormExecucao = formExecucaoVazio()
  errosForm: ErrosExecucao = {}
  erroDialogo = ''
  erroAcao = ''
  salvando = false

  get idAnimal(): string {
    return String(this.$route.params.id ?? '')
  }
  get aba(): ChaveAba {
    const q = String(this.$route.query.aba ?? '')
    return ABAS.some((a) => a.chave === q) ? (q as ChaveAba) : 'vacinas'
  }
  get subtitulo(): string {
    const a = this.animal
    return a ? `${a.species.name}${a.breed ? ` · ${a.breed.name}` : ''}${a.ageMonths !== null ? ` · ${formatarIdade(a.ageMonths)}` : ''}` : ''
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Meus animais', para: '/meus-animais' }, { rotulo: this.animal?.name ?? 'Animal' }]
  }
  get textoRaca(): string {
    return this.animal?.breedKind === 'CROSSBREED' ? 'Sem raça definida (mistura)' : 'Sem raça definida'
  }
  get plano(): PlanoAlimentarTutor | null {
    return this.alimentacao.planos.find((p) => p.status === 'ACTIVE') ?? null
  }
  get resumoHoje(): { feitas: number; total: number } {
    return resumoDoDia(this.alimentacao.ocorrencias)
  }

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.animal = await tutorArea.animal(this.idAnimal)
      await this.carregarAba()
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  trocarAba(chave: string): void {
    void this.$router.replace({ query: { ...this.$route.query, aba: chave } }).then(() => this.carregarAba())
  }

  private async carregarAba(): Promise<void> {
    if (this.aba === 'vacinas' && !this.vacinas.carregado) await this.carregarVacinas()
    else if (this.aba === 'alimentacao' && !this.alimentacao.carregado) await this.carregarAlimentacao()
    else if (this.aba === 'peso' && !this.peso.carregado) await this.carregarPeso()
  }

  async carregarVacinas(): Promise<void> {
    this.vacinas = { ...this.vacinas, carregando: true, erro: '' }
    try {
      this.vacinas = { carregando: false, erro: '', dados: await tutorArea.vacinacoes(this.idAnimal), carregado: true }
    } catch (e) {
      this.vacinas = { ...this.vacinas, carregando: false, erro: mensagemDeErro(e) }
    }
  }

  async carregarAlimentacao(): Promise<void> {
    this.alimentacao = { ...this.alimentacao, carregando: true, erro: '' }
    try {
      const planos = await tutorArea.planos(this.idAnimal)
      const ativo = planos.find((p) => p.status === 'ACTIVE')
      const ocorrencias = ativo ? await tutorArea.ocorrencias(ativo.id) : []
      this.alimentacao = { carregando: false, erro: '', planos, ocorrencias, carregado: true }
    } catch (e) {
      this.alimentacao = { ...this.alimentacao, carregando: false, erro: mensagemDeErro(e) }
    }
  }

  async carregarPeso(): Promise<void> {
    this.peso = { ...this.peso, carregando: true, erro: '' }
    try {
      this.peso = { carregando: false, erro: '', serie: await tutorArea.seriePeso(this.idAnimal), carregado: true }
    } catch (e) {
      this.peso = { ...this.peso, carregando: false, erro: mensagemDeErro(e) }
    }
  }

  // ------------------------------------------------------------ alimentação

  /** "Feita" marca sem perguntar nada. */
  async marcarFeita(o: OcorrenciaAlimentar): Promise<void> {
    if (this.salvando) return
    this.salvando = true
    this.erroAcao = ''
    try {
      await tutorArea.marcarExecucao(montarExecucao(o, formExecucaoVazio('DONE'), uuidV7(), new Date(), lerDecimal))
      LayoutStore.instancia.mostrarAviso('Refeição marcada como feita.')
      await this.carregarAlimentacao()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
      await this.carregarAlimentacao()
    } finally {
      this.salvando = false
    }
  }

  abrirRegistro(o: OcorrenciaAlimentar): void {
    this.form = formExecucaoVazio('PARTIAL')
    this.errosForm = {}
    this.erroDialogo = ''
    this.dialogo = { ocorrencia: o }
  }

  abrirCorrecao(o: OcorrenciaAlimentar): void {
    this.erroDialogo = ''
    this.correcao = o
  }

  async confirmarDialogo(): Promise<void> {
    const d = this.dialogo
    if (!d || this.salvando) return
    this.errosForm = validarExecucao(this.form, false, lerDecimal)
    if (Object.keys(this.errosForm).length > 0) return
    this.salvando = true
    this.erroDialogo = ''
    try {
      await tutorArea.marcarExecucao(montarExecucao(d.ocorrencia, this.form, uuidV7(), new Date(), lerDecimal))
      this.dialogo = null
      LayoutStore.instancia.mostrarAviso('Refeição registrada.')
      await this.carregarAlimentacao()
    } catch (e) {
      this.erroDialogo = mensagemDeAcao(e)
    } finally {
      this.salvando = false
    }
  }

  /** R5: o tutor corrige a própria marcação; a anterior fica no histórico. */
  async confirmarCorrecao(corpo: FeedingExecutionCorrectionRequest): Promise<void> {
    const o = this.correcao
    if (!o?.execution || this.salvando) return
    this.salvando = true
    this.erroDialogo = ''
    try {
      await tutorArea.corrigirExecucao(o.execution.id, corpo)
      this.correcao = null
      LayoutStore.instancia.mostrarAviso('Correção salva. A marcação anterior ficou no histórico.')
      await this.carregarAlimentacao()
    } catch (e) {
      this.erroDialogo = mensagemDeAcao(e)
    } finally {
      this.salvando = false
    }
  }
}
</script>

<style scoped>
.alimentacao { display: flex; flex-direction: column; gap: 24px; }
.titulo { margin: 0 0 10px; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.apoio { margin: 0 0 10px; color: var(--color-ink-2); }
.itens-plano { margin: 0; padding-left: 20px; display: flex; flex-direction: column; gap: 4px; }
.dados { margin: 0 0 12px; display: grid; grid-template-columns: repeat(auto-fill, minmax(min(220px, 100%), 1fr)); gap: 14px 24px; }
.dados dt { font-size: 13px; font-weight: 700; color: var(--color-ink-2); }
.dados dd { margin: 2px 0 0; font-size: 17px; }
</style>
