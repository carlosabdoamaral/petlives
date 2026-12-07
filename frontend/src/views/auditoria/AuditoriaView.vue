<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />

    <Cartao titulo="Filtros">
      <form class="filtros" novalidate @submit.prevent="aplicar">
        <div class="grade">
          <CampoTexto id-campo="aud-de" rotulo="De" tipo="date" :model-value="de" :erro="erroPeriodo" @update:model-value="(v: string | number | null) => (de = String(v ?? ''))" />
          <CampoTexto id-campo="aud-ate" rotulo="Até" tipo="date" :model-value="ate" @update:model-value="(v: string | number | null) => (ate = String(v ?? ''))" />
          <FiltroSelect id-campo="aud-acao" rotulo="Ação" :opcoes="[{ valor: '', rotulo: 'Todas as ações' }, ...opcoesAcao]" :model-value="acao" @update:model-value="(v: string) => (acao = v)" />
          <FiltroSelect id-campo="aud-entidade" rotulo="Entidade" :opcoes="[{ valor: '', rotulo: 'Todas as entidades' }, ...opcoesEntidade]" :model-value="entidade" @update:model-value="(v: string) => (entidade = v)" />
          <CampoTexto id-campo="aud-entidade-id" rotulo="Identificador do registro" placeholder="UUID do registro" :model-value="entidadeId" :erro="erroEntidadeId" @update:model-value="(v: string | number | null) => (entidadeId = String(v ?? '').trim())" />
          <FiltroSelect id-campo="aud-endereco" rotulo="Endereço" :opcoes="[{ valor: '', rotulo: 'Todos os endereços' }, ...opcoesEndereco]" :model-value="enderecoId" @update:model-value="(v: string) => (enderecoId = v)" />
        </div>
        <div class="usuario">
          <CampoTexto id-campo="aud-busca-usuario" rotulo="Buscar usuário pelo nome" placeholder="Digite parte do nome" :model-value="buscaUsuario" @update:model-value="(v: string | number | null) => buscarUsuario(String(v ?? ''))" />
          <FiltroSelect id-campo="aud-usuario" rotulo="Usuário" :opcoes="[{ valor: '', rotulo: 'Qualquer usuário' }, ...opcoesUsuario]" :model-value="usuarioId" @update:model-value="(v: string) => (usuarioId = v)" />
        </div>
        <div class="acoes">
          <BotaoPl variante="neutra" @click="limpar">Limpar filtros</BotaoPl>
          <BotaoPl tipo="submit" icone="search" :carregando="lista.carregando && !lista.carregado">Filtrar</BotaoPl>
        </div>
      </form>
    </Cartao>

    <Carregando v-if="lista.carregando && lista.itens.length === 0" :quantidade="4" />
    <EstadoErro v-else-if="lista.erro && lista.itens.length === 0" :mensagem="mensagemDeErro(lista.erro)" :correlation-id="lista.erro.correlationId" @repetir="lista.carregarPrimeira()" />
    <EstadoVazio v-else-if="lista.vazio" titulo="Nenhum registro para esses filtros." apoio="Amplie o período ou limpe os filtros." icone="history" />
    <template v-else>
      <p class="total" aria-live="polite">{{ lista.totalCount }} {{ lista.totalCount === 1 ? 'registro' : 'registros' }} no filtro.</p>
      <ListaAuditoria :entradas="lista.itens" />
      <ListaCarregarMais :tem-mais="lista.temMais" :restantes="lista.restantes" :carregando="lista.carregando" :erro="lista.erro && lista.itens.length ? mensagemDeErro(lista.erro) : ''" @carregar="lista.carregarMais()" />
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import ListaAuditoria from '@/components/auditoria/ListaAuditoria.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import { PAGINAS } from '@/data/paginas'
import { OPCOES_ACAO_AUDITORIA, OPCOES_ENTIDADE_AUDITORIA } from '@/data/rotulosAdmin'
import { escopoPortal, usuarios } from '@/services/admin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { auditoria } from '@/services/auditoria'
import type { AddressDto, AuditLogEntryDto, FiltrosAuditoria, UserDto } from '@/types/admin'
import type { OpcaoUi } from '@/types/ui'
import { diasEntre } from '@/utils/formatacao'
import { fimDoDiaSp, inicioDoDiaSp } from '@/utils/periodo'

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i

/**
 * Auditoria (telas.md §3.18, contratos §5.5 L1): somente leitura, só ADMIN, mais recentes primeiro, paginação por cursor.
 * Os filtros viram query da L1; o servidor entrega os valores pessoais já mascarados.
 */
