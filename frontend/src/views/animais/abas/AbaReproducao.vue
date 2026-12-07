<template>
  <div class="reproducao">
    <Carregando v-if="carregando" variante="cartao" :quantidade="2" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />
    <template v-else-if="dados">
      <Cartao titulo="Situação reprodutiva">
        <p class="status display">{{ textoStatus.titulo }}</p>
        <p v-if="textoStatus.apoio" class="apoio-status">{{ textoStatus.apoio }}</p>
        <p class="nota"><Icone nome="info" :tamanho="16" /> Status calculado a partir dos eventos.</p>
      </Cartao>

      <Cartao titulo="Eventos">
        <template v-if="podeRegistrar && animal.sex === 'FEMALE'" #acoes>
          <BotaoPl :tamanho="44" icone="plus" @click="abrir">Registrar evento</BotaoPl>
        </template>
        <EstadoVazio v-if="dados.events.length === 0" titulo="Nenhum evento reprodutivo registrado." apoio="Cio, coberturas, diagnósticos e partos aparecem aqui." icone="history" />
        <ul v-else class="eventos">
          <li v-for="{ vigente: e, originais } in grupos" :key="e.id" class="evento">
            <div class="evento-topo">
              <h3>{{ rotulo(e.type) }}</h3>
              <SeloCorrigida v-if="e.corrected" />
              <span class="data">{{ dataHora(e.authorship.eventAt) }}</span>
            </div>
            <p v-if="detalhe(e)" class="detalhe">{{ detalhe(e) }}</p>
            <ul v-if="e.offspring.length" class="filhos" aria-label="Filhotes">
              <li v-for="f in e.offspring" :key="f.id"><RouterLink :to="`/animais/${f.id}`">{{ f.name }}</RouterLink></li>
            </ul>
            <p class="autoria">{{ autoria(e) }}</p>
            <p v-if="e.corrected && e.correctionReason" class="motivo"><Icone nome="history" :tamanho="14" /> Motivo da correção: {{ e.correctionReason }}</p>
            <div v-for="o in originais" :key="o.id" class="original" role="group" :aria-label="`Versão original preservada de ${rotulo(o.type)}`">
              <p class="original-selo"><Icone nome="lock" :tamanho="14" /> Versão original, preservada · {{ dataHora(o.authorship.eventAt) }}</p>
              <p v-if="detalhe(o)" class="original-resumo"><s>{{ detalhe(o) }}</s></p>
            </div>
            <div v-if="podeCorrigir" class="acoes-evento">
              <BotaoPl variante="texto" :tamanho="40" :aria-label="`Corrigir ${rotulo(e.type)}`" @click="abrirCorrecao(e)">Corrigir</BotaoPl>
            </div>
          </li>
        </ul>
      </Cartao>
    </template>

    <ModalCorrigirEvento v-if="corrigindo" :evento="corrigindo" :nome-animal="animal.name" :salvando="salvandoCorrecao" :erro="erroCorrecao" @fechar="fecharCorrecao" @confirmar="salvarCorrecao" />

    <PainelLateral v-if="aberto" titulo="Registrar evento" :contexto="`${animal.name} · ${animal.species.name}`" :permite-fechar="!salvando" @fechar="fechar">
      <form class="form" novalidate @submit.prevent="salvar">
        <FaixaAviso v-if="erroForm" tom="critico">{{ erroForm }}</FaixaAviso>
        <CampoSelect v-model="form.type" rotulo="Tipo de evento" :opcoes="opcoesTipo" :obrigatorio="true" />
        <CampoTexto v-model="form.eventAtLocal" rotulo="Data e hora do evento" tipo="datetime-local" :obrigatorio="true" :erro="erros.data" />

        <template v-if="form.type === 'NATURAL_MATING' || form.type === 'ARTIFICIAL_INSEMINATION'">
          <ControleSegmentado v-model="form.sireModo" :opcoes="opcoesReprodutor" rotulo="Reprodutor" />
          <BuscaSelecao
            v-if="form.sireModo === 'interno'"
            rotulo="Reprodutor cadastrado"
            :opcoes="resultadosReprodutor"
            :selecionado="reprodutorEscolhido"
            :carregando="buscandoReprodutor"
            vazio-texto="Nenhum macho da mesma espécie encontrado."
            @buscar="buscarReprodutor"
            @selecionar="escolherReprodutor"
            @limpar="limparReprodutor"
          />
          <template v-else>
            <CampoTexto v-model="form.sireNomeExterno" rotulo="Nome do reprodutor externo" :obrigatorio="true" :erro="erros.reprodutor" />
            <CampoTexto v-model="form.sireRegistroExterno" rotulo="Registro (opcional)" />
          </template>
          <template v-if="form.type === 'ARTIFICIAL_INSEMINATION'">
            <CampoTexto v-model="form.semen" rotulo="Código do sêmen (opcional)" />
            <CampoTexto v-model="form.tecnico" rotulo="Técnico (opcional)" />
          </template>
        </template>

        <template v-if="form.type === 'PREGNANCY_DIAGNOSIS'">
          <CampoSelect v-model="form.metodo" rotulo="Método" :opcoes="opcoesMetodo" placeholder="Escolha o método" :obrigatorio="true" :erro="erros.metodo" />
          <ControleSegmentado v-model="form.resultado" :opcoes="opcoesResultado" rotulo="Resultado" />
          <p v-if="erros.resultado" class="erro-campo" role="alert">{{ erros.resultado }}</p>
          <CampoTexto v-model="form.idadeGestacional" rotulo="Idade gestacional em dias (opcional)" inputmode="numeric" />
        </template>

        <template v-if="form.type === 'BIRTH'">
          <CampoSelect v-model="form.tipoParto" rotulo="Tipo de parto (opcional)" :opcoes="opcoesParto" placeholder="Não informado" />
          <div class="duas">
            <CampoTexto v-model="form.vivos" rotulo="Nascidos vivos" :obrigatorio="true" inputmode="numeric" :erro="erros.vivos" />
            <CampoTexto v-model="form.natimortos" rotulo="Natimortos" :obrigatorio="true" inputmode="numeric" :erro="erros.natimortos" />
          </div>
          <fieldset class="filhotes">
            <legend>Cadastrar filhotes (opcional)</legend>
            <p class="apoio">Cada filhote vira um animal com mãe, pai, espécie e local herdados e a data do parto como nascimento.</p>
            <div v-for="(f, i) in form.filhotes" :key="i" class="filhote">
              <CampoTexto v-model="f.nome" :rotulo="`Nome do filhote ${i + 1}`" />
              <CampoSelect v-model="f.sexo" :rotulo="`Sexo do filhote ${i + 1}`" :opcoes="opcoesSexo" />
              <BotaoPl variante="texto" :tamanho="40" :aria-label="`Remover filhote ${i + 1}`" @click="form.filhotes.splice(i, 1)">Remover</BotaoPl>
            </div>
            <p v-if="erros.filhotes" class="erro-campo" role="alert">{{ erros.filhotes }}</p>
            <BotaoPl variante="neutra" :tamanho="44" icone="plus" @click="form.filhotes.push({ nome: '', sexo: 'UNKNOWN' })">Adicionar filhote</BotaoPl>
          </fieldset>
        </template>

        <CampoArea v-model="form.nota" rotulo="Observação (opcional)" :linhas="3" />
      </form>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="fechar">Cancelar</BotaoPl>
        <BotaoPl :tamanho="52" :carregando="salvando" @click="salvar">Registrar evento</BotaoPl>
      </template>
    </PainelLateral>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import BuscaSelecao, { type OpcaoBusca } from '@/components/animal/BuscaSelecao.vue'
