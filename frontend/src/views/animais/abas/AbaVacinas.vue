<template>
  <Cartao titulo="Vacinas">
    <template v-if="podeRegistrar" #acoes>
      <BotaoPl :tamanho="44" icone="plus" @click="abrir">Registrar vacina</BotaoPl>
    </template>

    <Carregando v-if="carregando" :quantidade="4" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />
    <EstadoVazio v-else-if="vacinas.length === 0" titulo="Nenhuma vacina registrada." apoio="As aplicações registradas aparecem aqui com a próxima dose." icone="file" />
    <div v-else class="rolagem">
      <table class="tabela">
        <caption class="sr-only">Vacinas aplicadas em {{ animal.name }}</caption>
        <thead>
          <tr>
            <th scope="col">Vacina</th><th scope="col">Dose</th><th scope="col">Data</th><th scope="col">Lote</th><th scope="col">Aplicador</th><th scope="col">Próxima dose</th><th v-if="podeCorrigir" scope="col"><span class="sr-only">Ações</span></th>
          </tr>
        </thead>
        <tbody>
          <template v-for="{ vigente: v, originais } in grupos" :key="v.id">
          <tr>
            <th scope="row" class="vacina" data-rotulo="Vacina">{{ v.vaccine.name }}<SeloCorrigida v-if="v.corrected" /></th>
            <td data-rotulo="Dose">{{ v.doseLabel }}</td>
            <td data-rotulo="Data">{{ data(v.authorship.eventAt) }}</td>
            <td data-rotulo="Lote">{{ v.lotNumber }}</td>
            <td data-rotulo="Aplicador">{{ aplicador(v) }}</td>
            <td data-rotulo="Próxima dose">
              <template v-if="v.nextDoseDueDate">
                {{ data(v.nextDoseDueDate) }}
                <span class="prazo" :class="classePrazo(v)"><Icone :nome="iconePrazo(v)" :tamanho="14" /> {{ prazo(v).texto }}</span>
                <span v-if="v.nextDoseAdjusted" class="ajustada">ajustada pelo veterinário</span>
              </template>
              <template v-else>Sem próxima dose</template>
            </td>
            <td v-if="podeCorrigir" data-rotulo="Ações"><BotaoPl variante="texto" :tamanho="40" :aria-label="`Corrigir vacina ${v.vaccine.name}`" @click="abrirCorrecao(v)">Corrigir</BotaoPl></td>
          </tr>
          <tr v-if="v.corrected && v.correctionReason" class="complemento">
            <td :colspan="colunas"><Icone nome="history" :tamanho="14" /> Motivo da correção: {{ v.correctionReason }}</td>
          </tr>
          <tr v-for="o in originais" :key="o.id" class="complemento original" :aria-label="`Versão original preservada de ${o.vaccine.name}`">
            <td :colspan="colunas"><Icone nome="lock" :tamanho="14" /> Versão original, preservada: <s>{{ o.doseLabel }} · lote {{ o.lotNumber }} · {{ data(o.authorship.eventAt) }}</s><template v-if="o.correctionReason"> · {{ o.correctionReason }}</template></td>
          </tr>
          </template>
        </tbody>
      </table>
    </div>

    <ModalCorrigirVacina v-if="corrigindo" :vacina="corrigindo" :doses="opcoesDoseDe(corrigindo)" :nome-animal="animal.name" :salvando="salvandoCorrecao" :erro="erroCorrecao" @fechar="fecharCorrecao" @confirmar="salvarCorrecao" />

    <PainelLateral v-if="aberto" titulo="Registrar vacina" :contexto="`${animal.name} · ${animal.species.name}`" :permite-fechar="!salvando" @fechar="fechar">
      <form id="form-vacina" class="form" novalidate @submit.prevent="salvar">
        <FaixaAviso v-if="erroForm" tom="critico">{{ erroForm }}</FaixaAviso>
        <CampoSelect v-model="vacinaId" rotulo="Vacina" :opcoes="opcoesVacina" placeholder="Escolha a vacina" :obrigatorio="true" :erro="erros.vacina" />
        <ControleSegmentado v-model="tipoDose" :opcoes="opcoesTipoDose" rotulo="Tipo de dose" />
        <CampoSelect v-if="tipoDose === 'SERIES_DOSE'" v-model="protocoloId" rotulo="Dose da série" :opcoes="opcoesDose" placeholder="Escolha a dose" :obrigatorio="true" :erro="erros.dose" />
        <CampoTexto v-model="lote" rotulo="Lote" :obrigatorio="true" :erro="erros.lote" />
        <CampoTexto v-model="validadeLote" rotulo="Validade do lote" tipo="date" :erro="erros.validade" />
        <CampoTexto v-model="fabricante" rotulo="Fabricante (opcional)" />
        <CampoTexto v-model="aplicadaEm" rotulo="Data e hora da aplicação" tipo="datetime-local" :obrigatorio="true" :erro="erros.data" />
        <CampoTexto v-model="proximaDose" rotulo="Próxima dose (opcional)" tipo="date" apoio="Se ficar vazia, o sistema calcula pelo protocolo da vacina. Informe só para ajustar." />
      </form>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="salvando" @click="fechar">Cancelar</BotaoPl>
        <BotaoPl :tamanho="52" :carregando="salvando" @click="salvar">Registrar vacina</BotaoPl>
      </template>
    </PainelLateral>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirVacina from '@/components/animal/ModalCorrigirVacina.vue'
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
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
import { mensagemDeErro } from '@/services/api'
import { corrigirVacinacao, listarVacinasDoAnimal, registrarVacinacao } from '@/services/vacinas'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnimalDetail } from '@/types/animal'
import type { VaccinationCorrectionRequest, VaccinationDto, TipoDose } from '@/types/vacinas'
import type { OpcaoUi } from '@/types/ui'
import type { NomeIcone } from '@/data/icones'
import { classificarPrazo, formatarData, type PrazoClassificado } from '@/utils/formatacao'
import { deInputLocal, paraInputLocal } from '@/utils/afericao'
import { nomeDoAutor } from '@/utils/afericao'
import { uuidV7 } from '@/utils/uuid'
import { agruparVersoes, type ItemComVersoes } from '@/utils/versoes'

