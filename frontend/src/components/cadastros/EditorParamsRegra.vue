<template>
  <section class="editor" aria-labelledby="titulo-params">
    <header class="topo">
      <h2 id="titulo-params" class="titulo">Parâmetros da regra</h2>
      <ControleSegmentado v-if="amigavel" :opcoes="opcoesModo" :model-value="modo" rotulo="Forma de edição dos parâmetros" compacto @update:model-value="(v: string | null) => trocarModo(v)" />
    </header>

    <p v-if="!amigavel" class="apoio">Esta regra usa uma composição ou categoria que só se edita em JSON.</p>
    <p v-else-if="modo === 'formulario'" class="apoio">Campos mais comuns do vocabulário do motor de regras. Chaves que não aparecem aqui são mantidas como estão.</p>

    <div v-if="modo === 'formulario' && amigavel" class="campos">
      <template v-if="tipo === 'RANGE'">
        <div class="par">
          <CampoSelect id-campo="p-operator" rotulo="Operador" placeholder="Sem operador" :opcoes="opcoesOperador" :model-value="texto('operator')" @update:model-value="(v: string | null) => definir('operator', v)" />
          <CampoTexto id-campo="p-threshold" rotulo="Limiar" inputmode="decimal" :model-value="entrada('threshold')" :erro="erroDe('threshold')" @update:model-value="(v: string | number | null) => definirNumero('threshold', v)" />
        </div>
        <CampoSelect id-campo="p-comparison" rotulo="Ou compara com a faixa de referência" placeholder="Sem comparação" :opcoes="opcoesComparacao" :model-value="texto('comparison')" apoio="Use no lugar do limiar quando o limite vem da faixa de referência do catálogo." @update:model-value="(v: string | null) => definir('comparison', v)" />
        <fieldset class="grupo">
          <legend>Faixas etárias (vazio = todas)</legend>
          <label v-for="o in opcoesGrupoEtario" :key="o.valor" class="marca">
            <input type="checkbox" :checked="lista('ageGroups').includes(o.valor)" @change="alternar('ageGroups', o.valor, ($event.target as HTMLInputElement).checked)" />
            <span>{{ o.rotulo }}</span>
          </label>
        </fieldset>
        <fieldset class="grupo">
          <legend>Via de aferição da temperatura (vazio = todas)</legend>
          <label v-for="o in opcoesVia" :key="o.valor" class="marca">
            <input type="checkbox" :checked="lista('temperatureRoutes').includes(o.valor)" @change="alternar('temperatureRoutes', o.valor, ($event.target as HTMLInputElement).checked)" />
            <span>{{ o.rotulo }}</span>
          </label>
        </fieldset>
      </template>

      <template v-else-if="tipo === 'TREND'">
        <div class="par">
          <CampoTexto id-campo="p-windowDays" rotulo="Janela (dias)" obrigatorio inputmode="numeric" :model-value="entrada('windowDays')" :erro="erroDe('windowDays')" @update:model-value="(v: string | number | null) => definirNumero('windowDays', v)" />
          <CampoTexto id-campo="p-lossPercent" rotulo="Perda de peso (%)" inputmode="decimal" :model-value="entrada('lossPercent')" :erro="erroDe('lossPercent')" @update:model-value="(v: string | number | null) => definirNumero('lossPercent', v)" />
        </div>
        <div class="par">
          <CampoTexto id-campo="p-minMeasurements" rotulo="Mínimo de pesagens" inputmode="numeric" :model-value="entrada('minMeasurements')" :erro="erroDe('minMeasurements')" @update:model-value="(v: string | number | null) => definirNumero('minMeasurements', v)" />
          <CampoSelect id-campo="p-compareTo" rotulo="Comparar com" placeholder="Padrão" :opcoes="opcoesCompararCom" :model-value="texto('compareTo')" @update:model-value="(v: string | null) => definir('compareTo', v)" />
        </div>
        <label class="marca">
          <input type="checkbox" :checked="p.sameMethodOnly === true" @change="definirBooleano('sameMethodOnly', ($event.target as HTMLInputElement).checked)" />
          <span>Comparar só pesagens feitas pelo mesmo método</span>
        </label>
      </template>

      <template v-else>
        <CampoSelect id-campo="p-event" rotulo="Evento" obrigatorio placeholder="Selecione o evento" :opcoes="opcoesEvento" :model-value="texto('event')" :erro="erroDe('event')" @update:model-value="(v: string | null) => definir('event', v)" />
        <div class="par">
          <CampoTexto id-campo="p-defaultDaysBefore" rotulo="Antecedência padrão (dias)" inputmode="numeric" :model-value="entrada('defaultDaysBefore')" :erro="erroDe('defaultDaysBefore')" @update:model-value="(v: string | number | null) => definirNumero('defaultDaysBefore', v)" />
          <CampoTexto id-campo="p-daysAfter" rotulo="Atraso (dias)" inputmode="numeric" :model-value="entrada('daysAfter')" :erro="erroDe('daysAfter')" @update:model-value="(v: string | number | null) => definirNumero('daysAfter', v)" />
        </div>
        <CampoTexto id-campo="p-hoursAfterScheduled" rotulo="Atraso após o horário previsto (horas)" inputmode="decimal" :model-value="entrada('hoursAfterScheduled')" :erro="erroDe('hoursAfterScheduled')" @update:model-value="(v: string | number | null) => definirNumero('hoursAfterScheduled', v)" />
      </template>
    </div>

    <CampoArea v-else id-campo="params-json" rotulo="Parâmetros (JSON)" :linhas="12" :model-value="json" :erro="erros.join(' ')" apoio="Vocabulário fechado: chave desconhecida é recusada pelo servidor." @update:model-value="(v: string | null) => aoDigitarJson(v ?? '')" />

    <p v-if="modo === 'formulario' && amigavel && erros.length" class="erros" role="alert">
      <Icone nome="alert-circle" :tamanho="18" />
      <span>{{ erros.join(' ') }}</span>
    </p>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue, Watch } from 'vue-facing-decorator'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import Icone from '@/components/ui/Icone.vue'
