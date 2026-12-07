<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Perfis de acesso e vínculos com empresas e endereços.">
      <template #acoes><BotaoPl :tamanho="48" icone="plus" para="/cadastros/usuarios/novo">Adicionar usuário</BotaoPl></template>
    </CabecalhoPagina>

    <p v-if="aviso" class="sr-only" role="status">{{ aviso }}</p>
    <TabelaCrud
      :colunas="colunas"
      :linhas="lista.itens"
      chave-linha="id"
      rotulo-tabela="Usuários"
      placeholder-busca="Buscar por nome ou e-mail"
      :carregando="lista.carregando && !lista.carregado"
      :erro="lista.erro && !lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :correlation-id="lista.erro ? lista.erro.correlationId : null"
      :mostrar-inativos="mostrarInativos"
      :com-historico="false"
      :tem-mais="lista.temMais"
      :restantes="lista.restantes"
      :carregando-mais="lista.carregando && lista.carregado"
      :erro-mais="lista.erro && lista.carregado ? mensagemDeErro(lista.erro) : ''"
      :total="lista.carregado ? lista.totalCount : null"
      texto-vazio="Nenhum usuário encontrado com esses filtros."
      @buscar="buscar"
      @update:mostrar-inativos="alternarInativos"
      @editar="editar"
      @acao="aoAcionar"
      @carregar-mais="lista.carregarMais()"
      @repetir="recarregar"
    >
      <template #filtros>
        <CampoSelect id-campo="filtro-perfil" rotulo="Perfil" placeholder="Todos os perfis" :opcoes="opcoesPerfil" :model-value="perfilFiltro" @update:model-value="(v: string | null) => filtrarPerfil(v ?? '')" />
      </template>
      <template #celula-profile="{ linha }"><span class="selo-perfil">{{ rotuloPerfil(linha.profile) }}</span></template>
      <template #celula-vinculos="{ linha }">{{ resumo(linha) }}</template>
      <template #celula-status="{ linha }">
        <span class="situacao" :class="linha.status === 'ACTIVE' ? 'ativo' : 'inativo'">
          <Icone :nome="linha.status === 'ACTIVE' ? 'check-circle' : 'x'" :tamanho="16" />
          <span>{{ linha.status === 'ACTIVE' ? 'Ativo' : 'Inativo' }}</span>
        </span>
      </template>
      <template #celula-lastLoginAt="{ linha }">{{ linha.lastLoginAt ? formatarDataHora(linha.lastLoginAt as string) : 'Nunca acessou' }}</template>
      <template #vazio-acao><BotaoPl variante="tonal" :tamanho="44" @click="limparFiltros">Limpar filtros</BotaoPl></template>
    </TabelaCrud>

    <ModalDialogo v-if="alvoInativar" :titulo="`Inativar ${alvoInativar.name}?`" contexto="A pessoa deixa de acessar o PetLives e os acessos abertos são encerrados. Os registros feitos por ela são mantidos." :permite-fechar="!processando" @fechar="alvoInativar = null">
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <template #rodape>
        <BotaoPl variante="neutra" :tamanho="52" :desabilitado="processando" @click="alvoInativar = null">Cancelar</BotaoPl>
        <BotaoPl variante="escura" :tamanho="52" :carregando="processando" @click="confirmarInativar">Inativar usuário</BotaoPl>
      </template>
    </ModalDialogo>
  </div>
</template>

<script lang="ts">
import { reactive } from 'vue'
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import TabelaCrud from '@/components/ui/TabelaCrud.vue'
import { OPCOES_PERFIL, ROTULO_PERFIL } from '@/data/rotulosAdmin'
import { PAGINAS } from '@/data/paginas'
import { usuarios } from '@/services/admin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { mensagemDeAcao } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import type { UserDto } from '@/types/admin'
import type { Perfil } from '@/types/api'
import type { ColunaCrud } from '@/types/ui'
import { formatarDataHora } from '@/utils/formatacao'
import { resumoVinculos } from '@/utils/vinculos'

