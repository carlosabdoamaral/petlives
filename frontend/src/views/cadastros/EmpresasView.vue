<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Empresas e os endereços onde os animais ficam.">
      <template #acoes><BotaoPl :tamanho="48" icone="plus" para="/cadastros/empresas/nova">Adicionar empresa</BotaoPl></template>
    </CabecalhoPagina>

    <TabelaCrud
      :colunas="colunas"
      :linhas="lista.itens"
      chave-linha="id"
      campo-rotulo-linha="legalName"
      rotulo-tabela="Empresas"
      placeholder-busca="Buscar por razão social, nome fantasia ou documento"
      :carregando="lista.carregando && !lista.carregado"
      :erro="lista.erro && !lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :correlation-id="lista.erro ? lista.erro.correlationId : null"
      :mostrar-inativos="mostrarInativos"
      :tem-mais="lista.temMais"
      :restantes="lista.restantes"
      :carregando-mais="lista.carregando && lista.carregado"
      :erro-mais="lista.erro && lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :total="lista.carregado ? lista.totalCount : null"
      texto-vazio="Nenhuma empresa encontrada com esses filtros."
      @buscar="buscar"
      @update:mostrar-inativos="alternarInativos"
      @editar="editar"
      @acao="aoAcionar"
      @carregar-mais="lista.carregarMais()"
      @repetir="recarregar"
    >
      <template #celula-legalName="{ linha }">
        <strong>{{ linha.tradeName || linha.legalName }}</strong>
        <span v-if="linha.tradeName" class="apoio bloco">{{ linha.legalName }}</span>
      </template>
      <template #celula-documento="{ linha }">{{ documento(linha) }}</template>
      <template #celula-contato="{ linha }">
        <span class="bloco">{{ linha.contactEmail || '—' }}</span>
        <span v-if="linha.contactPhone" class="apoio bloco">{{ linha.contactPhone }}</span>
      </template>
      <template #celula-status="{ linha }">
        <span class="situacao" :class="linha.status === 'ACTIVE' ? 'ativo' : 'inativo'">
          <Icone :nome="linha.status === 'ACTIVE' ? 'check-circle' : 'x'" :tamanho="16" />
          <span>{{ linha.status === 'ACTIVE' ? 'Ativa' : 'Inativa' }}</span>
        </span>
      </template>
    </TabelaCrud>

    <PainelLateral v-if="historico" :titulo="`Histórico de ${historico.legalName}`" contexto="Quem alterou, quando e o que mudou." @fechar="historico = null">
      <HistoricoCadastro :entradas="entradasHistorico" :carregando="carregandoHistorico" :erro="erroHistorico" @repetir="abrirHistorico(historico)" />
    </PainelLateral>

    <ModalDialogo v-if="alvoInativar" :titulo="`Inativar ${alvoInativar.tradeName || alvoInativar.legalName}?`" contexto="A empresa deixa de aparecer em novos cadastros, mas os registros existentes são mantidos. Só é possível inativar quando não há endereços ativos." :permite-fechar="!processando" @fechar="alvoInativar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoInativar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarInativar">Inativar empresa</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import HistoricoCadastro from '@/components/cadastros/HistoricoCadastro.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import PainelLateral from '@/components/ui/PainelLateral.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import { PAGINAS } from '@/data/paginas'
import { empresas, historicoDe } from '@/services/admin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { mensagemDeAcao } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AuditLogEntryDto, CompanyDto } from '@/types/admin'
import type { ColunaCrud } from '@/types/ui'

/** Empresas e endereços (telas.md §3.14, contratos §5.2 C1 a C5). Lista; criação e edição em página inteira. */
@Component({ components: { BotaoPl, CabecalhoPagina, FaixaAviso, HistoricoCadastro, Icone, ModalDialogo, PainelLateral, TabelaCrud } })
export default class EmpresasView extends Vue {
  readonly titulo: string = PAGINAS.empresas.titulo
  readonly mensagemDeErro = mensagemDeErro
  readonly colunas: ColunaCrud[] = [
    { chave: 'legalName', rotulo: 'Empresa', titulo: true },
    { chave: 'documento', rotulo: 'Documento' },
    { chave: 'contato', rotulo: 'Contato' },
    { chave: 'status', rotulo: 'Situação' },
  ]

  lista: PaginadorCursor<CompanyDto> = empresas.paginador(() => ({}))
  busca = ''
  mostrarInativos = false
  alvoInativar: CompanyDto | null = null
  processando = false
  erroAcao = ''
  historico: CompanyDto | null = null
  entradasHistorico: AuditLogEntryDto[] = []
  carregandoHistorico = false
  erroHistorico = ''

  created(): void {
    this.lista = empresas.paginador(() => ({ q: this.busca || undefined, status: this.mostrarInativos ? undefined : 'ACTIVE' }))
  }
  mounted(): void {
    void this.recarregar()
  }

  recarregar(): Promise<void> {
    return this.lista.carregarPrimeira()
  }
  buscar(texto: string): void {
    this.busca = texto
    void this.recarregar()
  }
  alternarInativos(v: boolean): void {
    this.mostrarInativos = v
    void this.recarregar()
  }
  documento(l: Record<string, unknown>): string {
    return l.documentNumber ? `${l.documentType ?? ''} ${l.documentNumber}`.trim() : '—'
  }
  editar(linha: Record<string, unknown>): void {
    void this.$router.push(`/cadastros/empresas/${encodeURIComponent(String(linha.id))}/editar`)
  }

  aoAcionar(e: { chave: string; linha: Record<string, unknown> }): void {
    const c = e.linha as unknown as CompanyDto
    if (e.chave === 'inativar') {
      this.erroAcao = ''
      this.alvoInativar = c
    } else if (e.chave === 'reativar') void this.reativar(c)
    else if (e.chave === 'historico') void this.abrirHistorico(c)
  }

  async abrirHistorico(c: CompanyDto): Promise<void> {
    this.historico = c
    this.carregandoHistorico = true
    this.erroHistorico = ''
    this.entradasHistorico = []
    try {
      this.entradasHistorico = (await historicoDe('company', c.id)).items
    } catch (e) {
      this.erroHistorico = mensagemDeErro(e)
    } finally {
      this.carregandoHistorico = false
    }
  }

  async confirmarInativar(): Promise<void> {
    const c = this.alvoInativar
    if (!c || this.processando) return
    this.processando = true
    this.erroAcao = ''
    try {
      await empresas.inativar(c.id)
      this.alvoInativar = null
      LayoutStore.instancia.mostrarAviso(`${c.tradeName || c.legalName} foi inativada.`)
      await this.recarregar()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }

  async reativar(c: CompanyDto): Promise<void> {
    try {
      await empresas.atualizar(c.id, { baseVersion: c.version, status: 'ACTIVE' })
      LayoutStore.instancia.mostrarAviso(`${c.tradeName || c.legalName} foi reativada.`)
      await this.recarregar()
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
    }
  }
}
</script>

<style scoped>
.bloco { display: block; }
.situacao { display: inline-flex; align-items: center; gap: 6px; font-weight: 700; font-size: 14px; }
.situacao.ativo { color: var(--color-pine-dark); }
.situacao.inativo { color: var(--color-ink-3); }
</style>
