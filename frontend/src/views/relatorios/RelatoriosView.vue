<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />

    <FaixaAviso v-if="!podeExportar" tom="info">
      <span>Dados de tutores não são incluídos no seu perfil.</span>
    </FaixaAviso>

    <Cartao titulo="Filtros">
      <form class="filtros" novalidate @submit.prevent="gerar">
        <ControleSegmentado rotulo="Escopo do relatório" :opcoes="opcoesEscopo" :model-value="escopo" @update:model-value="(v: string | null) => trocarEscopo(v)" />

        <CampoSelect v-if="escopo === 'COMPANY'" id-campo="rel-empresa" rotulo="Empresa" obrigatorio placeholder="Selecione a empresa" :opcoes="opcoesEmpresa" :model-value="alvo" :erro="erros.alvo" @update:model-value="(v: string | null) => (alvo = v ?? '')" />
        <CampoSelect v-else-if="escopo === 'ADDRESS'" id-campo="rel-endereco" rotulo="Endereço" obrigatorio placeholder="Selecione o endereço" :opcoes="opcoesEndereco" :model-value="alvo" :erro="erros.alvo" @update:model-value="(v: string | null) => (alvo = v ?? '')" />
        <div v-else class="animal">
          <CampoTexto id-campo="rel-busca-animal" rotulo="Buscar animal pelo nome" placeholder="Digite parte do nome" :model-value="buscaAnimal" @update:model-value="(v: string | number | null) => buscarAnimal(String(v ?? ''))" />
          <CampoSelect id-campo="rel-animal" rotulo="Animal" obrigatorio placeholder="Selecione o animal" :opcoes="opcoesAnimal" :model-value="alvo" :erro="erros.alvo" :apoio="buscandoAnimal ? 'Buscando…' : ''" @update:model-value="(v: string | null) => (alvo = v ?? '')" />
        </div>

        <div class="linha">
          <CampoTexto id-campo="rel-de" rotulo="De" tipo="date" obrigatorio :model-value="de" :erro="erros.periodo" @update:model-value="(v: string | number | null) => (de = String(v ?? ''))" />
          <CampoTexto id-campo="rel-ate" rotulo="Até" tipo="date" obrigatorio :model-value="ate" @update:model-value="(v: string | number | null) => (ate = String(v ?? ''))" />
          <FiltroSelect id-campo="rel-especie" rotulo="Espécie" :opcoes="[{ valor: '', rotulo: 'Todas as espécies' }, ...opcoesEspecie]" :model-value="especie" @update:model-value="(v: string) => (especie = v)" />
        </div>
        <p class="apoio">O período pode ter até {{ MAX_DIAS_RELATORIO }} dias (12 meses).</p>

        <div class="acoes">
          <BotaoPl tipo="submit" icone="file-chart" :carregando="gerando">Gerar relatório</BotaoPl>
        </div>
      </form>
    </Cartao>

    <Carregando v-if="gerando" variante="cartao" :quantidade="2" />
    <EstadoErro v-else-if="erroRelatorio" :mensagem="erroRelatorio" @repetir="gerar" />
    <ResumoRelatorio v-else-if="resumo" :resumo="resumo" />

    <Cartao v-if="podeExportar" titulo="Exportar dados (CSV)" class="exportacao">
      <p class="apoio">
        CSV em UTF-8, separador ponto e vírgula, decimal com vírgula, sem dados pessoais de tutor. Inclui todas as versões de cada registro. A exportação fica na auditoria.
      </p>
      <div class="linha-export">
        <CampoSelect id-campo="rel-tipo" rotulo="Tipo de registro" :opcoes="opcoesTipo" :model-value="tipoExport" @update:model-value="(v: string | null) => (tipoExport = (v || 'MEASUREMENTS') as TipoExportacao)" />
        <BotaoPl icone="download" :carregando="exportando" :desabilitado="!podeExportarEscopo" @click="exportar">Exportar CSV</BotaoPl>
      </div>
      <p v-if="!podeExportarEscopo" class="apoio">Para exportar, escolha o escopo Endereço ou Animal. A exportação por empresa não existe.</p>
      <p v-if="erroExportacao" class="erro" role="alert"><Icone nome="alert-circle" :tamanho="18" /> {{ erroExportacao }}</p>
    </Cartao>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import ResumoRelatorio from '@/components/relatorios/ResumoRelatorio.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import { PAGINAS } from '@/data/paginas'
