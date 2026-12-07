<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :migalhas="migalhas">
      <template v-if="podeRegistrar && !formAberto" #acoes>
        <BotaoPl icone="plus" @click="abrirNova">Nova avaliação</BotaoPl>
      </template>
    </CabecalhoPagina>

    <Carregando v-if="carregando" />
    <EstadoErro v-else-if="erroCarga" :mensagem="erroCarga" @repetir="carregar" />

    <template v-else>
      <Cartao class="endereco">
        <h2 class="nome-endereco">{{ endereco ? endereco.name : 'Endereço' }}</h2>
        <p v-if="endereco" class="detalhe-endereco">{{ resumoEndereco(endereco) }}</p>
        <p v-if="endereco && endereco.latitude !== null && endereco.longitude !== null" class="detalhe-endereco">
          <Icone nome="map-pin" :tamanho="16" /> Coordenadas: {{ formatarNumero(endereco.latitude, 5) }}; {{ formatarNumero(endereco.longitude, 5) }}
        </p>
        <p v-if="!endereco" class="detalhe-endereco">Este endereço não está no seu escopo ou foi removido.</p>
      </Cartao>

      <FaixaAviso v-if="!podeRegistrar" tom="info">
        <span>Quem registra a avaliação é o veterinário vinculado ao endereço. Aqui você consulta o histórico e corrige registros com motivo.</span>
      </FaixaAviso>

      <section v-if="formAberto" class="formulario" aria-labelledby="titulo-form">
        <h2 id="titulo-form" class="titulo-secao">{{ corrigindo ? 'Corrigir avaliação' : 'Nova avaliação' }}</h2>
        <FaixaAviso v-if="corrigindo" tom="info">
          <span>A avaliação original é preservada. A correção cria uma nova versão e exige o motivo.</span>
        </FaixaAviso>
        <FaixaAviso v-if="erroGeral" tom="critico"><span>{{ erroGeral }}</span></FaixaAviso>
        <p v-if="erros.geral" class="erro-texto" role="alert"><Icone nome="alert-circle" :tamanho="18" /> {{ erros.geral }}</p>

        <AvaliacaoChecklist :itens="checklist" :respostas="respostas" :erros="erros.itens" :desabilitado="salvando" @update:respostas="(r: RespostasAmbiente) => (respostas = r)" />

        <CampoArea id-campo="obs-geral" rotulo="Observações gerais (opcional)" :linhas="3" :maxlength="1000" :model-value="observacao" @update:model-value="(v: string | null) => (observacao = v ?? '')" />
        <CampoArea
          v-if="corrigindo"
          id-campo="motivo-correcao"
          rotulo="Motivo da correção"
          obrigatorio
          :linhas="3"
          :maxlength="500"
          :erro="erros.motivo ?? ''"
          :model-value="motivo"
          @update:model-value="(v: string | null) => (motivo = v ?? '')"
        />

        <p class="apoio"><Icone nome="info" :tamanho="16" /> {{ avisoIndice }}</p>

        <div class="acoes-form">
          <BotaoPl variante="neutra" :desabilitado="salvando" @click="cancelar">Cancelar</BotaoPl>
          <BotaoPl :carregando="salvando" @click="salvar">{{ corrigindo ? 'Salvar correção' : 'Salvar avaliação' }}</BotaoPl>
        </div>
      </section>

      <section class="historico" aria-labelledby="titulo-historico">
        <h2 id="titulo-historico" class="titulo-secao">Histórico de avaliações</h2>
        <Carregando v-if="lista.carregando && !lista.carregado" :quantidade="2" />
        <EstadoErro v-else-if="lista.erro && lista.itens.length === 0" :mensagem="mensagemDeErro(lista.erro)" @repetir="lista.carregarPrimeira()" />
        <EstadoVazio v-else-if="lista.vazio" titulo="Nenhuma avaliação registrada para este endereço." icone="file-chart" />
        <div v-else class="avaliacoes">
          <ResumoAvaliacao v-for="(a, i) in lista.itens" :key="a.id" :avaliacao="a" :variacao="variacaoIndice(a, lista.itens[i + 1])">
            <template v-if="podeCorrigir && !formAberto" #acoes>
              <div class="acoes-item"><BotaoPl variante="tonal" :tamanho="40" @click="abrirCorrecao(a)">Corrigir</BotaoPl></div>
            </template>
          </ResumoAvaliacao>
          <ListaCarregarMais :tem-mais="lista.temMais" :restantes="lista.restantes" :carregando="lista.carregando" :erro="lista.erro && lista.itens.length ? mensagemDeErro(lista.erro) : ''" @carregar="lista.carregarMais()" />
        </div>
      </section>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import AvaliacaoChecklist from '@/components/cadastros/AvaliacaoChecklist.vue'
