<template>
  <div class="linha" :class="[`e-${estado}`]">
    <div class="principal">
      <div class="esquerda">
        <label :for="idCampo" class="nome">{{ nome }}</label>
        <p v-if="estado === 'contando'" :id="idApoio" class="apoio-linha contando"><Icone nome="dot-circle" :tamanho="16" /> Contando…</p>
        <p v-else-if="textoForaFaixa" :id="idApoio" class="apoio-linha fora"><Icone nome="alert-triangle" :tamanho="18" /> <span>{{ textoForaFaixa }}</span></p>
        <p v-else-if="avisoInformativo" :id="idApoio" class="apoio-linha info"><Icone nome="info" :tamanho="16" /> {{ avisoInformativo }}</p>
        <p v-else-if="referencia" :id="idApoio" class="apoio-linha">{{ referencia }}</p>
        <p v-if="estado === 'gravado' && salvoEm" class="apoio-linha salvo"><Icone nome="check-circle" :tamanho="16" /> {{ salvoEm }}</p>
        <slot name="extra" />
      </div>
      <div class="direita">
        <input
          :id="idCampo"
          class="valor display tabular"
          type="text"
          :inputmode="(inputmode as InputMode)"
          autocomplete="off"
          :value="valor"
          :placeholder="'--'"
          :disabled="gravando"
          :aria-invalid="estado === 'erro' ? 'true' : undefined"
          :aria-describedby="descritoPor"
          :aria-label="`${nome}, em ${unidade}`"
          @input="$emit('update:valor', ($event.target as HTMLInputElement).value)"
          @blur="$emit('confirmar')"
          @keydown.enter.prevent="$emit('confirmar')"
        />
        <span class="unidade">{{ unidade }}</span>
        <slot name="direita" />
      </div>
    </div>
    <div v-if="limite" :id="idErro" class="bloqueio" role="alert">
      <p class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="20" /><span>{{ limite.mensagem }}</span></p>
      <BotaoPl v-if="limite.sugestao !== null" variante="tonal" :tamanho="48" icone="sync" @click="$emit('usar-sugestao')">{{ textoDaSugestao }}</BotaoPl>
    </div>
    <p v-else-if="erro" :id="idErro" class="mensagem-erro erro-geral" role="alert"><Icone nome="alert-triangle" :tamanho="18" /><span>{{ erro }}</span></p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import { textoSugestao, type LimiteRigido } from '@/utils/afericao'
import { novoId } from '@/utils/ids'

type InputMode = 'search' | 'numeric' | 'email' | 'text' | 'none' | 'tel' | 'url' | 'decimal' | undefined
export type EstadoLinhaAfericao = 'vazio' | 'gravado' | 'fora' | 'contando' | 'erro'

/**
 * Linha de aferição do atendimento (telas.md §1.2 e §3.9, desenhos 1A/1B/1C): nome, referência, valor grande e
 * unidade. Estados: `fora` (âmbar, "Acima da referência", nunca bloqueia), `contando` (verde, contador de FC/FR) e
 * `erro` (limite rígido: valor e sublinhado críticos, mensagem com o intervalo aceito e, se houver, botão
 * "Você quis dizer 39,8 °C? Usar valor"). O valor é texto (aceita vírgula); `confirmar` sai no blur e no Enter.
 */
