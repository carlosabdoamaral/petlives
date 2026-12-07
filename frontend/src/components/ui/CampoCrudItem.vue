<template>
  <CampoTexto v-if="campo.tipo === 'texto' || campo.tipo === 'numero'" :id-campo="idCampo" :rotulo="campo.rotulo" :obrigatorio="campo.obrigatorio" :apoio="campo.apoio" :placeholder="campo.placeholder" :somente-leitura="campo.somenteLeitura" :inputmode="campo.tipo === 'numero' ? 'decimal' : ''" :model-value="textoExibido" :erro="erro" @update:model-value="(v: string | number | null) => digitar(String(v ?? ''))" />
  <CampoSelect v-else-if="campo.tipo === 'select'" :id-campo="idCampo" :rotulo="campo.rotulo" :obrigatorio="campo.obrigatorio" :apoio="campo.apoio" :opcoes="campo.opcoes || []" placeholder="Selecione" :desabilitado="campo.somenteLeitura" :model-value="String(valor ?? '')" :erro="erro" @update:model-value="(v: string | null) => $emit('alterar', v)" />
  <CampoArea v-else-if="campo.tipo === 'area'" :id-campo="idCampo" :rotulo="campo.rotulo" :obrigatorio="campo.obrigatorio" :apoio="campo.apoio" :placeholder="campo.placeholder" :linhas="campo.linhas || 3" :model-value="String(valor ?? '')" :erro="erro" @update:model-value="(v: string | null) => $emit('alterar', v)" />
  <div v-else class="campo-segmentado">
    <span class="rotulo-seg">{{ campo.rotulo }}<span v-if="campo.obrigatorio" class="obrig"> (obrigatório)</span></span>
    <ControleSegmentado :rotulo="campo.rotulo" :opcoes="opcoes" :model-value="valorSegmentado" @update:model-value="(v: string | null) => escolher(v)" />
    <p v-if="campo.apoio" class="apoio-campo">{{ campo.apoio }}</p>
    <p v-if="erro" :id="`${idCampo}-erro`" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erro }}</span></p>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import CampoArea from './CampoArea.vue'
import CampoSelect from './CampoSelect.vue'
import CampoTexto from './CampoTexto.vue'
import ControleSegmentado from './ControleSegmentado.vue'
import Icone from './Icone.vue'
import type { CampoCrud, OpcaoUi } from '@/types/ui'
import { lerDecimal } from '@/utils/formatacao'

/**
 * Renderiza um `CampoCrud` com o componente certo (texto, numero, select, area, segmentado, sim-nao).
 * Uso interno do FormularioCrud. Emite `alterar` com o valor já convertido
 * (numero → number | texto parcial; sim-nao → boolean).
 */
@Component({ components: { CampoArea, CampoSelect, CampoTexto, ControleSegmentado, Icone }, emits: ['alterar'] })
export default class CampoCrudItem extends Vue {
  @Prop({ required: true }) readonly campo!: CampoCrud
  @Prop({ default: null }) readonly valor!: unknown
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ required: true }) readonly idCampo!: string

  /** Texto digitado em campo numérico (preserva "39,50" e "39,"). */
  buffer: string | null = null

  get textoExibido(): string {
    const v = this.valor
    if (this.campo.tipo === 'numero') {
      const b = this.buffer
      if (b !== null && (b === '' ? v === null || v === undefined : typeof v === 'string' || lerDecimal(b) === v)) return b
      return typeof v === 'number' ? String(v).replace('.', ',') : String(v ?? '')
    }
    return String(v ?? '')
  }
  get opcoes(): OpcaoUi[] {
    return this.campo.tipo === 'sim-nao' ? [{ valor: 'sim', rotulo: 'Sim' }, { valor: 'nao', rotulo: 'Não' }] : (this.campo.opcoes ?? [])
  }
  get valorSegmentado(): string | null {
    const v = this.valor
    if (this.campo.tipo === 'sim-nao') return v === true ? 'sim' : v === false ? 'nao' : null
    return v === undefined || v === null || v === '' ? null : String(v)
  }

  digitar(texto: string): void {
    if (this.campo.tipo === 'numero') {
      this.buffer = texto
      const n = lerDecimal(texto)
      this.$emit('alterar', texto.trim() === '' ? null : (n ?? texto))
      return
    }
    this.$emit('alterar', texto)
  }
  escolher(v: string | null): void {
    this.$emit('alterar', this.campo.tipo === 'sim-nao' ? v === 'sim' : v)
  }
}
</script>

<style scoped>
.campo-segmentado { display: flex; flex-direction: column; gap: 6px; }
.rotulo-seg { font-size: var(--fs-support); font-weight: 700; }
.obrig { font-weight: 400; color: var(--color-ink-2); }
.apoio-campo { font-size: var(--fs-small); color: var(--color-ink-3); }
.mensagem-erro { display: flex; gap: 8px; align-items: flex-start; color: var(--color-critical); font-size: 15px; font-weight: 700; }
</style>
