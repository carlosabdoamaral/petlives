<template>
  <div class="plano">
    <Carregando v-if="carregando" variante="cartao" :quantidade="2" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />
    <template v-else>
      <Cartao titulo="Plano vigente">
        <template v-if="podePrescrever" #acoes>
          <BotaoPl :tamanho="44" icone="plus" @click="abrirVersao">{{ plano ? 'Nova versão do plano' : 'Criar plano' }}</BotaoPl>
        </template>
        <EstadoVazio v-if="!plano" titulo="Este animal ainda não tem plano alimentar." apoio="Quando um veterinário prescrever, o plano e as execuções aparecem aqui." icone="list" />
        <template v-else>
          <p class="versao">Versão {{ versao.versionNumber }} · desde {{ data(versao.validFrom) }} · {{ rotuloObjetivo }}</p>
          <p class="apoio">Prescrito por {{ prescritor }}<span v-if="versao.changeReason"> · motivo: {{ versao.changeReason }}</span></p>
          <p v-if="versao.instructions" class="instrucoes">{{ versao.instructions }}</p>
          <ul class="itens">
            <li v-for="i in versao.items" :key="i.id">
              <strong>{{ i.food.name }}</strong> · {{ numero(i.quantity) }} {{ i.unit }} · {{ i.scheduleTimes.join(', ') }}
              <span v-if="i.notes" class="apoio"> · {{ i.notes }}</span>
            </li>
          </ul>
          <details v-if="plano.versions.length > 1" class="anteriores">
            <summary>Versões anteriores ({{ plano.versions.length - 1 }})</summary>
            <ul>
              <li v-for="v in versoesAnteriores" :key="v.id">Versão {{ v.versionNumber }} · de {{ data(v.validFrom) }}<template v-if="v.effectiveValidTo"> até {{ data(v.effectiveValidTo) }}</template></li>
            </ul>
          </details>
          <p class="nota">Uma nova versão não edita a vigente: a anterior é encerrada e o histórico é preservado.</p>
        </template>
      </Cartao>

      <Cartao v-if="plano" titulo="Aderência">
        <div v-if="aderencia" class="aderencia">
          <span class="percentual display">{{ aderencia.adherencePercent }}%</span>
          <div>
            <p class="aderencia-texto">de aderência nos últimos 7 dias</p>
            <p class="apoio">{{ resumoAderencia }}</p>
          </div>
        </div>
        <p v-else-if="erroAderencia" class="apoio">{{ erroAderencia }}</p>
        <p v-else class="apoio">Calculando…</p>
      </Cartao>

      <Cartao v-if="plano" titulo="Execuções de hoje">
        <FaixaAviso v-if="erroMarcar" tom="critico">{{ erroMarcar }}</FaixaAviso>
        <EstadoVazio v-if="ocorrencias.length === 0" titulo="Nenhuma execução prevista para hoje." icone="calendar" />
        <ul v-else class="checklist">
          <li v-for="o in ocorrencias" :key="chave(o)" class="ocorrencia" :class="{ aberta: ocorrenciaAberta(o) }">
            <div class="linha">
              <span class="marca" :class="`s-${o.state.toLowerCase()}`" aria-hidden="true"><Icone :nome="iconeEstado(o)" :tamanho="18" /></span>
              <div class="textos">
                <span class="rotulo">{{ rotuloOcorrencia(o) }}</span>
                <span class="estado" :class="`e-${o.state.toLowerCase()}`">{{ textoOcorrencia(o) }}<SeloCorrigida v-if="o.execution && o.execution.corrected" class="selo-corrigida" /></span>
                <span v-if="o.execution && o.execution.corrected && o.execution.correctionReason" class="estado motivo">Motivo da correção: {{ o.execution.correctionReason }}</span>
              </div>
              <BotaoPl v-if="podeCorrigir && o.execution" variante="texto" :tamanho="40" :aria-label="`Corrigir marcação de ${rotuloOcorrencia(o)}`" @click="abrirCorrecao(o)">Corrigir</BotaoPl>
              <div v-if="podeMarcar && ocorrenciaAberta(o)" class="marcar">
                <BotaoPl variante="tonal" :tamanho="40" :desabilitado="gravando" @click="marcar(o, 'DONE')">Feito</BotaoPl>
                <BotaoPl variante="neutra" :tamanho="40" :desabilitado="gravando" @click="abrirCampo(o, 'PARTIAL')">Parcial</BotaoPl>
                <BotaoPl variante="texto" :tamanho="40" :desabilitado="gravando" @click="abrirCampo(o, 'NOT_DONE')">Não feito</BotaoPl>
              </div>
            </div>
            <form v-if="campoAberto && campoAberto.chave === chave(o)" class="campo" novalidate @submit.prevent="confirmarCampo(o)">
              <CampoTexto v-if="campoAberto.status === 'PARTIAL'" v-model="campoAberto.texto" :rotulo="`Quantidade oferecida (${o.unit})`" inputmode="decimal" :obrigatorio="true" :erro="campoAberto.erro" />
              <CampoTexto v-else v-model="campoAberto.texto" rotulo="Motivo de não ter sido feito" :obrigatorio="true" :erro="campoAberto.erro" />
              <div class="campo-acoes">
                <BotaoPl tipo="submit" variante="escura" :tamanho="44" :carregando="gravando">Salvar</BotaoPl>
                <BotaoPl variante="texto" :tamanho="44" :desabilitado="gravando" @click="campoAberto = null">Cancelar</BotaoPl>
              </div>
            </form>
          </li>
        </ul>
      </Cartao>
    </template>

    <ModalCorrigirExecucao v-if="corrigindo" :ocorrencia="corrigindo" :nome-animal="animal.name" :salvando="salvandoCorrecao" :erro="erroCorrecao" @fechar="fecharCorrecao" @confirmar="salvarCorrecao" />

    <PainelLateral v-if="aberto" :titulo="plano ? 'Nova versão do plano' : 'Criar plano alimentar'" :contexto="animal.name" :permite-fechar="!salvando" @fechar="fechar">
      <form class="form" novalidate @submit.prevent="salvar">
        <FaixaAviso v-if="erroForm" tom="critico">{{ erroForm }}</FaixaAviso>
        <CampoTexto v-model="form.validFrom" rotulo="Início da vigência" tipo="date" :obrigatorio="true" :erro="erros.validFrom" />
        <CampoSelect v-model="form.goal" rotulo="Objetivo" :opcoes="opcoesObjetivo" :obrigatorio="true" />
        <CampoArea v-model="form.instructions" rotulo="Instruções (opcional)" :linhas="2" />
        <CampoArea v-if="plano" v-model="form.changeReason" rotulo="Motivo da nova versão" :obrigatorio="true" :linhas="2" :erro="erros.changeReason" />
        <fieldset class="itens-form">
          <legend>Itens</legend>
          <div v-for="(i, n) in form.itens" :key="n" class="item-form">
            <CampoSelect v-model="i.foodId" :rotulo="`Alimento ${n + 1}`" :opcoes="opcoesAlimento" placeholder="Escolha o alimento" :obrigatorio="true" :erro="erros[`item.${n}.foodId`]" />
            <div class="duas">
              <CampoTexto v-model="i.quantidade" rotulo="Quantidade" inputmode="decimal" :obrigatorio="true" :erro="erros[`item.${n}.quantidade`]" />
              <CampoSelect v-model="i.unidade" rotulo="Unidade" :opcoes="opcoesUnidade" />
            </div>
            <CampoTexto v-model="i.horarios" rotulo="Horários" placeholder="07:00, 19:00" :obrigatorio="true" :erro="erros[`item.${n}.horarios`]" />
            <CampoTexto v-model="i.notas" rotulo="Observação do item (opcional)" />
            <BotaoPl v-if="form.itens.length > 1" variante="texto" :tamanho="40" @click="form.itens.splice(n, 1)">Remover item {{ n + 1 }}</BotaoPl>
          </div>
          <p v-if="erros.itens" class="erro-campo" role="alert">{{ erros.itens }}</p>
          <BotaoPl variante="neutra" :tamanho="44" icone="plus" @click="form.itens.push(itemVazio())">Adicionar item</BotaoPl>
        </fieldset>
      </form>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="fechar">Cancelar</BotaoPl>
        <BotaoPl :tamanho="52" :carregando="salvando" @click="salvar">{{ plano ? 'Salvar nova versão' : 'Criar plano' }}</BotaoPl>
      </template>
    </PainelLateral>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirExecucao from '@/components/animal/ModalCorrigirExecucao.vue'