@Component({ components: { Icone, BotaoPl }, emits: ['update:valor', 'confirmar', 'usar-sugestao'] })
export default class LinhaAfericao extends Vue {
  @Prop({ required: true }) readonly nome!: string
  @Prop({ default: '' }) readonly referencia!: string
  /** Unidade já formatada para exibição ("°C", "mpm"). */
  @Prop({ required: true }) readonly unidade!: string
  /** Unidade da API, usada só no texto da sugestão. */
  @Prop({ default: '' }) readonly unidadeApi!: string
  @Prop({ default: '' }) readonly valor!: string
  @Prop({ default: 'vazio' }) readonly estado!: EstadoLinhaAfericao
  /** "Acima da referência (ref. 37,5 a 39,2 °C)". */
  @Prop({ default: '' }) readonly textoForaFaixa!: string
  /** Aviso neutro, ex.: "Via não comparável com a faixa". */
  @Prop({ default: '' }) readonly avisoInformativo!: string
  @Prop({ default: null }) readonly limite!: LimiteRigido | null
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ type: Boolean, default: false }) readonly gravando!: boolean
  @Prop({ default: 'decimal' }) readonly inputmode!: string
  @Prop({ default: '' }) readonly salvoEm!: string
  @Prop({ default: '' }) readonly idBase!: string

  readonly uid = novoId('afericao')

  get base(): string {
    return this.idBase || this.uid
  }
  get idCampo(): string {
    return `${this.base}-valor`
  }
  get idApoio(): string {
    return `${this.base}-apoio`
  }
  get idErro(): string {
    return `${this.base}-erro`
  }
  get descritoPor(): string | undefined {
    const ids = [this.idApoio, this.limite || this.erro ? this.idErro : ''].filter(Boolean)
    return ids.join(' ')
  }
  get textoDaSugestao(): string {
    return this.limite?.sugestao != null ? textoSugestao(this.limite.sugestao, this.unidadeApi || this.unidade) : ''
  }
}
</script>

<style scoped>
.linha { display: flex; flex-direction: column; gap: 8px; min-height: 68px; padding: 10px 16px; border-radius: 16px; box-shadow: inset 0 -1px 0 var(--color-line); }
.principal { display: flex; align-items: center; justify-content: space-between; gap: 16px; flex-wrap: wrap; }
.esquerda { display: flex; flex-direction: column; gap: 4px; min-width: 0; flex: 1 1 200px; }
.nome { font-size: var(--fs-lead); font-weight: 700; }
.apoio-linha { display: flex; align-items: center; gap: 6px; font-size: var(--fs-small); color: var(--color-ink-3); }
.apoio-linha.fora { color: var(--color-warning); font-weight: 700; }
.apoio-linha.contando { color: var(--color-pine-dark); font-weight: 700; }
.apoio-linha.info { color: var(--color-offline); }
.apoio-linha.salvo { color: var(--color-pine-dark); }
.direita { display: flex; align-items: baseline; gap: 8px; }
.valor {
  width: 5.2ch; min-width: 96px; max-width: 180px; min-height: var(--field-h); padding: 2px 12px; border: 0; border-bottom: 3px solid transparent; border-radius: var(--radius-field);
  background: var(--color-sand); box-shadow: inset 0 -2px 0 var(--color-line-strong); text-align: right; font-size: var(--fs-value-lg); line-height: 1.1; color: var(--color-ink);
}
/* Campo visível em repouso (areia + linha inferior) para parecer editável; hover tonal. */
.valor:hover { background: var(--color-pine-light); }
.valor:focus-visible { outline: var(--focus-ring); outline-offset: 2px; }
.valor::placeholder { color: var(--color-ink-3); }
.unidade { min-width: 3ch; font-size: var(--fs-body); color: var(--color-ink-2); }
.e-fora { background: var(--color-warning-bg); }
.e-fora .valor { color: var(--color-warning); background: var(--color-surface); }
.e-contando { background: var(--color-pine-light); }
.e-erro .valor { color: var(--color-critical); background: var(--color-surface); border-bottom-color: var(--color-critical); }
.bloqueio { display: flex; flex-direction: column; gap: 10px; align-items: flex-start; }
.mensagem-erro { display: flex; align-items: flex-start; gap: 8px; margin: 0; font-size: 15px; font-weight: 700; color: var(--color-critical); }
.erro-geral { color: var(--color-critical); font-size: 14px; }
@media (max-width: 899px) { .valor { font-size: var(--fs-value-lg); } }
</style>