import type { TipoRegra } from '@/types/admin'
import type { OpcaoUi } from '@/types/ui'
import { lerDecimal } from '@/utils/formatacao'
import { COMPARACOES, EVENTOS_AGENDA, GRUPOS_ETARIOS, OPERADORES, VIAS_TEMPERATURA, lerParamsJson, paramsParaJson, temFormularioAmigavel, type Params } from '@/utils/paramsRegra'

const ROTULO_EVENTO: Record<string, string> = {
  VACCINE_NEXT_DOSE_DUE: 'Próxima dose de vacina',
  EXPECTED_PARTURITION: 'Parto previsto',
  FEEDING_OCCURRENCE: 'Refeição do plano alimentar',
}
const ROTULO_COMPARACAO: Record<string, string> = { ABOVE_REFERENCE: 'Acima da faixa de referência', BELOW_REFERENCE: 'Abaixo da faixa de referência' }
const ROTULO_GRUPO: Record<string, string> = { NEONATE: 'Neonato', YOUNG: 'Jovem', ADULT: 'Adulto' }
const ROTULO_VIA: Record<string, string> = { RECTAL: 'Retal', CLOACAL: 'Cloacal' }

const opcoes = (valores: readonly string[], rotulos: Record<string, string> = {}): OpcaoUi[] => valores.map((v) => ({ valor: v, rotulo: rotulos[v] ?? v }))

/**
 * Editor do `params` de uma regra de alerta (modelo-dados §3.4: vocabulário fechado).
 * Formulário para os casos comuns de RANGE, TREND e SCHEDULE; composições e categorias (e quem preferir) usam JSON.
 * v-model em texto JSON; o pai valida com `validarParams` e devolve os problemas em `erros`.
 */
@Component({ components: { CampoArea, CampoSelect, CampoTexto, ControleSegmentado, Icone }, emits: ['update:modelValue'] })
export default class EditorParamsRegra extends Vue {
  @Prop({ required: true }) readonly tipo!: TipoRegra
  @Prop({ default: '{}' }) readonly modelValue!: string
  @Prop({ default: () => [] }) readonly erros!: string[]

  readonly opcoesModo: OpcaoUi[] = [
    { valor: 'formulario', rotulo: 'Formulário' },
    { valor: 'json', rotulo: 'JSON' },
  ]
  readonly opcoesOperador: OpcaoUi[] = opcoes(OPERADORES)
  readonly opcoesComparacao: OpcaoUi[] = opcoes(COMPARACOES, ROTULO_COMPARACAO)
  readonly opcoesGrupoEtario: OpcaoUi[] = opcoes(GRUPOS_ETARIOS, ROTULO_GRUPO)
  readonly opcoesVia: OpcaoUi[] = opcoes(VIAS_TEMPERATURA, ROTULO_VIA)
  readonly opcoesEvento: OpcaoUi[] = opcoes(EVENTOS_AGENDA, ROTULO_EVENTO)
  readonly opcoesCompararCom: OpcaoUi[] = [{ valor: 'MAX_WEIGHT_IN_WINDOW', rotulo: 'Maior peso da janela' }]

