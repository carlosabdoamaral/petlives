<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Busque por nome, identificação ou tutor e filtre por local e espécie.">
      <template v-if="sessao.pode('animal.cadastrar')" #acoes>
        <BotaoPl :tamanho="52" icone="plus" para="/animais/novo">Cadastrar animal</BotaoPl>
      </template>
    </CabecalhoPagina>

    <Cartao tag="section">
      <form class="filtros" role="search" aria-label="Buscar animais" @submit.prevent="buscarAgora">
        <CampoTexto v-model="busca" class="busca" rotulo="Buscar" tipo="search" :placeholder="placeholderBusca" autocomplete="off" />
        <GrupoFiltros :ativos="[local, especie, situacao !== 'ACTIVE'].filter(Boolean).length">
          <FiltroSelect v-model="local" rotulo="Local" :opcoes="opcoesLocal" />
          <FiltroSelect v-model="especie" rotulo="Espécie" :opcoes="opcoesEspecie" />
          <FiltroSelect :model-value="situacao" rotulo="Situação" :opcoes="opcoesSituacao" @update:model-value="(v: string) => (situacao = v as SituacaoAnimal)" />
        </GrupoFiltros>
      </form>
      <p v-if="paginador.carregado && !paginador.vazio" class="total" aria-live="polite">{{ textoTotal }}</p>

      <Carregando v-if="paginador.carregando && !paginador.carregado" :quantidade="6" />
      <EstadoErro v-else-if="paginador.erro && paginador.itens.length === 0" :mensagem="mensagemErro" @repetir="recarregar" />
      <EstadoVazio v-else-if="paginador.vazio && temFiltro" titulo="Nenhum animal encontrado." apoio="Tente outro nome ou limpe os filtros.">
        <template #acao><BotaoPl variante="tonal" :tamanho="48" @click="limparFiltros">Limpar filtros</BotaoPl></template>
      </EstadoVazio>
      <EstadoVazio v-else-if="paginador.vazio" titulo="Nenhum animal cadastrado ainda." apoio="Os animais dentro do seu escopo aparecem aqui.">
        <template v-if="sessao.pode('animal.cadastrar')" #acao>
          <BotaoPl :tamanho="48" icone="plus" para="/animais/novo">Cadastrar animal</BotaoPl>
        </template>
      </EstadoVazio>
      <div v-else class="rolagem" role="region" tabindex="0" aria-label="Tabela de animais">
        <table class="tabela">
          <caption class="sr-only">Animais ({{ paginador.totalCount }} no total)</caption>
          <thead>
            <tr>
              <th scope="col">Nome</th><th scope="col">Espécie · raça</th><th scope="col">Sexo</th><th scope="col">Idade</th><th scope="col">Local</th><th scope="col">Alertas</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="a in paginador.itens" :key="a.id">
              <th scope="row" class="celula-nome" data-rotulo="Nome">
                <div class="nome">
                  <Avatar :nome="a.name" :tamanho="40" tom="pinho" />
                  <RouterLink :to="`/animais/${a.id}`">{{ a.name }}</RouterLink>
                  <span v-if="a.status !== 'ACTIVE'" class="situacao">{{ rotuloSituacao(a.status) }}</span>
                </div>
              </th>
              <td data-rotulo="Espécie e raça">{{ especieRaca(a) }}</td>
              <td data-rotulo="Sexo">{{ rotuloSexo(a.sex) }}</td>
              <td data-rotulo="Idade">{{ idade(a) }}</td>
              <td data-rotulo="Local">{{ a.address.name }}</td>
              <td data-rotulo="Alertas">
                <SeloSeveridade v-if="alertas(a)" :severidade="alertas(a)!.severidade" :texto="alertas(a)!.texto" />
                <span v-else class="sem-alerta">Sem alertas</span>
              </td>
            </tr>
          </tbody>
        </table>
        <ListaCarregarMais :tem-mais="paginador.temMais" :restantes="paginador.restantes" :carregando="paginador.carregando" :erro="paginador.erro ? mensagemErro : ''" :contagem="true" @carregar="paginador.carregarMais()" />
      </div>
    </Cartao>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import Avatar from '@/components/ui/Avatar.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import FiltroSelect from '@/components/filtros/FiltroSelect.vue'
