<template>
  <div class="campo" :class="{ 'com-erro': !!erro }">
    <label :for="id" class="rotulo">{{ rotulo }}<span v-if="obrigatorio" class="obrigatorio"> (obrigatório)</span></label>
    <div class="envoltorio">
      <input
        :id="id"
        ref="entrada"
        class="entrada"
        :class="{ 'com-botao': revelavel }"
        :type="tipoEfetivo"
        :name="nome || undefined"
        :value="modelValue ?? ''"
        :placeholder="placeholder || undefined"
        :disabled="desabilitado"
        :readonly="somenteLeitura"
        :autocomplete="autocomplete || undefined"
        :inputmode="(inputmode || undefined) as InputMode"
        :maxlength="maxlength || undefined"
        :required="obrigatorio"
        :aria-invalid="erro ? 'true' : undefined"
        :aria-describedby="descritoPor"
        @input="aoDigitar"
        @blur="$emit('blur')"
      />
      <button v-if="revelavel" type="button" class="alternar" :aria-pressed="visivel" @click="visivel = !visivel">
        {{ visivel ? 'Ocultar senha' : 'Mostrar senha' }}
      </button>
    </div>
    <p v-if="apoio" :id="idApoio" class="apoio-campo">{{ apoio }}</p>
    <p v-if="erro" :id="idErro" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erro }}</span></p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import { novoId } from '@/utils/ids'

type InputMode = 'search' | 'numeric' | 'email' | 'text' | 'none' | 'tel' | 'url' | 'decimal' | undefined

/**
 * Campo de texto com rótulo e erro (altura `--field-h`, fundo areia). v-model em string
 * (use `inputmode="decimal"` para números; `lerDecimal` de utils/formatacao aceita vírgula).
 * `revelavel` + `tipo="password"` mostra o botão "Mostrar senha". Erro: borda inferior 3 px,
 * ícone e mensagem ligados por `aria-describedby`. `focar()` põe o foco no campo.
 */
@Component({ components: { Icone }, emits: ['update:modelValue', 'blur'] })
export default class CampoTexto extends Vue {
  @Prop({ default: '' }) readonly modelValue!: string | number | null
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ default: 'text' }) readonly tipo!: string
  @Prop({ type: Boolean, default: false }) readonly obrigatorio!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ default: '' }) readonly placeholder!: string
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean
  @Prop({ type: Boolean, default: false }) readonly somenteLeitura!: boolean
  @Prop({ default: '' }) readonly autocomplete!: string
  @Prop({ default: '' }) readonly inputmode!: string
  @Prop({ default: 0 }) readonly maxlength!: number
  @Prop({ default: '' }) readonly nome!: string
  @Prop({ type: Boolean, default: false }) readonly revelavel!: boolean
  /** Id do input; padrão gerado (único). */
  @Prop({ default: '' }) readonly idCampo!: string

  visivel = false
  readonly idGerado = novoId('campo')

  get id(): string {
    return this.idCampo || this.idGerado
  }
  get idApoio(): string {
    return `${this.id}-apoio`
  }
  get idErro(): string {
    return `${this.id}-erro`
  }
  get descritoPor(): string | undefined {
    const ids = [this.apoio ? this.idApoio : '', this.erro ? this.idErro : ''].filter(Boolean)
    return ids.length ? ids.join(' ') : undefined
  }
  get tipoEfetivo(): string {
    return this.revelavel && this.tipo === 'password' && this.visivel ? 'text' : this.tipo
  }

  aoDigitar(e: Event): void {
    this.$emit('update:modelValue', (e.target as HTMLInputElement).value)
  }
  focar(): void {
    ;(this.$refs.entrada as HTMLInputElement | undefined)?.focus()
  }
}
</script>

<style scoped src="./campo.css"></style>
<style scoped>
.envoltorio { position: relative; }
.entrada.com-botao { padding-right: 120px; }
.alternar {
  position: absolute; right: 0; top: 0; height: var(--field-h); padding: 0 16px; border: 0; border-radius: var(--radius-field);
  background: transparent; color: var(--color-pine-dark); font-size: var(--fs-support); font-weight: 700;
}
.alternar:hover { background: var(--color-pine-light); }
</style>