  modo: 'formulario' | 'json' = 'formulario'
  /** Texto cru dos campos numéricos (preserva "39," enquanto se digita). */
  textos: Record<string, string> = {}

  get json(): string {
    return this.modelValue
  }
  /** Objeto atual; JSON inválido vira `{}` para o formulário e força o modo JSON. */
  get p(): Params {
    const r = lerParamsJson(this.modelValue)
    return 'valor' in r ? r.valor : {}
  }
  get valido(): boolean {
    return 'valor' in lerParamsJson(this.modelValue)
  }
  get amigavel(): boolean {
    return this.valido && temFormularioAmigavel(this.tipo, this.p)
  }

  created(): void {
    this.modo = this.amigavel ? 'formulario' : 'json'
  }

  @Watch('tipo')
  aoTrocarTipo(): void {
    this.textos = {}
    if (!this.amigavel) this.modo = 'json'
  }

  trocarModo(v: string | null): void {
    if (v === 'json') this.modo = 'json'
    else if (this.amigavel) {
      this.textos = {}
      this.modo = 'formulario'
    }
  }

  texto(chave: string): string {
    const v = this.p[chave]
    return typeof v === 'string' ? v : ''
  }
  entrada(chave: string): string {
    if (chave in this.textos) return this.textos[chave]
    const v = this.p[chave]
    return typeof v === 'number' ? String(v).replace('.', ',') : ''
  }
  lista(chave: string): string[] {
    const v = this.p[chave]
    return Array.isArray(v) ? v.filter((x): x is string => typeof x === 'string') : []
  }
  erroDe(chave: string): string {
    const prefixo = `${chave}:`
    return this.erros.find((e) => e.startsWith(prefixo))?.slice(prefixo.length).trim() ?? ''
  }

  private emitir(params: Params): void {
    this.$emit('update:modelValue', paramsParaJson(params))
  }
  private com(chave: string, valor: unknown): Params {
    const novo: Params = { ...this.p }
    if (valor === undefined || valor === null || valor === '') delete novo[chave]
    else novo[chave] = valor
    return novo
  }

  definir(chave: string, valor: string | null): void {
    this.emitir(this.com(chave, valor ?? ''))
  }
  definirNumero(chave: string, v: string | number | null): void {
    const t = String(v ?? '')
    this.textos = { ...this.textos, [chave]: t }
    this.emitir(this.com(chave, lerDecimal(t)))
  }
  definirBooleano(chave: string, marcado: boolean): void {
    this.emitir(this.com(chave, marcado ? true : undefined))
  }
  alternar(chave: string, valor: string, marcado: boolean): void {
    const atual = this.lista(chave).filter((x) => x !== valor)
    this.emitir(this.com(chave, marcado ? [...atual, valor] : atual.length ? atual : undefined))
  }
  aoDigitarJson(texto: string): void {
    this.$emit('update:modelValue', texto)
  }
}
</script>

<style scoped>
.editor { display: flex; flex-direction: column; gap: 14px; }
.topo { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 10px; }
.titulo { margin: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 20px; }
.apoio { margin: 0; color: var(--color-ink-2); font-size: 15px; }
.campos { display: flex; flex-direction: column; gap: 14px; }
.par { display: grid; grid-template-columns: 1fr 1fr; gap: 14px; }
.grupo { border: 0; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: 8px 18px; }
.grupo legend { padding: 0; margin-bottom: 6px; font-weight: 700; font-size: 15px; width: 100%; }
.marca { display: inline-flex; align-items: center; gap: 10px; min-height: 44px; font-size: 16px; cursor: pointer; }
.marca input { width: 22px; height: 22px; accent-color: var(--color-pine-dark); }
.erros { display: flex; gap: 8px; margin: 0; color: var(--color-critical); font-size: 15px; font-weight: 700; }
@media (max-width: 899px) { .par { grid-template-columns: 1fr; } }
</style>