import Cartao from '@/components/ui/Cartao.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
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
import { mensagemDeErro } from '@/services/api'
import { corrigirExecucao, criarPlano, criarVersaoDoPlano, listarOcorrencias, listarPlanosDoAnimal, marcarExecucao, obterAderencia } from '@/services/planoAlimentar'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnimalDetail } from '@/types/animal'
import type { AdherenceResponse, FeedingExecutionCorrectionRequest, FeedingOccurrence, FeedingPlanDto, FeedingPlanVersionDto } from '@/types/planoAlimentar'
import type { OpcaoUi } from '@/types/ui'
import type { NomeIcone } from '@/data/icones'
import { nomeDoAutor } from '@/utils/afericao'
import { formatarData, formatarNumero, lerDecimal } from '@/utils/formatacao'
import { ROTULO_OBJETIVO, corpoDaVersao, errosDaVersao, formVersaoVazio, itemVazio, ocorrenciaAberta, rotuloOcorrencia, textoOcorrencia, type FormVersao } from '@/utils/planoAlimentar'
import { uuidV7 } from '@/utils/uuid'

interface CampoAberto {
  chave: string
  status: 'PARTIAL' | 'NOT_DONE'
  texto: string
  erro: string
}

/**
 * Aba "Plano alimentar": versão vigente (F2), aderência (F7), execuções de hoje (F5) com marcação feito/parcial/não feito
 * (F6) e nova versão (F4, só Veterinário; F1 se ainda não há plano). Versão nova nunca edita a vigente.
 */