import ModalCorrigirEvento from '@/components/animal/ModalCorrigirEvento.vue'
import Cartao from '@/components/ui/Cartao.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import PainelLateral from '@/components/ui/PainelLateral.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
import { mensagemDeErro } from '@/services/api'
import { buscarAnimais } from '@/services/animais'
import { corrigirEventoReprodutivo, obterReproducao, registrarEventoReprodutivo } from '@/services/reproducao'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnimalDetail } from '@/types/animal'
import type { AnimalReproductionResponse, ReproductiveEventCorrectionRequest, ReproductiveEventDto, TipoEventoReprodutivo } from '@/types/reproducao'
import type { OpcaoUi } from '@/types/ui'
import { deInputLocal, paraInputLocal } from '@/utils/afericao'
import { formatarDataHoraCurta } from '@/utils/formatacao'
import { ROTULO_EVENTO_REPRODUTIVO, detalheEventoReprodutivo, linhaDeAutoria } from '@/utils/linhaDoTempo'
import { TIPOS_DE_FEMEA, corpoDoEvento, errosDoEvento, formEventoVazio, textoStatusReprodutivo, type FormEvento, type TextoStatus } from '@/utils/reproducao'
import { uuidV7 } from '@/utils/uuid'
import { agruparVersoes, type ItemComVersoes } from '@/utils/versoes'

