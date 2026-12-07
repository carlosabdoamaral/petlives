<template>
  <div class="faixa" :class="tom" :role="tom === 'critico' ? 'alert' : 'status'">
    <Icone :nome="iconeEfetivo" :tamanho="24" />
    <span class="texto"><slot /></span>
    <div v-if="$slots.acao" class="acao"><slot name="acao" /></div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'

const ICONES_PADRAO: Record<string, NomeIcone> = { atencao: 'alert-triangle', info: 'info', critico: 'alert-octagon', pinho: 'check-circle', offline: 'cloud-off' }

/**
 * Banner/faixa (padding 16/24, raio 24, texto 16/700, ação à direita). Tom semântico, sempre com ícone e texto.
 * Ex.: faixa de conflitos do Painel (`atencao` + botão escuro "Revisar" no slot `acao`).
 */
@Component({ components: { Icone } })
export default class FaixaAviso extends Vue {
  @Prop({ default: 'atencao' }) readonly tom!: 'atencao' | 'info' | 'critico' | 'pinho' | 'offline'
  @Prop({ default: undefined }) readonly icone!: NomeIcone | undefined
  get iconeEfetivo(): NomeIcone {
    return this.icone ?? ICONES_PADRAO[this.tom]
  }
}
</script>

<style scoped>
.faixa { display: flex; align-items: center; gap: 14px; padding: 16px 24px; border-radius: var(--radius-kpi); }
.texto { flex: 1; min-width: 0; font-size: 16px; font-weight: 700; line-height: 1.35; }
.acao { flex: none; }
.atencao { background: var(--color-warning-bg); color: var(--color-warning); }
.info { background: var(--color-info-bg); color: var(--color-info); }
.critico { background: var(--color-critical-bg); color: var(--color-critical); }
.pinho { background: var(--color-pine-light); color: var(--color-pine-dark); }
.offline { background: var(--color-offline-bg); color: var(--color-offline); }
@media (max-width: 899px) { .faixa { flex-wrap: wrap; padding: 16px 20px; } .acao { width: 100%; } }
</style>