import ResumoAvaliacao from '@/components/cadastros/ResumoAvaliacao.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import ListaCarregarMais from '@/components/ui/ListaCarregarMais.vue'
import { PAGINAS } from '@/data/paginas'
import { escopoPortal } from '@/services/admin'
import { ambiente } from '@/services/ambiente'
import { mensagemDeErro, type PaginadorCursor } from '@/services/api'
import { lerPacoteCatalogos } from '@/services/catalogosAdmin'
import { descreverErro } from '@/services/erros'
import { SessaoStore } from '@/stores/SessaoStore'
import { LayoutStore } from '@/stores/LayoutStore'
import type { AddressDto } from '@/types/admin'
import type { EnvironmentAssessmentDto, ItemChecklistAmbiente } from '@/types/ambiente'
import type { MigalhaUi } from '@/types/ui'
import { MINIMO_ITENS_INDICE, contarAvaliados, montarItens, respostasDe, respostasVazias, temErros, validarAvaliacao, variacaoIndice, type ErrosAvaliacao, type RespostasAmbiente } from '@/utils/avaliacaoAmbiental'
import { resumoEndereco } from '@/utils/cadastroEmpresa'
import { formatarNumero } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'

/**
 * Avaliação ambiental do endereço (telas.md §3.16, contratos §7.7 M1 a M3 e R6).
 * VET registra (M1); ADMIN consulta e corrige (R6). O registro é imutável: corrigir cria nova versão com motivo.
 * Os itens do checklist vêm do pacote de catálogos (W3), nunca fixos no código.
 */
@Component({ components: { AvaliacaoChecklist, BotaoPl, CabecalhoPagina, CampoArea, Cartao, Carregando, EstadoErro, EstadoVazio, FaixaAviso, Icone, ListaCarregarMais, ResumoAvaliacao } })
export default class AvaliacaoAmbientalView extends Vue {
  endereco: AddressDto | null = null
  checklist: ItemChecklistAmbiente[] = []
  lista!: PaginadorCursor<EnvironmentAssessmentDto>
  carregando = true
  erroCarga = ''

  formAberto = false
  corrigindo: EnvironmentAssessmentDto | null = null
  respostas: RespostasAmbiente = {}
  observacao = ''
  motivo = ''
  erros: ErrosAvaliacao = { itens: {} }
  erroGeral = ''
  salvando = false

  readonly mensagemDeErro = mensagemDeErro
  readonly resumoEndereco = resumoEndereco
  readonly formatarNumero = formatarNumero
  readonly variacaoIndice = variacaoIndice

