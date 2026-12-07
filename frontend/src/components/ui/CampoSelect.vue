<template>
  <div class="campo" :class="{ 'com-erro': !!erro }">
    <label :for="id" class="rotulo">{{ rotulo }}<span v-if="obrigatorio" class="obrigatorio"> (obrigatório)</span></label>
    <div class="envoltorio">
      <select
        :id="id"
        ref="entrada"
        class="entrada"
        :value="modelValue ?? ''"
        :disabled="desabilitado"
        :required="obrigatorio"
        :aria-invalid="erro ? 'true' : undefined"
        :aria-describedby="descritoPor"
        @change="aoMudar"
        @blur="$emit('blur')"
      >
        <option v-if="placeholder" value="">{{ placeholder }}</option>
        <option v-for="o in opcoes" :key="o.valor" :value="o.valor" :disabled="o.desabilitada">{{ o.rotulo }}</option>
      </select>
      <Icone nome="chevron-down" :tamanho="18" class="seta" />
    </div>
    <p v-if="apoio" :id="idApoio" class="apoio-campo">{{ apoio }}</p>
    <p v-if="erro" :id="idErro" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erro }}</span></p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { OpcaoUi } from '@/types/ui'
import { novoId } from '@/utils/ids'

/** Select nativo estilizado, com rótulo e erro (mesmo visual de CampoTexto). v-model no `valor` da opção ('' = sem escolha). */
@Component({ components: { Icone }, emits: ['update:modelValue', 'blur'] })
export default class CampoSelect extends Vue {
  @Prop({ default: '' }) readonly modelValue!: string | null
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ required: true }) readonly opcoes!: OpcaoUi[]
  /** Texto da opção vazia (ex.: "Selecione"). Sem ele não há opção vazia. */
  @Prop({ default: '' }) readonly placeholder!: string
  @Prop({ type: Boolean, default: false }) readonly obrigatorio!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean
  @Prop({ default: '' }) readonly idCampo!: string

  readonly idGerado = novoId('select')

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

  aoMudar(e: Event): void {
    this.$emit('update:modelValue', (e.target as HTMLSelectElement).value)
  }
  focar(): void {
    ;(this.$refs.entrada as HTMLSelectElement | undefined)?.focus()
  }
}
</script>

<style scoped src="./campo.css"></style>
<style scoped>
.envoltorio { position: relative; }
.entrada { appearance: none; -webkit-appearance: none; padding-right: 44px; }
.seta { position: absolute; right: 14px; top: 50%; transform: translateY(-50%); pointer-events: none; color: var(--color-ink-2); }
</style>
