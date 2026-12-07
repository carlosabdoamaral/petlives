<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" :migalhas="migalhas" />

    <Carregando v-if="carregando" />
    <EstadoErro v-else-if="erroCarga" :mensagem="erroCarga" @repetir="carregar" />

    <template v-else>
      <FormularioCrud
        :model-value="valores"
        :secoes="secoes"
        modo="pagina"
        :titulo="editando ? 'Dados da regra' : 'Nova regra de alerta'"
        :erros="errosForm"
        :erro-geral="erroGeral"
        :salvando="salvando"
        :rotulo-salvar="editando ? 'Salvar nova versão' : 'Criar regra'"
        @update:model-value="(v: Record<string, unknown>) => (valores = v)"
        @salvar="salvar"
        @cancelar="voltar"
      >
        <template #topo>
          <FaixaAviso v-if="editando && original" tom="info">
            <span>Salvar cria a versão {{ (original.ruleVersion ?? 1) + 1 }} e retira a {{ rotuloVersao(original) }}. Alertas já gerados continuam ligados à versão que usaram.</span>
          </FaixaAviso>
          <FaixaAviso v-else tom="info">
            <span>A regra nova fica pendente de validação veterinária e não substitui nenhuma outra.</span>
          </FaixaAviso>
          <p v-if="original && original.validated === false" class="selo-linha"><SeloPendenteValidacao /></p>
        </template>
        <template #extra>
          <EditorParamsRegra :tipo="tipoAtual" :model-value="paramsJson" :erros="errosParams" @update:model-value="(v: string) => (valores = { ...valores, paramsJson: v })" />
        </template>
      </FormularioCrud>

      <section v-if="editando" class="historico" aria-labelledby="titulo-historico">
        <h2 id="titulo-historico" class="titulo-secao">Versões desta regra</h2>
        <HistoricoVersoes :versoes="versoes" :campos="camposDiff" :carregando="carregandoVersoes" :erro="erroVersoes" @repetir="carregarVersoes" />
      </section>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import EditorParamsRegra from '@/components/cadastros/EditorParamsRegra.vue'
import HistoricoVersoes from '@/components/cadastros/HistoricoVersoes.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import FormularioCrud from '@/components/ui/FormularioCrud.vue'
import SeloPendenteValidacao from '@/components/ui/SeloPendenteValidacao.vue'
import { DEFS_CATALOGO, montarCorpo, secoesDoFormulario, valoresIniciais, type CampoCatalogo, type Valores } from '@/data/catalogosCampos'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro } from '@/services/api'
import { catalogosAdmin, lerPacoteCatalogos } from '@/services/catalogosAdmin'
import { descreverErro } from '@/services/erros'
import { LayoutStore } from '@/stores/LayoutStore'
import type { ItemCatalogo, TipoRegra } from '@/types/admin'
import type { FieldError } from '@/types/api'
import type { MigalhaUi, OpcaoUi, SecaoCrud } from '@/types/ui'
import { lerParamsJson, paramsParaJson, validarParams } from '@/utils/paramsRegra'
import { montarHistoricoVersoes, rotuloVersao, type VersaoCatalogo } from '@/utils/versoesCatalogo'
import { uuidV7 } from '@/utils/uuid'

const ROTA_LISTA = '/cadastros/catalogos/regras-alerta'

/**
 * Regra de alerta: criar e editar (telas.md §3.16, contratos §5.3 K2 a K4).
 * Editar uma regra versionada cria a versão seguinte e retira a atual (ADR-015); o formulário avisa antes de salvar.
 * `params` segue o vocabulário fechado (`utils/paramsRegra.ts`) e é conferido aqui antes de enviar.
 */
@Component({ components: { CabecalhoPagina, Carregando, EditorParamsRegra, EstadoErro, FaixaAviso, FormularioCrud, HistoricoVersoes, SeloPendenteValidacao } })
export default class RegraAlertaFormView extends Vue {
  valores: Valores = {}
  original: ItemCatalogo | null = null
  especies: OpcaoUi[] = []
  carregando = true
  erroCarga = ''
  salvando = false
  erroGeral = ''
  errosForm: FieldError[] = []
  errosParams: string[] = []
  versoes: VersaoCatalogo[] = []
  carregandoVersoes = false
  erroVersoes = ''