@Component({ components: { BotaoPl, CabecalhoPagina, FiltroSelect, CampoTexto, Cartao, Carregando, EstadoErro, EstadoVazio, ListaAuditoria, ListaCarregarMais } })
export default class AuditoriaView extends Vue {
  readonly titulo: string = PAGINAS.auditoria.titulo
  readonly opcoesAcao: OpcaoUi[] = OPCOES_ACAO_AUDITORIA.map((o) => ({ ...o }))
  readonly opcoesEntidade: OpcaoUi[] = OPCOES_ENTIDADE_AUDITORIA.map((o) => ({ ...o }))
  readonly mensagemDeErro = mensagemDeErro

  lista!: PaginadorCursor<AuditLogEntryDto>
  de = ''
  ate = ''
  acao = ''
  entidade = ''
  entidadeId = ''
  enderecoId = ''
  usuarioId = ''
  buscaUsuario = ''
  usuariosEncontrados: UserDto[] = []
  enderecos: AddressDto[] = []
  erroPeriodo = ''
  erroEntidadeId = ''
  private temporizador: ReturnType<typeof setTimeout> | null = null
  /** Filtros efetivamente aplicados (mudar um campo sem clicar em "Filtrar" não recarrega). */
  private aplicados: FiltrosAuditoria = {}

  get opcoesEndereco(): OpcaoUi[] {
    return this.enderecos.map((a) => ({ valor: a.id, rotulo: a.name }))
  }
  get opcoesUsuario(): OpcaoUi[] {
    return this.usuariosEncontrados.map((u) => ({ valor: u.id, rotulo: u.name }))
  }

  created(): void {
    this.lista = auditoria.paginador(() => this.aplicados)
  }

  mounted(): void {
    void this.lista.carregarPrimeira()
    void escopoPortal.enderecos().then((e) => (this.enderecos = e)).catch(() => undefined)
    this.buscarUsuario('')
  }
  beforeUnmount(): void {
    if (this.temporizador) clearTimeout(this.temporizador)
  }

  buscarUsuario(texto: string): void {
    this.buscaUsuario = texto
    if (this.temporizador) clearTimeout(this.temporizador)
    this.temporizador = setTimeout(async () => {
      try {
        const p = usuarios.paginador(() => ({ q: texto || undefined }))
        await p.carregarPrimeira()
        this.usuariosEncontrados = p.itens
      } catch {
        this.usuariosEncontrados = []
      }
    }, texto ? 300 : 0)
  }

  private validar(): boolean {
    this.erroPeriodo = this.de && this.ate && diasEntre(this.de, this.ate) < 0 ? 'A data final precisa ser igual ou posterior à inicial.' : ''
    this.erroEntidadeId = this.entidadeId && !UUID.test(this.entidadeId) ? 'Informe o identificador completo (UUID).' : ''
    return !this.erroPeriodo && !this.erroEntidadeId
  }

  /** Monta a query da L1 só com o que foi preenchido. */
  private montarFiltros(): FiltrosAuditoria {
    const f: FiltrosAuditoria = {}
    if (this.de) f.from = inicioDoDiaSp(this.de)
    if (this.ate) f.to = fimDoDiaSp(this.ate)
    if (this.acao) f.action = this.acao
    if (this.entidade) f.entity = this.entidade
    if (this.entidadeId) f.entityId = this.entidadeId
    if (this.enderecoId) f.addressId = this.enderecoId
    if (this.usuarioId) f.actorUserId = this.usuarioId
    return f
  }

  aplicar(): void {
    if (!this.validar()) return
    this.aplicados = this.montarFiltros()
    void this.lista.carregarPrimeira()
  }

  limpar(): void {
    this.de = this.ate = this.acao = this.entidade = this.entidadeId = this.enderecoId = this.usuarioId = ''
    this.erroPeriodo = this.erroEntidadeId = ''
    this.aplicados = {}
    void this.lista.carregarPrimeira()
  }
}
</script>

<style scoped>
.filtros { display: flex; flex-direction: column; gap: 16px; }
.grade { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr)); gap: 14px; align-items: end; }
.usuario { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(200px, 100%), 1fr)); gap: 14px; align-items: end; }
.acoes { display: flex; flex-wrap: wrap; gap: 8px; justify-content: flex-end; }
@media (max-width: 899px) { .acoes > :deep(.botao-pl) { flex: 1 1 auto; } }
.total { margin: 0; color: var(--color-ink-2); font-weight: 700; }
</style>