/** Aba "Reprodução": situação derivada (Q2), eventos e registro de evento (Q1, só Veterinário, só fêmea). */
@Component({ components: { RouterLink, BuscaSelecao, ModalCorrigirEvento, Cartao, BotaoPl, Carregando, EstadoErro, EstadoVazio, FaixaAviso, Icone, PainelLateral, CampoSelect, CampoTexto, CampoArea, ControleSegmentado, SeloCorrigida } })
export default class AbaReproducao extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail
  @Prop({ type: Boolean, default: false }) readonly podeRegistrar!: boolean
  /** Mostra "Corrigir" (R4): Veterinário e Admin. */
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly layout = LayoutStore.instancia

  dados: AnimalReproductionResponse | null = null
  carregando = true
  erro = ''

  aberto = false
  salvando = false
  erroForm = ''
  erros: Record<string, string> = {}
  form: FormEvento = formEventoVazio(paraInputLocal())
  private idPendente: string | null = null

  corrigindo: ReproductiveEventDto | null = null
  salvandoCorrecao = false
  erroCorrecao = ''

  resultadosReprodutor: OpcaoBusca[] = []
  reprodutorEscolhido: OpcaoBusca | null = null
  buscandoReprodutor = false

  readonly opcoesTipo: OpcaoUi[] = TIPOS_DE_FEMEA.map((t) => ({ valor: t, rotulo: ROTULO_EVENTO_REPRODUTIVO[t] }))
  readonly opcoesReprodutor: OpcaoUi[] = [
    { valor: 'interno', rotulo: 'Animal cadastrado' },
    { valor: 'externo', rotulo: 'Externo' },
  ]
  readonly opcoesMetodo: OpcaoUi[] = [
    { valor: 'PALPATION', rotulo: 'Palpação' },
    { valor: 'ULTRASOUND', rotulo: 'Ultrassom' },
    { valor: 'OTHER', rotulo: 'Outro' },
  ]
  readonly opcoesResultado: OpcaoUi[] = [
    { valor: 'POSITIVE', rotulo: 'Positivo' },
    { valor: 'NEGATIVE', rotulo: 'Negativo' },
  ]
  readonly opcoesParto: OpcaoUi[] = [
    { valor: 'EUTOCIC', rotulo: 'Normal (eutócico)' },
    { valor: 'DYSTOCIC', rotulo: 'Com dificuldade (distócico)' },
    { valor: 'CESAREAN', rotulo: 'Cesárea' },
  ]
  readonly opcoesSexo: OpcaoUi[] = [
    { valor: 'FEMALE', rotulo: 'Fêmea' },
    { valor: 'MALE', rotulo: 'Macho' },
    { valor: 'UNKNOWN', rotulo: 'Indefinido' },
  ]

  async mounted(): Promise<void> {
    await this.carregar()
  }

  /** Eventos vigentes; a versão original, quando vem na lista, aparece sob a correção. */
  get grupos(): ItemComVersoes<ReproductiveEventDto>[] {
    return agruparVersoes(this.dados?.events ?? [])
  }
  get textoStatus(): TextoStatus {
    return this.dados ? textoStatusReprodutivo(this.dados.status) : { titulo: '', apoio: '' }
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.dados = await obterReproducao(this.animal.id)
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  rotulo(t: TipoEventoReprodutivo): string {
    return ROTULO_EVENTO_REPRODUTIVO[t] ?? t
  }
  detalhe(e: ReproductiveEventDto): string {
    return detalheEventoReprodutivo(e)
  }
  dataHora(v: string): string {
    return formatarDataHoraCurta(v)
  }
  autoria(e: ReproductiveEventDto): string {
    return linhaDeAutoria({ ...e.authorship, author: e.authorship.author })
  }

  abrirCorrecao(e: ReproductiveEventDto): void {
    this.erroCorrecao = ''
    this.corrigindo = e
  }
  fecharCorrecao(): void {
    if (!this.salvandoCorrecao) this.corrigindo = null
  }

  /** R4: nova versão do evento (sem filhotes); a original fica preservada no servidor. */
  async salvarCorrecao(corpo: ReproductiveEventCorrectionRequest): Promise<void> {
    const e = this.corrigindo
    if (!e || this.salvandoCorrecao) return
    this.salvandoCorrecao = true
    this.erroCorrecao = ''
    try {
      await corrigirEventoReprodutivo(e.id, corpo)
      this.corrigindo = null
      this.layout.mostrarAviso('Correção salva. A versão original foi preservada.')
      await this.carregar()
    } catch (err) {
      this.erroCorrecao = mensagemDeErro(err)
    } finally {
      this.salvandoCorrecao = false
    }
  }

  abrir(): void {
    this.aberto = true
    this.erroForm = ''
    this.erros = {}
    this.form = formEventoVazio(paraInputLocal())
    this.reprodutorEscolhido = null
    this.resultadosReprodutor = []
    this.idPendente = null
  }
  fechar(): void {
    if (!this.salvando) this.aberto = false
  }

  async buscarReprodutor(q: string): Promise<void> {
    this.buscandoReprodutor = true
    try {
      const p = await buscarAnimais(q, { speciesId: this.animal.species.id })
      this.resultadosReprodutor = p.items
        .filter((a) => a.sex === 'MALE' && a.id !== this.animal.id)
        .map((a) => ({ valor: a.id, rotulo: a.name, apoio: a.breed?.name ?? a.species.name }))
    } catch {
      this.resultadosReprodutor = []
    } finally {
      this.buscandoReprodutor = false
    }
  }
  escolherReprodutor(o: OpcaoBusca): void {
    this.reprodutorEscolhido = o
    this.form.sireId = o.valor
  }
  limparReprodutor(): void {
    this.reprodutorEscolhido = null
    this.form.sireId = ''
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erros = errosDoEvento(this.form)
    if (Object.keys(this.erros).length > 0 || !deInputLocal(this.form.eventAtLocal)) return
    this.salvando = true
    this.erroForm = ''
    this.idPendente ??= uuidV7()
    try {
      const criou = this.form.type === 'BIRTH' && this.form.filhotes.some((f) => f.nome.trim() !== '')
      await registrarEventoReprodutivo(corpoDoEvento(this.form, this.animal.id, this.idPendente))
      this.aberto = false
      this.layout.mostrarAviso(criou ? 'Parto registrado e filhotes cadastrados.' : 'Evento registrado.')
      await this.carregar()
    } catch (e) {
      this.idPendente = null
      this.erroForm = mensagemDeErro(e)
    } finally {
      this.salvando = false
    }
  }
}
</script>

