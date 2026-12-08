<template>
  <span class="selo" :class="[classe, `t-${tamanho}`]">
    <Icone :nome="icone" :tamanho="16" />
    <span>{{ rotulo }}</span>
  </span>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { Severity } from '@/types/alerta'

const INFO: Record<Severity, { rotulo: string; icone: NomeIcone; classe: string }> = {
  CRITICAL: { rotulo: 'Crítico', icone: 'alert-octagon', classe: 'critico' },
  WARNING: { rotulo: 'Atenção', icone: 'alert-triangle', classe: 'atencao' },
  INFO: { rotulo: 'Informativo', icone: 'info', classe: 'informativo' },
}

/** Selo de severidade (pílula): ícone + texto + cor, nunca só cor. Recebe o enum da API (`AlertDto.severity`). */
@Component({ components: { Icone } })
export default class SeloSeveridade extends Vue {
  @Prop({ required: true }) readonly severidade!: Severity
  /** Tamanho da fonte em px (13 em listas, 14 no sistema). */
  @Prop({ default: 13 }) readonly tamanho!: 13 | 14
  /** Troca o texto padrão (ex.: "Conflito" no centro de sincronização). */
  @Prop({ default: undefined }) readonly texto!: string | undefined

  get rotulo(): string {
    return this.texto ?? INFO[this.severidade].rotulo
  }
  get icone(): NomeIcone {
    return INFO[this.severidade].icone
  }
  get classe(): string {
    return INFO[this.severidade].classe
  }
}
</script>

<style scoped>
.selo { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-severity); font-weight: 700; line-height: 1.25; white-space: nowrap; }
.t-13 { font-size: 13px; }
.t-14 { font-size: 14px; }
.critico { background: var(--color-critical-bg); color: var(--color-critical); }
.atencao { background: var(--color-warning-bg); color: var(--color-warning); }
.informativo { background: var(--color-info-bg); color: var(--color-info); }
</style>