import GrupoFiltros from '@/components/filtros/GrupoFiltros.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { paginadorAnimais } from '@/services/animais'
import { listarEnderecos } from '@/services/catalogos'
import { CatalogoStore } from '@/stores/CatalogoStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { AnimalSummary, SituacaoAnimal } from '@/types/animal'
import type { OpcaoUi } from '@/types/ui'
import { ROTULO_SEXO, ROTULO_SITUACAO, resumoAlertas, textoRaca } from '@/utils/animal'
import { formatarIdadeCurta } from '@/utils/formatacao'

/**
 * Lista de animais (telas.md §3.6, N1): busca por nome, identificação ou tutor (o backend ignora o tutor para o
 * Observador), filtros Local, Espécie e Situação, "Carregar mais" por cursor e linha que abre a ficha.
 * Tabela vira lista de cartões abaixo de 900 px (cada célula com seu rótulo via `data-rotulo`).
 */
@Component({ components: { RouterLink, Avatar, BotaoPl, CabecalhoPagina, Cartao, FiltroSelect, GrupoFiltros, CampoTexto, Carregando, EstadoErro, EstadoVazio, ListaCarregarMais, SeloSeveridade } })
export default class AnimaisView extends Vue {
  readonly titulo: string = PAGINAS.animais.titulo
  readonly sessao = SessaoStore.instancia
  readonly catalogo = CatalogoStore.instancia

  busca = ''
  local = ''
  especie = ''
  situacao: SituacaoAnimal = 'ACTIVE'
  locais: OpcaoUi[] = []
  paginador: PaginadorCursor<AnimalSummary> = paginadorAnimais(() => ({}))
  private espera: ReturnType<typeof setTimeout> | null = null

  readonly opcoesSituacao: OpcaoUi[] = [
    { valor: 'ACTIVE', rotulo: 'Ativos' },
    { valor: 'INACTIVE', rotulo: 'Inativos' },
    { valor: 'DECEASED', rotulo: 'Óbito' },
  ]

  get placeholderBusca(): string {
    return this.sessao.pode('tutor.verDadosPessoais') ? 'Nome, identificação ou tutor' : 'Nome ou identificação'
  }
  get opcoesLocal(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todos os locais' }, ...this.locais]
  }
  get opcoesEspecie(): OpcaoUi[] {
    return [{ valor: '', rotulo: 'Todas as espécies' }, ...(this.catalogo.dados?.species ?? []).map((s) => ({ valor: s.id, rotulo: s.name }))]
  }
  get textoTotal(): string {
    const n = this.paginador.totalCount
    const parcial = this.paginador.itens.length < n ? ` · mostrando ${this.paginador.itens.length}` : ''
    return `${n} ${n === 1 ? 'animal' : 'animais'}${parcial}`
  }
  get temFiltro(): boolean {
    return this.busca.trim() !== '' || this.local !== '' || this.especie !== '' || this.situacao !== 'ACTIVE'
  }
  get mensagemErro(): string {
    return this.paginador.erro ? mensagemDeErro(this.paginador.erro) : ''
  }

  created(): void {
    this.paginador = paginadorAnimais(() => ({
      q: this.busca.trim() || undefined,
      addressId: this.local || undefined,
      speciesId: this.especie || undefined,
      status: this.situacao,
    }))
  }

  async mounted(): Promise<void> {
    void this.paginador.carregarPrimeira()
    void this.catalogo.carregar()
    try {
      const p = await listarEnderecos()
      this.locais = p.items.map((e) => ({ valor: e.id, rotulo: e.name }))
    } catch {
      this.locais = []
    }
  }

  beforeUnmount(): void {
    if (this.espera) clearTimeout(this.espera)
  }