  get idRegra(): string {
    return String(this.$route.params.id ?? '')
  }
  get editando(): boolean {
    return this.idRegra !== ''
  }
  get titulo(): string {
    return this.editando ? PAGINAS.regraAlertaEditar.titulo : PAGINAS.regraAlertaNova.titulo
  }
  get migalhas(): MigalhaUi[] {
    return [{ rotulo: 'Regras de alerta', para: ROTA_LISTA }, { rotulo: this.editando ? String(this.original?.code ?? 'Editar') : 'Nova regra' }]
  }
  get campos(): CampoCatalogo[] {
    return DEFS_CATALOGO['alert-rules'].campos({ especies: this.especies })
  }
  get camposDiff(): { chave: string; rotulo: string }[] {
    return DEFS_CATALOGO['alert-rules'].camposDiff
  }
  get secoes(): SecaoCrud[] {
    return secoesDoFormulario(this.campos, this.editando)
  }
  get paramsJson(): string {
    return String(this.valores.paramsJson ?? '{}')
  }
  get tipoAtual(): TipoRegra {
    const t = String(this.valores.type ?? '')
    return t === 'TREND' || t === 'SCHEDULE' ? t : 'RANGE'
  }

  readonly rotuloVersao = rotuloVersao

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erroCarga = ''
    try {
      const pacote = await lerPacoteCatalogos()
      const lista = pacote.species
      this.especies = Array.isArray(lista) ? (lista as ItemCatalogo[]).map((e) => ({ valor: e.id, rotulo: String(e.name ?? e.code) })) : []
      if (this.editando) {
        const item = await catalogosAdmin.obter('alert-rules', this.idRegra)
        this.original = item
        this.valores = { ...valoresIniciais(this.campos, item), paramsJson: paramsParaJson((item.params as Record<string, unknown> | undefined) ?? {}) }
        void this.carregarVersoes()
      } else {
        this.valores = { ...valoresIniciais(this.campos, null), type: 'RANGE', severity: 'WARNING', paramsJson: '{}' }
      }
    } catch (e) {
      this.erroCarga = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  async carregarVersoes(): Promise<void> {
    if (!this.original) return
    this.carregandoVersoes = true
    this.erroVersoes = ''
    try {
      this.versoes = montarHistoricoVersoes(await catalogosAdmin.historicoDeVersoes('alert-rules', this.original.code))
    } catch (e) {
      this.erroVersoes = mensagemDeErro(e)
    } finally {
      this.carregandoVersoes = false
    }
  }

  /** Confere `params`; devolve o objeto ou registra os problemas. */
  private lerParams(): Record<string, unknown> | null {
    const r = lerParamsJson(this.paramsJson)
    if ('erro' in r) {
      this.errosParams = [r.erro]
      return null
    }
    const problemas = validarParams(this.tipoAtual, r.valor)
    this.errosParams = problemas.map((x) => (x.chave ? `${x.chave}: ${x.mensagem}` : x.mensagem))
    return problemas.length === 0 ? r.valor : null
  }

  async salvar(): Promise<void> {
    if (this.salvando) return
    this.erroGeral = ''
    const params = this.lerParams()
    const extras: Record<string, unknown> = {}
    if (params && (!this.original || JSON.stringify(params) !== JSON.stringify(this.original.params ?? {}))) extras.params = params
    const { corpo, erros } = montarCorpo(this.campos, this.valores, this.original, extras)
    this.errosForm = erros
    if (erros.length > 0 || !params) return
    if (this.original && Object.keys(corpo).length <= 1) {
      this.erroGeral = 'Nenhuma alteração para salvar.'
      return
    }
    this.salvando = true
    try {
      if (this.original) {
        const r = await catalogosAdmin.atualizar('alert-rules', this.original.id, corpo, true)
        LayoutStore.instancia.mostrarAviso(`Nova versão v${r.item.ruleVersion ?? (this.original.ruleVersion ?? 1) + 1} criada. A anterior foi retirada.`)
      } else {
        await catalogosAdmin.criar('alert-rules', { id: uuidV7(), ...corpo })
        LayoutStore.instancia.mostrarAviso('Regra criada. Fica pendente de validação veterinária.')
      }
      void this.$router.push(ROTA_LISTA)
    } catch (e) {
      const d = descreverErro(e)
      this.errosForm = d.campos
      this.erroGeral = d.geral
    } finally {
      this.salvando = false
    }
  }

  voltar(): void {
    void this.$router.push(ROTA_LISTA)
  }
}
</script>

<style scoped>
.selo-linha { margin: 0; }
.titulo-secao { margin: 0 0 12px; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 22px; }
.historico { max-width: var(--form-wide); }
</style>