import { OPCOES_TIPO_EXPORTACAO } from '@/data/rotulosAdmin'
import { escopoPortal } from '@/services/admin'
import { mensagemDeErro } from '@/services/api'
import { lerPacoteCatalogos } from '@/services/catalogosAdmin'
import { relatorios } from '@/services/relatorios'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AddressDto, CompanyRef, ItemCatalogo } from '@/types/admin'
import type { AnimalParaRelatorio, EscopoRelatorio, ReportSummaryResponse, TipoExportacao } from '@/types/relatorios'
import type { OpcaoUi } from '@/types/ui'
import { baixarBlob, nomeArquivoSeguro } from '@/utils/download'
import { hoje } from '@/utils/formatacao'
import { MAX_DIAS_RELATORIO, fimDoDiaSp, inicioDoDiaSp, validarPeriodo } from '@/utils/periodo'
import { mensagemDeAcao } from '@/services/erros'

const dataRelativa = (dias: number): string => {
  const d = new Date()
  d.setDate(d.getDate() - dias)
  return hoje(d)
}

/**
 * Relatórios (telas.md §3.17, contratos §8.4 G1 e G2).
 * O resumo (G1) vale para todos os perfis do portal. A exportação CSV (G2) é de ADMIN e VET: para o Observador
 * o botão nem aparece (o servidor também responde 403) e a tela explica que dados de tutores não são incluídos.
 */
@Component({ components: { BotaoPl, CabecalhoPagina, CampoSelect, FiltroSelect, CampoTexto, Cartao, Carregando, ControleSegmentado, EstadoErro, FaixaAviso, Icone, ResumoRelatorio } })
export default class RelatoriosView extends Vue {
  readonly titulo: string = PAGINAS.relatorios.titulo
  readonly MAX_DIAS_RELATORIO = MAX_DIAS_RELATORIO
  readonly opcoesEscopo: OpcaoUi[] = [
    { valor: 'COMPANY', rotulo: 'Empresa' },
    { valor: 'ADDRESS', rotulo: 'Endereço' },
    { valor: 'ANIMAL', rotulo: 'Animal' },
  ]
  readonly opcoesTipo: OpcaoUi[] = OPCOES_TIPO_EXPORTACAO.map((o) => ({ ...o }))

  escopo: EscopoRelatorio = 'COMPANY'
  alvo = ''
  de = dataRelativa(29)
  ate = hoje()
  especie = ''
  empresas: CompanyRef[] = []
  enderecos: AddressDto[] = []
  especies: ItemCatalogo[] = []
  animais: AnimalParaRelatorio[] = []
  buscaAnimal = ''
  buscandoAnimal = false
  erros = { alvo: '', periodo: '' }
  gerando = false
  resumo: ReportSummaryResponse | null = null
  erroRelatorio = ''
  tipoExport: TipoExportacao = 'MEASUREMENTS'
  exportando = false
  erroExportacao = ''
  private temporizador: ReturnType<typeof setTimeout> | null = null

  /** Observador não exporta (G2 devolve 403 para ele). */
  get podeExportar(): boolean {
    const p = SessaoStore.instancia.perfil
    return p === 'ADMIN' || p === 'VET'
  }
  get podeExportarEscopo(): boolean {
    return this.escopo !== 'COMPANY' && this.alvo !== ''
  }
  get opcoesEmpresa(): OpcaoUi[] {
    return this.empresas.map((e) => ({ valor: e.id, rotulo: e.tradeName || e.legalName }))
  }
  get opcoesEndereco(): OpcaoUi[] {
    const nomes = new Map(this.empresas.map((e) => [e.id, e.tradeName || e.legalName]))
    return this.enderecos.map((a) => ({ valor: a.id, rotulo: nomes.size > 1 ? `${a.name} (${nomes.get(a.companyId) ?? ''})` : a.name }))
  }
  get opcoesAnimal(): OpcaoUi[] {
    return this.animais.map((a) => ({ valor: a.id, rotulo: `${a.name} · ${a.species.name} · ${a.address.name}` }))
  }
  get opcoesEspecie(): OpcaoUi[] {
    return this.especies.map((e) => ({ valor: e.id, rotulo: String(e.name ?? e.code) }))
  }