  get idEmpresa(): string {
    return String(this.$route.params.id ?? '')
  }
  get idEndereco(): string {
    return String(this.$route.params.endId ?? '')
  }
  get titulo(): string {
    return PAGINAS.avaliacaoAmbiental.titulo
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Empresas e endereços', para: '/cadastros/empresas' }, { rotulo: this.endereco?.name ?? 'Endereço' }, { rotulo: 'Avaliação ambiental' }]
  }
  /** Só o veterinário registra avaliação (M1). */
  get podeRegistrar(): boolean {
    return SessaoStore.instancia.perfil === 'VET'
  }
  get podeCorrigir(): boolean {
    const p = SessaoStore.instancia.perfil
    return p === 'VET' || p === 'ADMIN'
  }
  get avisoIndice(): string {
    const n = contarAvaliados(this.respostas)
    return n >= MINIMO_ITENS_INDICE
      ? `${n} itens avaliados: o índice ambiental será calculado.`
      : `${n} de ${MINIMO_ITENS_INDICE} itens avaliados. Com menos de ${MINIMO_ITENS_INDICE}, o índice ambiental não é calculado ("Não se aplica" não conta).`
  }

  created(): void {
    this.lista = ambiente.paginador(this.idEndereco)
  }

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erroCarga = ''
    try {
      const [pacote, enderecos] = await Promise.all([lerPacoteCatalogos(), escopoPortal.enderecos(this.idEmpresa)])
      const itens = pacote.environmentChecklistItems
      this.checklist = Array.isArray(itens) ? (itens as ItemChecklistAmbiente[]) : []
      this.endereco = enderecos.find((e) => e.id === this.idEndereco) ?? null
      await this.lista.carregarPrimeira()
    } catch (e) {
      this.erroCarga = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  abrirNova(): void {
    this.corrigindo = null
    this.respostas = respostasVazias(this.checklist)
    this.observacao = ''
    this.motivo = ''
    this.abrir()
  }
  abrirCorrecao(a: EnvironmentAssessmentDto): void {
    this.corrigindo = a
    this.respostas = respostasDe(a, this.checklist)
    this.observacao = a.overallNote ?? ''
    this.motivo = ''
    this.abrir()
  }
  private abrir(): void {
    this.erros = { itens: {} }
    this.erroGeral = ''
    this.formAberto = true
  }
  cancelar(): void {
    this.formAberto = false
    this.corrigindo = null
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erroGeral = ''
    this.erros = validarAvaliacao(this.respostas, this.corrigindo ? this.motivo : null)
    if (temErros(this.erros)) return
    const nota = this.observacao.trim()
    const base = {
      id: uuidV7(),
      addressId: this.idEndereco,
      eventAt: this.corrigindo ? this.corrigindo.authorship.eventAt : new Date().toISOString(),
      ...(nota ? { overallNote: nota } : {}),
      items: montarItens(this.respostas),
    }
    this.salvando = true
    try {
      if (this.corrigindo) await ambiente.corrigir(this.corrigindo.id, { ...base, correctionReason: this.motivo.trim() })
      else await ambiente.criar(base)
      LayoutStore.instancia.mostrarAviso(this.corrigindo ? 'Correção salva. A avaliação original foi preservada.' : 'Avaliação salva.')
      this.formAberto = false
      this.corrigindo = null
      await this.lista.carregarPrimeira()
    } catch (e) {
      const d = descreverErro(e)
      this.erroGeral = d.geral || d.campos.map((c) => c.message).join(' ')
    } finally {
      this.salvando = false
    }
  }
}
</script>

<style scoped>
.endereco { display: flex; flex-direction: column; gap: 4px; }
.nome-endereco { margin: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 24px; }
.detalhe-endereco { margin: 0; display: flex; align-items: center; gap: 6px; color: var(--color-ink-2); }
.titulo-secao { margin: 0 0 12px; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 24px; }
.formulario { display: flex; flex-direction: column; gap: 18px; max-width: 880px; }
.erro-texto { display: flex; gap: 8px; margin: 0; color: var(--color-critical); font-weight: 700; }
.apoio { display: flex; gap: 8px; align-items: center; margin: 0; color: var(--color-ink-2); font-size: 15px; }
.acoes-form { display: flex; flex-wrap: wrap; gap: 12px; justify-content: flex-end; }
.avaliacoes { display: flex; flex-direction: column; gap: 16px; max-width: 880px; }
.acoes-item { display: flex; justify-content: flex-end; }
</style>