/** Aba "Vacinas": lista (V2) e registro (V1, só Veterinário). A próxima dose é calculada pela API, o campo só ajusta. */
@Component({ components: { ModalCorrigirVacina, Cartao, BotaoPl, Carregando, EstadoErro, EstadoVazio, FaixaAviso, Icone, PainelLateral, CampoSelect, CampoTexto, ControleSegmentado, SeloCorrigida } })
export default class AbaVacinas extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail
  @Prop({ type: Boolean, default: false }) readonly podeRegistrar!: boolean
  /** Mostra "Corrigir" (R3): Veterinário e Admin. */
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly catalogo = CatalogoStore.instancia
  readonly layout = LayoutStore.instancia

  vacinas: VaccinationDto[] = []
  carregando = true
  erro = ''

  aberto = false
  salvando = false
  erroForm = ''
  erros: Record<string, string> = {}
  vacinaId = ''
  tipoDose: TipoDose = 'SERIES_DOSE'
  protocoloId = ''
  lote = ''
  validadeLote = ''
  fabricante = ''
  aplicadaEm = paraInputLocal()
  proximaDose = ''
  private idPendente: string | null = null

  corrigindo: VaccinationDto | null = null
  salvandoCorrecao = false
  erroCorrecao = ''

  readonly opcoesTipoDose: OpcaoUi[] = [
    { valor: 'SERIES_DOSE', rotulo: 'Dose da série' },
    { valor: 'BOOSTER', rotulo: 'Reforço' },
  ]

  async mounted(): Promise<void> {
    await this.carregar()
  }

  get vacinasDaEspecie() {
    return (this.catalogo.dados?.vaccines ?? []).filter((v) => v.speciesId === this.animal.species.id)
  }
  get opcoesVacina(): OpcaoUi[] {
    return this.vacinasDaEspecie.map((v) => ({ valor: v.id, rotulo: v.name }))
  }
  /** Versões vigentes; a original, quando vem na mesma lista, aparece sob a correção. */
  get grupos(): ItemComVersoes<VaccinationDto>[] {
    return agruparVersoes(this.vacinas)
  }
  get colunas(): number {
    return this.podeCorrigir ? 7 : 6
  }
  get opcoesDose(): OpcaoUi[] {
    const v = this.vacinasDaEspecie.find((x) => x.id === this.vacinaId)
    return (v?.doses ?? []).map((d) => ({ valor: d.id, rotulo: d.label }))
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.vacinas = await listarVacinasDoAnimal(this.animal.id)
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  data(v: string): string {
    return formatarData(v)
  }
  aplicador(v: VaccinationDto): string {
    return nomeDoAutor(v.responsibleVet)
  }
  prazo(v: VaccinationDto): PrazoClassificado {
    return classificarPrazo(v.nextDoseDueDate as string)
  }
  classePrazo(v: VaccinationDto): string {
    const s = this.prazo(v).severidade
    return s === 'CRITICAL' ? 'critico' : s === 'WARNING' ? 'atencao' : 'info'
  }
  iconePrazo(v: VaccinationDto): NomeIcone {
    const s = this.prazo(v).severidade
    return s === 'CRITICAL' ? 'alert-octagon' : s === 'WARNING' ? 'alert-triangle' : 'info'
  }

  /** Doses do protocolo da vacina no catálogo (para reescolher a dose da série; a vacinação não traz o protocolo). */
  opcoesDoseDe(v: VaccinationDto): OpcaoUi[] {
    const cat = this.vacinasDaEspecie.find((x) => x.id === v.vaccine.id)
    return (cat?.doses ?? []).map((d) => ({ valor: d.id, rotulo: d.label }))
  }

  async abrirCorrecao(v: VaccinationDto): Promise<void> {
    await this.catalogo.carregar()
    this.erroCorrecao = ''
    this.corrigindo = v
  }

  fecharCorrecao(): void {
    if (!this.salvandoCorrecao) this.corrigindo = null
  }

  /** R3: nova versão da vacinação; a original fica preservada no servidor. */
  async salvarCorrecao(corpo: VaccinationCorrectionRequest): Promise<void> {
    const v = this.corrigindo
    if (!v || this.salvandoCorrecao) return
    this.salvandoCorrecao = true
    this.erroCorrecao = ''
    try {
      await corrigirVacinacao(v.id, corpo)
      this.corrigindo = null
      this.layout.mostrarAviso('Correção salva. A versão original foi preservada.')
      await this.carregar()
    } catch (e) {
      this.erroCorrecao = mensagemDeErro(e)
    } finally {
      this.salvandoCorrecao = false
    }
  }

  async abrir(): Promise<void> {
    await this.catalogo.carregar()
    this.aberto = true
    this.erroForm = ''
    this.erros = {}
    this.vacinaId = ''
    this.tipoDose = 'SERIES_DOSE'
    this.protocoloId = ''
    this.lote = ''
    this.validadeLote = ''
    this.fabricante = ''
    this.aplicadaEm = paraInputLocal()
    this.proximaDose = ''
    this.idPendente = null
  }

  fechar(): void {
    if (!this.salvando) this.aberto = false
  }

  validar(): boolean {
    const e: Record<string, string> = {}
    if (!this.vacinaId) e.vacina = 'Escolha a vacina.'
    if (this.tipoDose === 'SERIES_DOSE' && !this.protocoloId) e.dose = 'Escolha a dose da série.'
    if (!this.lote.trim()) e.lote = 'Informe o lote.'
    if (!deInputLocal(this.aplicadaEm)) e.data = 'Informe a data e a hora da aplicação.'
    this.erros = e
    return Object.keys(e).length === 0
  }

  async salvar(): Promise<void> {
    if (this.salvando || !this.validar()) return
    this.salvando = true
    this.erroForm = ''
    // Mesmo id em reenvios do mesmo formulário: o servidor trata como idempotente.
    this.idPendente ??= uuidV7()
    try {
      await registrarVacinacao({
        id: this.idPendente,
        animalId: this.animal.id,
        vaccineId: this.vacinaId,
        doseKind: this.tipoDose,
        doseProtocolId: this.tipoDose === 'SERIES_DOSE' ? this.protocoloId : undefined,
        lotNumber: this.lote.trim(),
        lotExpiryDate: this.validadeLote || undefined,
        manufacturer: this.fabricante.trim() || undefined,
        eventAt: deInputLocal(this.aplicadaEm) as string,
        nextDoseDueDate: this.proximaDose || undefined,
      })
      this.aberto = false
      this.layout.mostrarAviso('Vacina registrada.')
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
.rolagem { overflow-x: auto; padding: 6px; margin: -6px; }
.tabela { width: 100%; border-collapse: collapse; font-size: var(--fs-support); }
.tabela th, .tabela td { text-align: left; padding: 14px 10px; border-bottom: 1px solid var(--color-line); vertical-align: top; }
.tabela thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.vacina { font-weight: 700; display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }
.prazo { display: inline-flex; align-items: center; gap: 4px; margin-left: 8px; padding: 2px 8px; border-radius: 999px; font-size: 12px; font-weight: 700; }
.prazo.critico { background: var(--color-critical-bg); color: var(--color-critical); }
.prazo.atencao { background: var(--color-warning-bg); color: var(--color-warning); }
.prazo.info { background: var(--color-info-bg); color: var(--color-info); }
.complemento td { padding: 6px 10px 14px; font-size: var(--fs-small); color: var(--color-ink-2); }
.complemento.original td { background: var(--color-sand); color: var(--color-ink-3); }
.ajustada { display: block; font-size: var(--fs-small); color: var(--color-ink-3); margin-top: 2px; }
.form { display: flex; flex-direction: column; gap: 18px; }
@media (max-width: 899px) {
  .tabela thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  .tabela, .tabela tbody, .tabela tr, .tabela td, .tabela th { display: block; }
  .tabela tr { padding: 12px 0; border-bottom: 1px solid var(--color-line); }
  .tabela th, .tabela td { border: 0; padding: 4px 0; }
  .tabela td::before { content: attr(data-rotulo) ': '; color: var(--color-ink-3); font-size: var(--fs-small); }
  .prazo { margin-left: 4px; }
}
</style>