  @Watch('busca')
  aoDigitar(): void {
    if (this.espera) clearTimeout(this.espera)
    this.espera = setTimeout(() => this.recarregar(), 300)
  }

  @Watch('local')
  aoTrocarLocal(): void {
    this.recarregar()
  }
  @Watch('especie')
  aoTrocarEspecie(): void {
    this.recarregar()
  }
  @Watch('situacao')
  aoTrocarSituacao(): void {
    this.recarregar()
  }

  limparFiltros(): void {
    if (this.espera) clearTimeout(this.espera)
    this.busca = ''
    this.local = ''
    this.especie = ''
    this.situacao = 'ACTIVE'
    this.recarregar()
  }

  buscarAgora(): void {
    if (this.espera) clearTimeout(this.espera)
    this.recarregar()
  }

  recarregar(): void {
    void this.paginador.carregarPrimeira()
  }

  especieRaca(a: AnimalSummary): string {
    return `${a.species.name} · ${textoRaca(a)}`
  }
  rotuloSexo(s: AnimalSummary['sex']): string {
    return ROTULO_SEXO[s]
  }
  rotuloSituacao(s: SituacaoAnimal): string {
    return ROTULO_SITUACAO[s]
  }
  idade(a: AnimalSummary): string {
    return formatarIdadeCurta(a.ageMonths, a.birthDateEstimated)
  }
  alertas(a: AnimalSummary): ReturnType<typeof resumoAlertas> {
    return resumoAlertas(a)
  }
}
</script>

<style scoped>
.filtros { display: flex; flex-wrap: wrap; gap: 8px 12px; align-items: flex-end; margin-bottom: 12px; }
.filtros .busca { flex: 1 1 260px; max-width: 420px; }
.total { margin: 0 0 12px; font-size: var(--fs-support); color: var(--color-ink-3); }
.rolagem { overflow-x: auto; padding: 6px; margin: -6px; }
.tabela { width: 100%; border-collapse: collapse; }
.tabela th, .tabela td { text-align: left; padding: 10px 10px; border-bottom: 1px solid var(--color-line); font-size: var(--fs-body); vertical-align: middle; }
.tabela thead th { font-size: var(--fs-small); font-weight: 700; color: var(--color-ink-3); }
.celula-nome { font-weight: 700; }
.nome { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.nome a { color: var(--color-ink); }
.nome a:focus-visible, .nome a:hover { color: var(--color-pine); }
.situacao { font-size: var(--fs-small); font-weight: 400; color: var(--color-ink-2); }
.sem-alerta { font-size: var(--fs-support); color: var(--color-ink-3); }
@media (max-width: 899px) {
  .filtros { flex-direction: column; align-items: stretch; }
  .filtros .busca { max-width: none; flex-basis: auto; }
  .tabela thead { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
  .tabela, .tabela tbody, .tabela td, .tabela th { display: block; }
  /* Cada animal vira um cartão compacto: nome, espécie e local em linha cheia; sexo e idade lado a lado. */
  .tabela tr { display: grid; grid-template-columns: 1fr 1fr; gap: 0 12px; padding: 10px 0; border-bottom: 1px solid var(--color-line); }
  .tabela tr > :nth-child(1), .tabela tr > :nth-child(2), .tabela tr > :nth-child(5), .tabela tr > :nth-child(6) { grid-column: 1 / -1; }
  .tabela th, .tabela td { border: 0; padding: 2px 0; font-size: var(--fs-support); min-width: 0; overflow-wrap: anywhere; }
  .nome a { display: inline-flex; align-items: center; min-height: var(--touch-min); }
  .tabela td::before { content: attr(data-rotulo) ': '; color: var(--color-ink-3); font-size: var(--fs-small); }
  .tabela td[data-rotulo='Espécie e raça']::before { content: ''; }
  .celula-nome { font-size: var(--fs-lead); padding-bottom: 0; }
  .nome { gap: 10px; }
}
</style>