<style scoped>
.reproducao { display: flex; flex-direction: column; gap: var(--page-gap); min-width: 0; }
.status { font-size: var(--fs-value-md); line-height: 1.15; margin: 0 0 4px; }
.apoio-status { margin: 0; font-size: var(--fs-lead); color: var(--color-ink-2); }
.nota { display: flex; align-items: center; gap: 8px; margin: 12px 0 0; font-size: var(--fs-small); color: var(--color-ink-2); }
.eventos { list-style: none; margin: 0; padding: 0; }
.evento { padding: 16px 0; border-bottom: 1px solid var(--color-line); display: flex; flex-direction: column; gap: 6px; }
.evento-topo { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.evento-topo h3 { margin: 0; font-size: 18px; }
.data { margin-left: auto; font-size: var(--fs-small); color: var(--color-ink-2); }
.detalhe { margin: 0; font-size: var(--fs-body); }
.filhos { display: flex; flex-wrap: wrap; gap: 8px 16px; list-style: none; margin: 0; padding: 0; }
.filhos a { color: var(--color-pine-dark); font-weight: 700; }
.motivo { display: flex; align-items: center; gap: 6px; margin: 0; font-size: var(--fs-support); color: var(--color-corrected); }
.original { padding: 12px 14px; border-radius: 16px; background: var(--color-sand); display: flex; flex-direction: column; gap: 4px; }
.original-selo { display: flex; align-items: center; gap: 6px; margin: 0; font-size: var(--fs-small); color: var(--color-ink-2); }
.original-resumo { margin: 0; color: var(--color-ink-3); }
.acoes-evento { display: flex; justify-content: flex-end; }
.autoria { margin: 0; font-size: var(--fs-small); color: var(--color-ink-3); }
.form { display: flex; flex-direction: column; gap: 18px; }
.duas { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.filhotes { border: 0; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 12px; }
.filhotes legend { font-weight: 700; padding: 0; margin-bottom: 4px; }
.filhote { display: grid; grid-template-columns: 1fr 140px auto; gap: 8px; align-items: end; }
.apoio { margin: 0; font-size: var(--fs-small); color: var(--color-ink-2); }
.erro-campo { margin: 0; font-size: var(--fs-support); color: var(--color-critical); }
@media (max-width: 899px) { .filhote { grid-template-columns: 1fr; } }
</style>