/** Usuários e vínculos (telas.md §3.15, contratos §5.1 U1, U4, U5). Só ADMIN. Lista por cursor com busca e filtros. */
@Component({ components: { BotaoPl, CabecalhoPagina, CampoSelect, FaixaAviso, Icone, ModalDialogo, TabelaCrud } })
export default class UsuariosView extends Vue {
  readonly titulo: string = PAGINAS.usuarios.titulo
  readonly opcoesPerfil = OPCOES_PERFIL
  readonly formatarDataHora = formatarDataHora
  readonly mensagemDeErro = mensagemDeErro
  readonly colunas: ColunaCrud[] = [
    { chave: 'name', rotulo: 'Nome', titulo: true },
    { chave: 'email', rotulo: 'E-mail' },
    { chave: 'profile', rotulo: 'Perfil' },
    { chave: 'vinculos', rotulo: 'Vínculos' },
    { chave: 'status', rotulo: 'Situação' },
    { chave: 'lastLoginAt', rotulo: 'Último acesso' },
  ]

  lista: PaginadorCursor<UserDto> = usuarios.paginador(() => ({}))
  busca = ''
  perfilFiltro = ''
  mostrarInativos = false
  aviso = ''
  alvoInativar: UserDto | null = null
  processando = false
  erroAcao = ''

  created(): void {
    // O filtro lê o estado atual do componente (não de uma instância temporária do inicializador).
    this.lista = usuarios.paginador(() => ({ q: this.busca || undefined, profile: this.perfilFiltro || undefined, status: this.mostrarInativos ? undefined : 'ACTIVE' }))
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
  filtrarPerfil(valor: string): void {
    this.perfilFiltro = valor
    void this.recarregar()
  }
  alternarInativos(v: boolean): void {
    this.mostrarInativos = v
    void this.recarregar()
  }
  limparFiltros(): void {
    this.busca = ''
    this.perfilFiltro = ''
    this.mostrarInativos = false
    void this.recarregar()
  }

  rotuloPerfil(p: unknown): string {
    return ROTULO_PERFIL[p as Perfil] ?? String(p ?? '—')
  }
  resumo(l: Record<string, unknown>): string {
    return resumoVinculos(l as unknown as UserDto)
  }
  editar(linha: Record<string, unknown>): void {
    void this.$router.push(`/cadastros/usuarios/${encodeURIComponent(String(linha.id))}/editar`)
  }

  aoAcionar(e: { chave: string; linha: Record<string, unknown> }): void {
    const u = e.linha as unknown as UserDto
    if (e.chave === 'inativar') {
      this.erroAcao = ''
      this.alvoInativar = u
    } else if (e.chave === 'reativar') void this.reativar(u)
  }

  async confirmarInativar(): Promise<void> {
    const u = this.alvoInativar
    if (!u || this.processando) return
    this.processando = true
    this.erroAcao = ''
    try {
      await usuarios.inativar(u.id)
      this.alvoInativar = null
      this.aviso = `${u.name} foi inativado.`
      LayoutStore.instancia.mostrarAviso(this.aviso)
      await this.recarregar()
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.processando = false
    }
  }

  async reativar(u: UserDto): Promise<void> {
    try {
      await usuarios.atualizar(u.id, { baseVersion: u.version, status: 'ACTIVE' })
      this.aviso = `${u.name} foi reativado.`
      LayoutStore.instancia.mostrarAviso(this.aviso)
      await this.recarregar()
    } catch (e) {
      LayoutStore.instancia.mostrarAviso(mensagemDeAcao(e))
    }
  }
}
</script>

<style scoped>
.selo-perfil { display: inline-flex; padding: 3px 10px; border-radius: var(--radius-pill); background: var(--color-sand); font-size: 13px; font-weight: 700; }
.situacao { display: inline-flex; align-items: center; gap: 6px; font-weight: 700; font-size: 14px; }
.situacao.ativo { color: var(--color-pine-dark); }
.situacao.inativo { color: var(--color-ink-3); }
</style>
