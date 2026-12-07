<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />

    <Cartao titulo="Dados de um tutor">
      <p class="apoio">Busque o tutor para exportar seus dados pessoais (JSON) ou anonimizá-lo. As duas ações ficam na auditoria.</p>
      <form class="busca" novalidate @submit.prevent="buscar">
        <CampoTexto id-campo="priv-busca" rotulo="Nome ou e-mail do tutor" :model-value="termo" @update:model-value="(v: string | number | null) => (termo = String(v ?? ''))" />
        <BotaoPl tipo="submit" icone="search" :carregando="buscando">Buscar</BotaoPl>
      </form>
      <p v-if="erroBusca" class="erro" role="alert"><Icone nome="alert-circle" :tamanho="18" /> {{ erroBusca }}</p>

      <p v-if="buscou && resultados.length === 0 && !erroBusca" class="apoio">Nenhum tutor encontrado.</p>
      <ul v-if="resultados.length" class="resultados" aria-label="Tutores encontrados">
        <li v-for="t in resultados" :key="t.id">
          <button type="button" class="tutor" :class="{ ativo: selecionado?.id === t.id }" :aria-pressed="selecionado?.id === t.id" @click="selecionar(t)">
            <span class="nome">{{ t.name }}</span>
            <span class="meta">{{ t.email || 'Sem e-mail' }} · {{ t.animalCount }} {{ t.animalCount === 1 ? 'animal' : 'animais' }}</span>
            <span v-if="t.anonymized" class="selo"><Icone nome="shield" :tamanho="14" /> Anonimizado</span>
          </button>
        </li>
      </ul>
    </Cartao>

    <Cartao v-if="selecionado" :titulo="selecionado.name" class="selecionado">
      <p class="apoio">
        {{ selecionado.email || 'Sem e-mail' }}{{ selecionado.phone ? ` · ${selecionado.phone}` : '' }} · {{ selecionado.animalCount }}
        {{ selecionado.animalCount === 1 ? 'animal vinculado' : 'animais vinculados' }}
      </p>
      <FaixaAviso v-if="selecionado.anonymized" tom="info"><span>Este tutor já foi anonimizado. Não há dados pessoais para exportar.</span></FaixaAviso>
      <FaixaAviso v-if="resultadoAnonimizacao" tom="pinho">
        <span>Tutor anonimizado em {{ formatarDataHora(resultadoAnonimizacao.anonymizedAt) }}.{{ resultadoAnonimizacao.userDeactivated ? ' O acesso dele ao portal foi desativado.' : '' }}</span>
      </FaixaAviso>
      <FaixaAviso v-if="erroAcao" tom="critico"><span>{{ erroAcao }}</span></FaixaAviso>
      <div class="acoes">
        <BotaoPl variante="tonal" icone="download" :carregando="exportando" :desabilitado="selecionado.anonymized" @click="exportar">Exportar dados (JSON)</BotaoPl>
        <BotaoPl variante="escura" icone="shield" :desabilitado="selecionado.anonymized" @click="abrirAnonimizar">Anonimizar tutor</BotaoPl>
      </div>
    </Cartao>

    <Cartao titulo="Exportação para dados">
      <p class="apoio">Envia ao ambiente de dados só o que mudou desde a última exportação, sem dados pessoais. Roda sozinha todos os dias; aqui você pode disparar uma execução agora.</p>
      <FaixaAviso v-if="erroDisparo" tom="critico"><span>{{ erroDisparo }}</span></FaixaAviso>
      <div class="acoes">
        <BotaoPl icone="sync" :carregando="disparando" @click="disparar">Exportar agora</BotaoPl>
        <BotaoPl variante="neutra" @click="exportacoes.carregarPrimeira()">Atualizar lista</BotaoPl>
      </div>
      <Carregando v-if="exportacoes.carregando && !exportacoes.carregado" :quantidade="2" />
      <EstadoErro v-else-if="exportacoes.erro && exportacoes.itens.length === 0" :mensagem="mensagemDeErro(exportacoes.erro)" @repetir="exportacoes.carregarPrimeira()" />
      <EstadoVazio v-else-if="exportacoes.vazio" titulo="Nenhuma exportação executada ainda." icone="file" />
      <template v-else>
        <ListaExportacoes :execucoes="exportacoes.itens" />
        <ListaCarregarMais :tem-mais="exportacoes.temMais" :restantes="exportacoes.restantes" :carregando="exportacoes.carregando" :erro="exportacoes.erro && exportacoes.itens.length ? mensagemDeErro(exportacoes.erro) : ''" @carregar="exportacoes.carregarMais()" />
      </template>
    </Cartao>

    <AnonimizarTutorDialogo v-if="anonimizando && selecionado" :tutor="selecionado" :processando="anonimizandoAgora" :erro="erroAnonimizacao" @confirmar="anonimizar" @fechar="anonimizando = false" />
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import AnonimizarTutorDialogo from '@/components/cadastros/AnonimizarTutorDialogo.vue'
import ListaExportacoes from '@/components/cadastros/ListaExportacoes.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import { PAGINAS } from '@/data/paginas'
import { tutores } from '@/services/admin'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { descreverErro, mensagemDeAcao } from '@/services/erros'
import { exportacoesParaDados, lgpd } from '@/services/lgpd'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AnonymizeRequest, AnonymizeResponse, DataExportRunDto, TutorDto } from '@/types/admin'
import { baixarJson, nomeArquivoSeguro } from '@/utils/download'
import { formatarDataHora, hoje } from '@/utils/formatacao'

