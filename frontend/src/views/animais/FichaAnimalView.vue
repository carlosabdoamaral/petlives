<template>
  <div class="pagina ficha">
    <Migalhas :migalhas="migalhas" />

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
          :ocupados="ocupados"
          :colapsavel="estreita"
          @reconhecer="reconhecer"
          @resolver="resolver"
          @descartar="abrirDescarte"
          @repetir="carregarAlertas"
        />

        <Abas class="abas" :abas="abas" :model-value="aba" rotulo="Seções da ficha do animal" @update:model-value="trocarAba">
          <AbaHistorico v-if="aba === 'historico'" :key="`h-${animal.id}`" :animal="animal" :pode-corrigir="sessao.pode('registro.corrigir')" @alertas-mudaram="alertasMudaram" />
          <AbaVacinas v-else-if="aba === 'vacinas'" :key="`v-${animal.id}`" :animal="animal" :pode-registrar="sessao.pode('vacina.registrar')" :pode-corrigir="sessao.pode('registro.corrigir')" />
          <AbaReproducao v-else-if="aba === 'reproducao'" :key="`r-${animal.id}`" :animal="animal" :pode-registrar="sessao.pode('reproducao.registrar')" :pode-corrigir="sessao.pode('registro.corrigir')" />
          <AbaPlanoAlimentar v-else-if="aba === 'plano-alimentar'" :key="`p-${animal.id}`" :animal="animal" :pode-prescrever="sessao.pode('plano.prescrever')" :pode-marcar="sessao.pode('plano.marcarExecucao')" :pode-corrigir="sessao.pode('registro.corrigir')" />
          <AbaGenealogia v-else-if="aba === 'genealogia'" :key="`g-${animal.id}`" :animal="animal" />
        </Abas>
      </div>
    </template>

    <ModalDescartarAlerta
      v-if="descartando"
      :alerta="descartando"
      :motivos="motivos"
      :salvando="salvandoDescarte"
      :erro="erroDescarte"
      @fechar="fecharDescarte"
      @confirmar="confirmarDescarte"
    />
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import AlertasAnimal from '@/components/animal/AlertasAnimal.vue'
import CabecalhoAnimal from '@/components/animal/CabecalhoAnimal.vue'
import ModalDescartarAlerta from '@/components/alertas/ModalDescartarAlerta.vue'
import Abas from '@/components/ui/Abas.vue'
import Migalhas from '@/components/ui/Migalhas.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import AbaHistorico from './abas/AbaHistorico.vue'
import AbaVacinas from './abas/AbaVacinas.vue'
import AbaReproducao from './abas/AbaReproducao.vue'
import AbaPlanoAlimentar from './abas/AbaPlanoAlimentar.vue'
import AbaGenealogia from './abas/AbaGenealogia.vue'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { obterAnimal } from '@/services/animais'
import { descartarAlerta, listarAlertasAtivosDoAnimal, reconhecerAlerta, resolverAlerta } from '@/services/alertas'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AnimalDetail } from '@/types/animal'
import type { AlertDto, DadosDescarte } from '@/types/alertaDto'
import type { MotivoDescarte } from '@/types/catalogo'
import type { MigalhaUi } from '@/types/ui'
import { PESO_SEVERIDADE } from '@/types/alerta'
import { ABAS_FICHA, abaDaQuery, type ChaveAbaFicha } from '@/utils/fichaAbas'

/**
 * Ficha do animal (telas 3A/3B, `/animais/:id`): cabeçalho, abas sincronizadas com `?aba=` (router.replace),
 * aside "Alertas ativos" (Admin, Vet e Observador) e as abas Histórico, Vacinas, Reprodução, Plano alimentar e Genealogia.
 * O Observador nunca recebe o tutor (o backend omite; `tutorRedacted`): o cabeçalho esconde o campo.
 * Abaixo de 1200 px (--bp-medium) o aside sobe para antes das abas e fica recolhível; de 1200 a 1399 px ele tem 280 px.
 * Ações de alerta (L4 a L6) com interface otimista, como no Painel: Reconhecer marca a linha na hora; Resolver e Descartar
 * a retiram; se o servidor recusar, a linha volta e um aviso explica. 409 recarrega a lista; erro do descarte fica no modal.
 */
