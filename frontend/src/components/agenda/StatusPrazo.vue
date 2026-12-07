<template>
  <span class="status" :class="classe">
    <Icone :nome="icone" :tamanho="16" />
    <span>{{ texto }}</span>
    <small v-if="apoio" class="apoio">{{ apoio }}</small>
  </span>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { Severity } from '@/types/alerta'

const ICONES: Record<Severity, NomeIcone> = { CRITICAL: 'alert-octagon', WARNING: 'alert-triangle', INFO: 'info' }
const CLASSES: Record<Severity, string> = { CRITICAL: 'critico', WARNING: 'atencao', INFO: 'informativo' }

/** Status de prazo ou de execução ("Atrasada 18 d", "em 18 dias", "atrasada 40 min"): ícone + texto + cor, nunca só cor. */
@Component({ components: { Icone } })
export default class StatusPrazo extends Vue {
  @Prop({ required: true }) readonly texto!: string
  @Prop({ required: true }) readonly severidade!: Severity
  /** Orientação de apoio (ex.: VAC-AGENDA-03). Opcional. */
  @Prop({ type: String, default: '' }) readonly apoio!: string

  get icone(): NomeIcone {
    return ICONES[this.severidade]
  }
  get classe(): string {
    return CLASSES[this.severidade]
  }
}
</script>

<style scoped>
.status { display: inline-flex; align-items: center; gap: 5px; flex-wrap: wrap; font-size: 14px; font-weight: 700; white-space: nowrap; }
.apoio { flex-basis: 100%; font-size: var(--fs-support); font-weight: 400; color: var(--color-ink-2); white-space: normal; }
.critico { color: var(--color-critical); }
.atencao { color: var(--color-warning); }
.informativo { color: var(--color-info); }
</style>
