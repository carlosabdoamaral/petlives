<template>
  <div class="pagina ficha">
    <nav class="migalhas" aria-label="Você está em">
      <RouterLink to="/animais">Animais</RouterLink>
      <span aria-hidden="true"> › </span>
      <span aria-current="page">{{ animal ? animal.name : 'Animal' }}</span>
    </nav>

    <Carregando v-if="carregandoTela" variante="cartao" :quantidade="2" />
    <EstadoErro v-else-if="erroTela" :mensagem="erroTela" :correlation-id="correlacaoErro" @repetir="carregarAnimal" />

    <template v-else-if="animal">
      <CabecalhoAnimal :animal="animal" :pode-atender="sessao.pode('atendimento.registrar')" :pode-editar="sessao.pode('animal.editar')" />

      <div class="grade" :class="{ 'sem-lateral': !veAlertas }">
        <AlertasAnimal
          v-if="veAlertas"
          class="lateral"
          :alertas="alertas"
          :pode-tratar="sessao.pode('alerta.tratar')"
          :carregando="carregandoAlertas"
          :erro="erroAlertas"
          :ocupado-id="ocupadoId"
          :colapsavel="estreita"
          @reconhecer="reconhecer"
          @resolver="abrirAcao($event, 'resolver')"
          @descartar="abrirAcao($event, 'descartar')"
          @repetir="carregarAlertas"
        />

        <Abas class="abas" :abas="abas" :model-value="aba" rotulo="Seções da ficha do animal" @update:model-value="trocarAba">
          <AbaHistorico v-if="aba === 'historico'" :key="`h-${animal.id}`" :animal="animal" :pode-corrigir="sessao.pode('registro.corrigir')" @alertas-mudaram="alertasMudaram" />
          <AbaVacinas v-else-if="aba === 'vacinas'" :key="`v-${animal.id}`" :animal="animal" :pode-registrar="sessao.pode('vacina.registrar')" />
          <AbaReproducao v-else-if="aba === 'reproducao'" :key="`r-${animal.id}`" :animal="animal" :pode-registrar="sessao.pode('reproducao.registrar')" />
          <AbaPlanoAlimentar v-else-if="aba === 'plano-alimentar'" :key="`p-${animal.id}`" :animal="animal" :pode-prescrever="sessao.pode('plano.prescrever')" :pode-marcar="sessao.pode('plano.marcarExecucao')" />
          <AbaGenealogia v-else-if="aba === 'genealogia'" :key="`g-${animal.id}`" :animal="animal" />
        </Abas>
      </div>
    </template>

    <ModalAlerta
      v-if="acao"
      :alerta="acao.alerta"
      :modo="acao.modo"
      :motivos="motivos"
      :salvando="salvandoAcao"
      :erro="erroAcao"
      @fechar="fecharAcao"
      @confirmar="confirmarAcao"
    />
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import AlertasAnimal from '@/components/animal/AlertasAnimal.vue'
import CabecalhoAnimal from '@/components/animal/CabecalhoAnimal.vue'
import ModalAlerta from '@/components/animal/ModalAlerta.vue'
import Abas from '@/components/ui/Abas.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import AbaHistorico from './abas/AbaHistorico.vue'
import AbaVacinas from './abas/AbaVacinas.vue'
import AbaReproducao from './abas/AbaReproducao.vue'
import AbaPlanoAlimentar from './abas/AbaPlanoAlimentar.vue'
import AbaGenealogia from './abas/AbaGenealogia.vue'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { obterAnimal } from '@/services/animais'
import { descartarAlerta, listarAlertasAtivosDoAnimal, reconhecerAlerta, resolverAlerta } from '@/services/registroClinico'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AnimalDetail } from '@/types/animal'
import type { AlertDto } from '@/types/clinico'
import type { MotivoDescarte } from '@/types/catalogo'
import { PESO_SEVERIDADE } from '@/types/alerta'
import { ABAS_FICHA, abaDaQuery, type ChaveAbaFicha } from '@/utils/fichaAbas'

interface AcaoAlerta {
  alerta: AlertDto
  modo: 'resolver' | 'descartar'
}

/**
 * Ficha do animal (telas 3A/3B, `/animais/:id`): cabeçalho, abas sincronizadas com `?aba=` (router.replace),
 * aside "Alertas ativos" (Admin, Vet e Observador) e as abas Histórico, Vacinas, Reprodução, Plano alimentar e Genealogia.
 * O Observador nunca recebe o tutor (o backend omite; `tutorRedacted`): o cabeçalho esconde o campo.
 * Abaixo de 900 px o aside sobe para antes das abas e fica recolhível.
 */
@Component({ components: { RouterLink, AlertasAnimal, CabecalhoAnimal, ModalAlerta, Abas, Carregando, EstadoErro, AbaHistorico, AbaVacinas, AbaReproducao, AbaPlanoAlimentar, AbaGenealogia } })
export default class FichaAnimalView extends Vue {
  readonly sessao = SessaoStore.instancia
  readonly catalogo = CatalogoStore.instancia
  readonly layout = LayoutStore.instancia
  readonly abas = ABAS_FICHA

  animal: AnimalDetail | null = null
  carregandoTela = true
  erroTela = ''
  correlacaoErro: string | null = null

  alertas: AlertDto[] = []
  carregandoAlertas = false
  erroAlertas = ''
  ocupadoId: string | null = null
  acao: AcaoAlerta | null = null
  salvandoAcao = false
  erroAcao = ''

