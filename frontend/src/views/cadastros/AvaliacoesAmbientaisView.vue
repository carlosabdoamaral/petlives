<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" subtitulo="Endereços do seu escopo e a avaliação ambiental mais recente de cada um." />

    <TabelaLeitura
      :colunas="colunas"
      :linhas="linhas"
      chave-linha="id"
      rotulo-tabela="Avaliações ambientais por endereço"
      :carregando="carregando"
      :erro="erroCarga"
      texto-vazio="Nenhum endereço no seu escopo."
      apoio-vazio="Quando houver endereços vinculados ao seu acesso, eles aparecem aqui."
      icone-vazio="map-pin"
      @repetir="carregar"
    >
      <template #celula-ultimaEm="{ linha }">
        <span v-if="linha.situacao === 'carregando'" class="apoio">Consultando…</span>
        <span v-else-if="linha.situacao === 'erro'" class="erro-linha"><Icone nome="alert-triangle" :tamanho="14" /> Não foi possível consultar</span>
        <template v-else>{{ linha.ultimaEm }}</template>
      </template>
      <template #acoes-linha="{ linha }">
        <BotaoPl v-if="linha.situacao === 'erro'" variante="neutra" :tamanho="40" @click="consultar(String(linha.id))">Tentar de novo</BotaoPl>
        <BotaoPl variante="tonal" :tamanho="40" :para="String(linha.rota)">Abrir avaliação</BotaoPl>
      </template>
    </TabelaLeitura>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Icone from '@/components/ui/Icone.vue'
import TabelaLeitura from '@/components/listas/TabelaLeitura.vue'
import { PAGINAS } from '@/data/paginas'
import { escopoPortal } from '@/services/admin'
import { ambiente } from '@/services/ambiente'
import { mensagemDeErro } from '@/services/api'
import type { ColunaCrud } from '@/types/ui'
import { avaliacaoMaisRecente, rotuloFaixa } from '@/utils/avaliacaoAmbiental'
import { formatarDataHora, formatarNumero } from '@/utils/formatacao'
import { rotaAvaliacaoAmbiental } from '@/utils/rotas'

type Situacao = 'carregando' | 'ok' | 'erro'
type LinhaEndereco = {
  id: string
  name: string
  empresa: string
  rota: string
  situacao: Situacao
  /** Texto pronto da data/hora da avaliação mais recente. */
  ultimaEm: string
  /** Texto pronto do índice ambiental. */
  indice: string
}

/** Quantas consultas M2 correm ao mesmo tempo (uma por endereço; M2 filtra por `addressId`). */
const CONSULTAS_SIMULTANEAS = 4

/**
 * Avaliações ambientais do escopo (contratos §6.1 W1/W2 e §7.7 M2). Lista os endereços ativos com a data e o índice
 * da avaliação mais recente e leva à tela da avaliação. Somente leitura: registrar e corrigir ficam na tela do endereço.
 */
@Component({ components: { BotaoPl, CabecalhoPagina, Icone, TabelaLeitura } })
export default class AvaliacoesAmbientaisView extends Vue {
  readonly titulo: string = PAGINAS.avaliacoesAmbientais.titulo
  readonly colunas: ColunaCrud[] = [
    { chave: 'name', rotulo: 'Endereço', titulo: true },
    { chave: 'empresa', rotulo: 'Empresa' },
    { chave: 'ultimaEm', rotulo: 'Última avaliação', rotuloCartao: 'Última' },
    { chave: 'indice', rotulo: 'Índice ambiental', rotuloCartao: 'Índice' },
  ]

  linhas: LinhaEndereco[] = []
  carregando = true
  erroCarga = ''

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erroCarga = ''
    try {
      const [empresas, enderecos] = await Promise.all([escopoPortal.empresas(), escopoPortal.enderecos()])
      const nomes = new Map(empresas.map((e) => [e.id, e.tradeName || e.legalName]))
      this.linhas = enderecos
        .filter((e) => e.status !== 'INACTIVE')
        .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
        .map((e) => ({
          id: e.id,
          name: e.name,
          empresa: nomes.get(e.companyId) ?? '—',
          rota: rotaAvaliacaoAmbiental(e.companyId, e.id),
          situacao: 'carregando' as Situacao,
          ultimaEm: '',
          indice: '—',
        }))
    } catch (e) {
      this.erroCarga = mensagemDeErro(e)
      this.linhas = []
      return
    } finally {
      this.carregando = false
    }
    await this.consultarTodas()
  }

  /** Consulta o histórico de cada endereço, algumas por vez, sem travar a lista se uma falhar. */
  private async consultarTodas(): Promise<void> {
    const fila = this.linhas.map((l) => l.id)
    const trabalhadores = Array.from({ length: Math.min(CONSULTAS_SIMULTANEAS, fila.length) }, async () => {
      for (let id = fila.shift(); id !== undefined; id = fila.shift()) await this.consultar(id)
    })
    await Promise.all(trabalhadores)
  }

  async consultar(id: string): Promise<void> {
    const linha = this.linhas.find((l) => l.id === id)
    if (!linha) return
    linha.situacao = 'carregando'
    try {
      const pagina = await ambiente.recentes(id)
      const ultima = avaliacaoMaisRecente(Array.isArray(pagina?.items) ? pagina.items : [])
      linha.ultimaEm = ultima ? formatarDataHora(ultima.authorship.eventAt) : 'Sem avaliação registrada'
      linha.indice = !ultima ? '—' : ultima.index ? `${formatarNumero(ultima.index.score, 0)}/100 (${rotuloFaixa(ultima.index.band, ultima.index.score)})` : 'Não calculado'
      linha.situacao = 'ok'
    } catch {
      linha.situacao = 'erro'
    }
  }
}
</script>

<style scoped>
.pagina { display: flex; flex-direction: column; gap: 16px; }
.apoio { color: var(--color-ink-3); }
.erro-linha { display: inline-flex; align-items: center; gap: 6px; color: var(--color-terracotta); font-weight: 600; }
</style>