@Component({ components: { ModalCorrigirExecucao, SeloCorrigida, Cartao, BotaoPl, Carregando, EstadoErro, EstadoVazio, FaixaAviso, Icone, PainelLateral, CampoSelect, CampoTexto, CampoArea } })
export default class AbaPlanoAlimentar extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail
  @Prop({ type: Boolean, default: false }) readonly podePrescrever!: boolean
  @Prop({ type: Boolean, default: false }) readonly podeMarcar!: boolean
  /** Mostra "Corrigir" nas execuções já marcadas (R5): Veterinário e Admin. */
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly catalogo = CatalogoStore.instancia
  readonly layout = LayoutStore.instancia
  readonly itemVazio = itemVazio
  readonly ocorrenciaAberta = ocorrenciaAberta
  readonly rotuloOcorrencia = rotuloOcorrencia
  readonly textoOcorrencia = textoOcorrencia

  planos: FeedingPlanDto[] = []
  ocorrencias: FeedingOccurrence[] = []
  aderencia: AdherenceResponse | null = null
  erroAderencia = ''
  carregando = true
  erro = ''

  campoAberto: CampoAberto | null = null
  gravando = false
  erroMarcar = ''

  aberto = false
  salvando = false
  erroForm = ''
  erros: Record<string, string> = {}
  form: FormVersao = formVersaoVazio()
  private idPendente: string | null = null

  corrigindo: FeedingOccurrence | null = null
  salvandoCorrecao = false
  erroCorrecao = ''

  readonly opcoesObjetivo: OpcaoUi[] = Object.entries(ROTULO_OBJETIVO).map(([valor, rotulo]) => ({ valor, rotulo }))
  readonly opcoesUnidade: OpcaoUi[] = [
    { valor: 'g', rotulo: 'g' },
    { valor: 'kg', rotulo: 'kg' },
    { valor: 'mL', rotulo: 'mL' },
  ]

  async mounted(): Promise<void> {
    await this.carregar()
  }

  get plano(): FeedingPlanDto | null {
    return this.planos.find((p) => p.status === 'ACTIVE') ?? this.planos[0] ?? null
  }
  get versao(): FeedingPlanVersionDto {
    return (this.plano as FeedingPlanDto).currentVersion
  }
  get versoesAnteriores(): FeedingPlanDto['versions'] {
    return (this.plano?.versions ?? []).filter((v) => v.id !== this.versao.id)
  }
  get rotuloObjetivo(): string {
    return ROTULO_OBJETIVO[this.versao.goal] ?? this.versao.goal
  }
  get prescritor(): string {
    return nomeDoAutor(this.versao.prescribedBy)
  }
  get resumoAderencia(): string {
    const a = this.aderencia
    if (!a) return ''
    return `${a.done} feitas, ${a.partial} parciais, ${a.notDone} não feitas e ${a.missing} sem registro de ${a.expected} previstas.`
  }
  get opcoesAlimento(): OpcaoUi[] {
    const sp = this.animal.species.id
    return (this.catalogo.dados?.foods ?? []).filter((f) => f.speciesId === null || f.speciesId === sp).map((f) => ({ valor: f.id, rotulo: f.name }))
  }

  data(v: string): string {
    return formatarData(v)
  }
  numero(n: number): string {
    return formatarNumero(n)
  }
  chave(o: FeedingOccurrence): string {
    return `${o.planItemId}|${o.scheduledAt}`
  }
  iconeEstado(o: FeedingOccurrence): NomeIcone {
    if (o.state === 'DONE') return 'check-circle'
    if (o.state === 'PARTIAL') return 'dot-circle'
    if (o.state === 'NOT_DONE') return 'x'
    return o.state === 'LATE' ? 'alert-triangle' : 'dot-circle'
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.planos = await listarPlanosDoAnimal(this.animal.id)
      if (this.plano) await this.carregarDoDia()
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  private async carregarDoDia(): Promise<void> {
    const plano = this.plano
    if (!plano) return
    const [oc, ad] = await Promise.allSettled([listarOcorrencias(plano.id), obterAderencia({ animalId: this.animal.id })])
    if (oc.status === 'rejected') throw oc.reason
    this.ocorrencias = [...oc.value].sort((a, b) => a.scheduledAt.localeCompare(b.scheduledAt))
    if (ad.status === 'fulfilled') {
      this.aderencia = ad.value
      this.erroAderencia = ''
    } else {
      this.erroAderencia = mensagemDeErro(ad.reason)
    }
  }

  // ---------------------------------------------------------------- execuções (F6)

  private async enviarExecucao(o: FeedingOccurrence, status: 'DONE' | 'PARTIAL' | 'NOT_DONE', extra: { actualQuantity?: number; notDoneReason?: string } = {}): Promise<boolean> {
    this.gravando = true
    this.erroMarcar = ''
    try {
      await marcarExecucao({ id: uuidV7(), planItemId: o.planItemId, scheduledAt: o.scheduledAt, status, eventAt: new Date().toISOString(), ...extra })
      this.layout.mostrarAviso('Execução registrada.')
      await this.carregarDoDia()
      return true
    } catch (e) {
      this.erroMarcar = mensagemDeErro(e)
      return false
    } finally {
      this.gravando = false
    }
  }

  async marcar(o: FeedingOccurrence, status: 'DONE'): Promise<void> {
    await this.enviarExecucao(o, status)
  }

  abrirCampo(o: FeedingOccurrence, status: 'PARTIAL' | 'NOT_DONE'): void {
    this.campoAberto = { chave: this.chave(o), status, texto: '', erro: '' }
  }

  async confirmarCampo(o: FeedingOccurrence): Promise<void> {
    const c = this.campoAberto
    if (!c || this.gravando) return
    if (c.status === 'PARTIAL') {
      const q = lerDecimal(c.texto)
      if (q === null || q < 0) {
        c.erro = 'Informe a quantidade oferecida.'
        return
      }
      if (await this.enviarExecucao(o, 'PARTIAL', { actualQuantity: q })) this.campoAberto = null
    } else {
      if (c.texto.trim() === '') {
        c.erro = 'Informe o motivo.'
        return
      }
      if (await this.enviarExecucao(o, 'NOT_DONE', { notDoneReason: c.texto.trim() })) this.campoAberto = null
    }
  }

  // ---------------------------------------------------------------- correção (R5)

  abrirCorrecao(o: FeedingOccurrence): void {
    this.erroCorrecao = ''
    this.corrigindo = o
  }
  fecharCorrecao(): void {
    if (!this.salvandoCorrecao) this.corrigindo = null
  }

  /** R5: nova versão da execução; a marcação anterior fica preservada no servidor. */
  async salvarCorrecao(corpo: FeedingExecutionCorrectionRequest): Promise<void> {
    const o = this.corrigindo
    if (!o?.execution || this.salvandoCorrecao) return
    this.salvandoCorrecao = true
    this.erroCorrecao = ''
    try {
      await corrigirExecucao(o.execution.id, corpo)
      this.corrigindo = null
      this.layout.mostrarAviso('Correção salva. A marcação anterior foi preservada.')
      await this.carregarDoDia()
    } catch (e) {
      this.erroCorrecao = mensagemDeErro(e)
    } finally {
      this.salvandoCorrecao = false
    }
  }

  // ---------------------------------------------------------------- nova versão (F1/F4)

  async abrirVersao(): Promise<void> {
    await this.catalogo.carregar()
    this.form = formVersaoVazio()
    this.erros = {}
    this.erroForm = ''
    this.idPendente = null
    this.aberto = true
  }
  fechar(): void {
    if (!this.salvando) this.aberto = false
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erros = errosDaVersao(this.form, this.plano !== null)
    if (Object.keys(this.erros).length > 0) return
    this.salvando = true
    this.erroForm = ''
    this.idPendente ??= uuidV7()
    try {
      const versao = corpoDaVersao(this.form, new Date().toISOString(), this.idPendente)
      if (this.plano) await criarVersaoDoPlano(this.plano.id, versao)
      else await criarPlano({ animalId: this.animal.id, version: versao })
      this.aberto = false
      this.layout.mostrarAviso('Plano alimentar salvo.')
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
.plano { display: flex; flex-direction: column; gap: var(--page-gap); min-width: 0; }
.versao { font-size: var(--fs-lead); font-weight: 700; margin: 0 0 4px; }
.apoio { font-size: var(--fs-support); color: var(--color-ink-2); margin: 0; }
.instrucoes { margin: 12px 0 0; }
.itens { margin: 12px 0 0; padding-left: 20px; display: flex; flex-direction: column; gap: 6px; }
.anteriores { margin-top: 12px; font-size: var(--fs-support); }
.anteriores summary { cursor: pointer; font-weight: 700; color: var(--color-pine-dark); min-height: 32px; }
.nota { font-size: var(--fs-small); color: var(--color-ink-2); margin: 12px 0 0; }
.aderencia { display: flex; align-items: center; gap: 20px; flex-wrap: wrap; }
.percentual { font-size: 56px; line-height: 1; }
.aderencia-texto { font-size: var(--fs-lead); margin: 0 0 4px; }
.checklist { list-style: none; margin: 0; padding: 0; }
.ocorrencia { padding: 14px 0; border-bottom: 1px solid var(--color-line); }
.linha { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; }
.marca { width: 32px; height: 32px; border-radius: 50%; display: grid; place-items: center; background: var(--color-sand); color: var(--color-ink-2); flex: none; }
.marca.s-done { background: var(--color-pine-light); color: var(--color-pine-dark); }
.marca.s-late { background: var(--color-warning-bg); color: var(--color-warning); }
.marca.s-not_done { background: var(--color-critical-bg); color: var(--color-critical); }
.textos { display: flex; flex-direction: column; min-width: 0; flex: 1 1 220px; }
.rotulo { font-weight: 700; }
.estado { font-size: var(--fs-support); color: var(--color-ink-2); }
.estado.motivo { color: var(--color-corrected); }
.selo-corrigida { margin-left: 8px; }
.estado.e-late { color: var(--color-warning); font-weight: 700; }
.marcar { display: flex; gap: 4px; flex-wrap: wrap; }
.campo { margin: 12px 0 0 46px; display: flex; flex-direction: column; gap: 10px; max-width: 420px; }
.campo-acoes { display: flex; gap: 8px; }
.form { display: flex; flex-direction: column; gap: 18px; }
.itens-form { border: 0; padding: 0; margin: 0; display: flex; flex-direction: column; gap: 16px; }
.itens-form legend { font-weight: 700; padding: 0; margin-bottom: 4px; }
.item-form { display: flex; flex-direction: column; gap: 12px; padding: 16px; border-radius: var(--radius-field); background: var(--color-sand); }
.duas { display: grid; grid-template-columns: 1fr 120px; gap: 12px; }
.erro-campo { margin: 0; font-size: var(--fs-support); color: var(--color-critical); }
@media (max-width: 899px) { .campo { margin-left: 0; } }
</style>