  mounted(): void {
    void this.carregarOpcoes()
  }
  beforeUnmount(): void {
    if (this.temporizador) clearTimeout(this.temporizador)
  }

  async carregarOpcoes(): Promise<void> {
    try {
      const [empresas, enderecos, pacote] = await Promise.all([escopoPortal.empresas(), escopoPortal.enderecos(), lerPacoteCatalogos()])
      this.empresas = empresas
      this.enderecos = enderecos
      this.especies = Array.isArray(pacote.species) ? (pacote.species as ItemCatalogo[]) : []
      if (empresas.length === 1) this.alvo = empresas[0].id
    } catch (e) {
      this.erroRelatorio = mensagemDeErro(e)
    }
  }

  trocarEscopo(v: string | null): void {
    if (v !== 'COMPANY' && v !== 'ADDRESS' && v !== 'ANIMAL') return
    this.escopo = v
    this.alvo = v === 'COMPANY' && this.empresas.length === 1 ? this.empresas[0].id : ''
    this.erros = { alvo: '', periodo: '' }
    if (v === 'ANIMAL' && this.animais.length === 0) void this.buscarAnimal('')
  }

  buscarAnimal(texto: string): void {
    this.buscaAnimal = texto
    if (this.temporizador) clearTimeout(this.temporizador)
    this.temporizador = setTimeout(async () => {
      this.buscandoAnimal = true
      try {
        this.animais = await relatorios.buscarAnimais(texto)
      } catch (e) {
        this.erros = { ...this.erros, alvo: mensagemDeErro(e) }
      } finally {
        this.buscandoAnimal = false
      }
    }, texto ? 300 : 0)
  }

  private validar(): boolean {
    this.erros = {
      alvo: this.alvo ? '' : this.escopo === 'COMPANY' ? 'Escolha a empresa.' : this.escopo === 'ADDRESS' ? 'Escolha o endereço.' : 'Escolha o animal.',
      periodo: validarPeriodo(this.de, this.ate),
    }
    return !this.erros.alvo && !this.erros.periodo
  }

  async gerar(): Promise<void> {
    if (this.gerando || !this.validar()) return
    this.gerando = true
    this.erroRelatorio = ''
    try {
      this.resumo = await relatorios.resumo({ scope: this.escopo, id: this.alvo, from: inicioDoDiaSp(this.de), to: fimDoDiaSp(this.ate), ...(this.especie ? { speciesId: this.especie } : {}) })
    } catch (e) {
      this.resumo = null
      this.erroRelatorio = mensagemDeErro(e)
    } finally {
      this.gerando = false
    }
  }

  async exportar(): Promise<void> {
    if (this.exportando || !this.podeExportar || !this.podeExportarEscopo || !this.validar()) return
    this.exportando = true
    this.erroExportacao = ''
    try {
      const blob = await relatorios.exportarCsv({
        kind: this.tipoExport,
        from: inicioDoDiaSp(this.de),
        to: fimDoDiaSp(this.ate),
        ...(this.escopo === 'ADDRESS' ? { addressId: this.alvo } : { animalId: this.alvo }),
      })
      baixarBlob(nomeArquivoSeguro(['petlives', this.tipoExport, this.de, this.ate], 'csv'), blob)
    } catch (e) {
      this.erroExportacao = mensagemDeAcao(e)
    } finally {
      this.exportando = false
    }
  }

}
</script>

<style scoped>
.filtros { display: flex; flex-direction: column; gap: 16px; }
.linha { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr)); gap: 14px; align-items: end; }
.animal { display: flex; flex-direction: column; gap: 14px; }
.apoio { margin: 0; color: var(--color-ink-2); font-size: 15px; }
.acoes { display: flex; justify-content: flex-end; }
@media (max-width: 899px) { .acoes > :deep(.botao-pl) { flex: 1 1 auto; } }
.exportacao { display: flex; flex-direction: column; gap: 12px; }
.linha-export { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 14px; }
.linha-export > :first-child { flex: 1 1 280px; }
.erro { display: flex; gap: 8px; margin: 0; color: var(--color-critical); font-weight: 700; }
</style>