/**
 * Privacidade e LGPD (telas.md §3.19, contratos §5.6 P1, P2, X1 a X3). Só ADMIN.
 * Exportar baixa o JSON do titular (P1). Anonimizar (P2) é irreversível e só envia depois de o nome do tutor ser digitado.
 */
@Component({ components: { AnonimizarTutorDialogo, BotaoPl, CabecalhoPagina, CampoTexto, Cartao, Carregando, EstadoErro, EstadoVazio, FaixaAviso, Icone, ListaCarregarMais, ListaExportacoes } })
export default class PrivacidadeView extends Vue {
  readonly titulo: string = PAGINAS.privacidade.titulo
  readonly mensagemDeErro = mensagemDeErro
  readonly formatarDataHora = formatarDataHora

  termo = ''
  buscando = false
  buscou = false
  erroBusca = ''
  resultados: TutorDto[] = []
  selecionado: TutorDto | null = null
  exportando = false
  erroAcao = ''
  anonimizando = false
  anonimizandoAgora = false
  erroAnonimizacao = ''
  resultadoAnonimizacao: AnonymizeResponse | null = null
  exportacoes!: PaginadorCursor<DataExportRunDto>
  disparando = false
  erroDisparo = ''

  created(): void {
    this.exportacoes = exportacoesParaDados.paginador(() => ({}))
  }
  mounted(): void {
    void this.exportacoes.carregarPrimeira()
  }

  async buscar(): Promise<void> {
    if (this.buscando) return
    this.buscando = true
    this.erroBusca = ''
    try {
      this.resultados = (await tutores.buscar(this.termo.trim())).items
      this.buscou = true
    } catch (e) {
      this.erroBusca = mensagemDeErro(e)
    } finally {
      this.buscando = false
    }
  }

  selecionar(t: TutorDto): void {
    this.selecionado = t
    this.erroAcao = ''
    this.resultadoAnonimizacao = null
  }

  async exportar(): Promise<void> {
    const t = this.selecionado
    if (!t || this.exportando) return
    this.exportando = true
    this.erroAcao = ''
    try {
      const dados = await lgpd.exportarDadosDoTutor(t.id)
      baixarJson(nomeArquivoSeguro(['dados-do-tutor', t.id, hoje()], 'json'), dados)
      LayoutStore.instancia.mostrarAviso('Arquivo gerado. A exportação ficou registrada na auditoria.')
    } catch (e) {
      this.erroAcao = mensagemDeAcao(e)
    } finally {
      this.exportando = false
    }
  }

  abrirAnonimizar(): void {
    this.erroAnonimizacao = ''
    this.anonimizando = true
  }

  async anonimizar(pedido: AnonymizeRequest): Promise<void> {
    const t = this.selecionado
    if (!t || this.anonimizandoAgora) return
    this.anonimizandoAgora = true
    this.erroAnonimizacao = ''
    try {
      this.resultadoAnonimizacao = await lgpd.anonimizar(t.id, pedido)
      this.anonimizando = false
      const atualizado = await tutores.obter(t.id).catch(() => ({ ...t, name: 'Tutor anonimizado', phone: null, email: null, anonymized: true }))
      this.selecionado = atualizado
      this.resultados = this.resultados.map((r) => (r.id === atualizado.id ? atualizado : r))
      LayoutStore.instancia.mostrarAviso('Tutor anonimizado.')
    } catch (e) {
      this.erroAnonimizacao = descreverErro(e).geral || mensagemDeAcao(e)
    } finally {
      this.anonimizandoAgora = false
    }
  }

  async disparar(): Promise<void> {
    if (this.disparando) return
    this.disparando = true
    this.erroDisparo = ''
    try {
      await exportacoesParaDados.disparar()
      LayoutStore.instancia.mostrarAviso('Exportação iniciada.')
      await this.exportacoes.carregarPrimeira()
    } catch (e) {
      this.erroDisparo = descreverErro(e).geral || mensagemDeAcao(e)
    } finally {
      this.disparando = false
    }
  }
}
</script>

<style scoped>
.apoio { margin: 0 0 12px; color: var(--color-ink-2); }
.busca { display: flex; flex-wrap: wrap; align-items: flex-end; gap: 12px; }
.busca > :first-child { flex: 1 1 280px; }
.erro { display: flex; gap: 8px; margin: 12px 0 0; color: var(--color-critical); font-weight: 700; }
.resultados { list-style: none; margin: 16px 0 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.tutor { width: 100%; min-height: 56px; text-align: left; display: flex; flex-wrap: wrap; align-items: center; gap: 4px 14px; padding: 10px 16px; border: 0; border-radius: 18px; background: var(--color-ground); color: inherit; font: inherit; cursor: pointer; }
.tutor.ativo { box-shadow: inset 0 0 0 2px var(--color-pine-dark); }
.nome { font-weight: 700; }
.meta { color: var(--color-ink-2); font-size: 14px; }
.selo { display: inline-flex; align-items: center; gap: 4px; padding: 2px 10px; border-radius: var(--radius-pill); background: var(--color-sand); font-size: 13px; font-weight: 700; }
.selecionado, .acoes { display: flex; flex-direction: column; gap: 12px; }
.acoes { flex-direction: row; flex-wrap: wrap; margin: 12px 0; }
</style>