@Component({ components: { Migalhas, AlertasAnimal, CabecalhoAnimal, ModalDescartarAlerta, Abas, Carregando, EstadoErro, AbaHistorico, AbaVacinas, AbaReproducao, AbaPlanoAlimentar, AbaGenealogia } })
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
  /** Ids de alertas com ação em andamento (linhas desativadas). */
  ocupados: string[] = []
  descartando: AlertDto | null = null
  salvandoDescarte = false
  erroDescarte = ''

  estreita = false
  private consulta: MediaQueryList | null = null

  get animalId(): string {
    return String(this.$route.params.id ?? '')
  }
  get aba(): ChaveAbaFicha {
    return abaDaQuery(this.$route.query.aba)
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Animais', para: '/animais' }, { rotulo: this.animal ? this.animal.name : 'Animal' }]
  }
  get veAlertas(): boolean {
    return this.sessao.pode('alerta.ver')
  }
  get motivos(): MotivoDescarte[] {
    return [...(this.catalogo.dados?.dismissReasons ?? [])].sort((a, b) => a.displayOrder - b.displayOrder)
  }

  async mounted(): Promise<void> {
    if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
      this.consulta = window.matchMedia('(max-width: 1199px)')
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

  /** Aplica o efeito otimista, chama o serviço e, se falhar, desfaz. Devolve a mensagem de erro (ou '' se deu certo). */
  private async executar(a: AlertDto, modo: 'atualizar' | 'remover', novoEstado: AlertDto['state'], chamar: () => Promise<AlertDto>, aviso: string, erroNoModal: boolean): Promise<string> {
    if (this.ocupados.includes(a.id)) return 'Já existe uma ação em andamento para este alerta.'
    const indice = this.alertas.findIndex((x) => x.id === a.id)
    const anterior: AlertDto | null = indice >= 0 ? { ...this.alertas[indice] } : null
    if (indice >= 0) {
      if (modo === 'remover') this.alertas.splice(indice, 1)
      else this.alertas[indice] = { ...this.alertas[indice], state: novoEstado }
    }
    this.ocupados.push(a.id)
    try {
      const atualizado = await chamar()
      if (modo === 'atualizar') {
        const i = this.alertas.findIndex((x) => x.id === a.id)
        if (i >= 0) this.alertas[i] = atualizado
      }
      this.layout.mostrarAviso(aviso)
      void this.atualizarAnimalSilencioso()
      return ''
    } catch (e) {
      const mensagem = mensagemDeErro(e)
      if (e instanceof ProblemaApi && e.status === 409) {
        // Outra pessoa já agiu: a lista volta a refletir o servidor.
        void this.carregarAlertas()
        void this.atualizarAnimalSilencioso()
      } else if (anterior) {
        const i = modo === 'remover' ? -1 : this.alertas.findIndex((x) => x.id === a.id)
        if (modo === 'remover') this.alertas.splice(Math.min(indice, this.alertas.length), 0, anterior)
        else if (i >= 0) this.alertas[i] = anterior
      }
      if (!erroNoModal || (e instanceof ProblemaApi && e.status === 409)) this.layout.mostrarAviso(mensagem)
      return mensagem
    } finally {
      this.ocupados = this.ocupados.filter((id) => id !== a.id)
    }
  }

  async reconhecer(a: AlertDto): Promise<void> {
    await this.executar(a, 'atualizar', 'ACKNOWLEDGED', () => reconhecerAlerta(a.id, a.version), 'Alerta reconhecido.', false)
  }

  async resolver(a: AlertDto, nota: string): Promise<void> {
    await this.executar(a, 'remover', 'RESOLVED', () => resolverAlerta(a.id, nota || undefined, a.version), 'Alerta resolvido.', false)
  }

  async abrirDescarte(a: AlertDto): Promise<void> {
    this.erroDescarte = ''
    await this.catalogo.carregar()
    this.descartando = a
  }

  fecharDescarte(): void {
    if (!this.salvandoDescarte) this.descartando = null
  }

  async confirmarDescarte(dados: DadosDescarte): Promise<void> {
    const a = this.descartando
    if (!a || this.salvandoDescarte) return
    this.salvandoDescarte = true
    this.erroDescarte = ''
    const erro = await this.executar(a, 'remover', 'DISMISSED', () => descartarAlerta(a.id, dados.reasonCode, dados.note || undefined, a.version), 'Alerta descartado. O descarte ficou na auditoria.', true)
    this.salvandoDescarte = false
    if (erro) this.erroDescarte = erro
    else this.descartando = null
  }
}
</script>

<style scoped>
.grade { display: grid; grid-template-columns: minmax(0, 1fr) var(--aside-width); gap: var(--grid-gap); align-items: start; }
.grade.sem-lateral { grid-template-columns: minmax(0, 1fr); }
.abas { grid-column: 1; grid-row: 1; min-width: 0; }
/* O aside alinha com o 1º cartão sob a faixa de abas: altura da aba + respiro do painel. */
.lateral { grid-column: 2; grid-row: 1; margin-top: calc(var(--tab-height) + var(--space-6)); }
@media (min-width: 1200px) and (max-width: 1399px) { .grade:not(.sem-lateral) { grid-template-columns: minmax(0, 1fr) 280px; } }
@media (max-width: 1199px) {
  .grade { grid-template-columns: minmax(0, 1fr); gap: var(--space-5); }
  .lateral { grid-column: 1; grid-row: 1; margin-top: 0; }
  .abas { grid-row: 2; }
}
</style>
