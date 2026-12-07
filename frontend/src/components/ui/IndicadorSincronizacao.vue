<template>
  <div class="indicador" :class="estado" role="status" aria-live="polite">
    <Icone :nome="icone" :tamanho="26" :class="{ gira: estado === 'sincronizando' }" />
    <div class="textos">
      <div class="titulo">{{ titulo }}</div>
      <div v-if="apoio" class="apoio">{{ apoio }}</div>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { EstadoSincronizacao } from '@/types/alerta'
import { diasAte, formatarDataHora, formatarHora } from '@/utils/formatacao'

/**
 * Indicador de sincronização (4 estados). Nunca vermelho; ícone + texto sempre.
 * - offline: `quantidade` = registros pendentes de envio
 * - sincronizando: `atual` de `quantidade` registros
 * - sincronizado: "Tudo sincronizado"
 * - conflito: `quantidade` = registros em conflito
 * `ultima` (ISO) vira "Última sincronização hoje, 07:42".
 */
@Component({ components: { Icone } })
export default class IndicadorSincronizacao extends Vue {
  @Prop({ required: true }) readonly estado!: EstadoSincronizacao
  @Prop({ default: 0 }) readonly quantidade!: number
  @Prop({ default: 0 }) readonly atual!: number
  @Prop({ default: null }) readonly ultima!: string | null

  get icone(): NomeIcone {
    return { offline: 'cloud-off', sincronizando: 'sync', sincronizado: 'check-circle', conflito: 'alert-triangle' }[this.estado] as NomeIcone
  }
  get titulo(): string {
    const n = this.quantidade
    switch (this.estado) {
      case 'offline':
        return `Offline · ${n} ${n === 1 ? 'registro pendente' : 'registros pendentes'} de envio`
      case 'sincronizando':
        return `Sincronizando ${this.atual} de ${n} registros`
      case 'sincronizado':
        return 'Tudo sincronizado'
      default:
        return n === 1 ? '1 registro em conflito precisa de revisão' : `${n} registros em conflito precisam de revisão`
    }
  }
  get apoio(): string {
    if (!this.ultima) return ''
    const quando = diasAte(this.ultima) === 0 ? `hoje, ${formatarHora(this.ultima)}` : formatarDataHora(this.ultima)
    return `Última sincronização ${quando}`
  }
}
</script>

<style scoped>
.indicador { display: flex; align-items: center; gap: 12px; min-height: 56px; padding: 10px 16px; border-radius: var(--radius-sync); }
.offline { background: var(--color-offline-bg); color: var(--color-offline); }
.sincronizando, .sincronizado { background: var(--color-pine-light); color: var(--color-pine-dark); }
.conflito { background: var(--color-warning-bg); color: var(--color-warning); }
.textos { min-width: 0; }
.titulo { font-size: 15px; font-weight: 700; line-height: 1.3; }
.apoio { font-size: 13px; }
.gira { animation: giro 1.4s linear infinite; }
@keyframes giro { to { transform: rotate(360deg); } }
@media (prefers-reduced-motion: reduce) { .gira { animation: none; } }
</style>
