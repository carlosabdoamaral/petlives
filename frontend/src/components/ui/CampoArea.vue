<template>
  <div class="campo" :class="{ 'com-erro': !!erro }">
    <label :for="id" class="rotulo">{{ rotulo }}<span v-if="obrigatorio" class="obrigatorio"> (obrigatório)</span></label>
    <textarea
      :id="id"
      ref="entrada"
      class="entrada area"
      :rows="linhas"
      :value="modelValue ?? ''"
      :placeholder="placeholder || undefined"
      :disabled="desabilitado"
      :maxlength="maxlength || undefined"
      :required="obrigatorio"
      :aria-invalid="erro ? 'true' : undefined"
      :aria-describedby="descritoPor"
      @input="aoDigitar"
      @blur="$emit('blur')"
    />
    <p v-if="apoio" :id="idApoio" class="apoio-campo">{{ apoio }}</p>
    <p v-if="erro" :id="idErro" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erro }}</span></p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import { novoId } from '@/utils/ids'

/** Área de texto com rótulo e erro (padding 14/16, raio 16, sem redimensionar). v-model em string. */
@Component({ components: { Icone }, emits: ['update:modelValue', 'blur'] })
export default class CampoArea extends Vue {
  @Prop({ default: '' }) readonly modelValue!: string | null
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ default: 3 }) readonly linhas!: number
  @Prop({ type: Boolean, default: false }) readonly obrigatorio!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: '' }) readonly apoio!: string
  @Prop({ default: '' }) readonly placeholder!: string
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean
  @Prop({ default: 0 }) readonly maxlength!: number
  @Prop({ default: '' }) readonly idCampo!: string

  readonly idGerado = novoId('area')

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

  aoDigitar(e: Event): void {
    this.$emit('update:modelValue', (e.target as HTMLTextAreaElement).value)
  }
  focar(): void {
    ;(this.$refs.entrada as HTMLTextAreaElement | undefined)?.focus()
  }
}
</script>

<style scoped src="./campo.css"></style>
<style scoped>
.area { height: auto; padding: 14px 16px; line-height: 1.4; resize: none; }
</style>