  estreita = false
  private consulta: MediaQueryList | null = null

  get animalId(): string {
    return String(this.$route.params.id ?? '')
  }
  get aba(): ChaveAbaFicha {
    return abaDaQuery(this.$route.query.aba)
  }
  get veAlertas(): boolean {
    return this.sessao.pode('alerta.ver')
  }
  get motivos(): MotivoDescarte[] {
    return this.catalogo.dados?.dismissReasons ?? []
  }

  async mounted(): Promise<void> {
    if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
      this.consulta = window.matchMedia('(max-width: 899px)')
      this.estreita = this.consulta.matches
      this.consulta.addEventListener?.('change', this.aoMudarLargura)
    }
    await this.iniciar()
  }

  beforeUnmount(): void {
    this.consulta?.removeEventListener?.('change', this.aoMudarLargura)
  }

  aoMudarLargura = (e: MediaQueryListEvent): void => {
    this.estreita = e.matches
  }

  @Watch('animalId')
  aoTrocarAnimal(): void {
    void this.iniciar()
  }

  async iniciar(): Promise<void> {
    await this.carregarAnimal()
    if (this.animal && this.veAlertas) await this.carregarAlertas()
  }

  async carregarAnimal(): Promise<void> {
    this.carregandoTela = true
    this.erroTela = ''
    this.correlacaoErro = null
    try {
      this.animal = await obterAnimal(this.animalId)
    } catch (e) {
      this.animal = null
      this.erroTela = mensagemDeErro(e)
      this.correlacaoErro = e instanceof ProblemaApi ? e.correlationId : null
    } finally {
      this.carregandoTela = false
    }
  }

  /** Recarrega o animal sem trocar a tela por "carregando" (contadores de alerta do cabeçalho). */
  private async atualizarAnimalSilencioso(): Promise<void> {
    try {
      this.animal = await obterAnimal(this.animalId)
    } catch {
      // Mantém o que está na tela; o próximo carregamento tenta de novo.
    }
  }

  trocarAba(chave: string): void {
    const proxima = abaDaQuery(chave)
    if (proxima === this.aba && this.$route.query.aba === proxima) return
    void this.$router.replace({ query: { ...this.$route.query, aba: proxima } })
  }

  // ---------------------------------------------------------------- alertas

  async carregarAlertas(): Promise<void> {
    this.carregandoAlertas = true
    this.erroAlertas = ''
    try {
      const p = await listarAlertasAtivosDoAnimal(this.animalId)
      this.alertas = [...p.items].sort((a, b) => PESO_SEVERIDADE[b.severity] - PESO_SEVERIDADE[a.severity] || b.triggeredAt.localeCompare(a.triggeredAt))
    } catch (e) {
      this.erroAlertas = mensagemDeErro(e)
    } finally {
      this.carregandoAlertas = false
    }
  }

  async alertasMudaram(): Promise<void> {
    if (!this.veAlertas) return
    await Promise.all([this.carregarAlertas(), this.atualizarAnimalSilencioso()])
  }

  async reconhecer(a: AlertDto): Promise<void> {
    this.ocupadoId = a.id
    try {
      await reconhecerAlerta(a.id, a.version)
      this.layout.mostrarAviso('Alerta reconhecido.')
      await this.alertasMudaram()
    } catch (e) {
      this.erroAlertas = mensagemDeErro(e)
    } finally {
      this.ocupadoId = null
    }
  }

  async abrirAcao(a: AlertDto, modo: 'resolver' | 'descartar'): Promise<void> {
    this.erroAcao = ''
    if (modo === 'descartar') await this.catalogo.carregar()
    this.acao = { alerta: a, modo }
  }

  fecharAcao(): void {
    if (!this.salvandoAcao) this.acao = null
  }

  async confirmarAcao(dados: { reasonCode: string; note: string }): Promise<void> {
    const a = this.acao
    if (!a || this.salvandoAcao) return
    this.salvandoAcao = true
    this.erroAcao = ''
    try {
      if (a.modo === 'resolver') {
        await resolverAlerta(a.alerta.id, dados.note || undefined)
        this.layout.mostrarAviso('Alerta resolvido.')
      } else {
        await descartarAlerta(a.alerta.id, { reasonCode: dados.reasonCode, note: dados.note || undefined })
        this.layout.mostrarAviso('Alerta descartado. O descarte ficou na auditoria.')
      }
      this.acao = null
      await this.alertasMudaram()
    } catch (e) {
      this.erroAcao = mensagemDeErro(e)
    } finally {
      this.salvandoAcao = false
    }
  }
}
</script>

<style scoped>
.migalhas { font-size: var(--fs-support); color: var(--color-ink-2); }
.migalhas a { color: var(--color-ink-2); }
.migalhas [aria-current] { color: var(--color-ink); font-weight: 700; }
.grade { display: grid; grid-template-columns: minmax(0, 1fr) var(--aside-width); gap: var(--grid-gap); align-items: start; }
.grade.sem-lateral { grid-template-columns: minmax(0, 1fr); }
.abas { grid-column: 1; grid-row: 1; min-width: 0; }
.lateral { grid-column: 2; grid-row: 1; margin-top: 68px; }
@media (max-width: 899px) {
  .grade { grid-template-columns: minmax(0, 1fr); gap: var(--space-5); }
  .lateral { grid-column: 1; grid-row: 1; margin-top: 0; }
  .abas { grid-row: 2; }
}
</style>
