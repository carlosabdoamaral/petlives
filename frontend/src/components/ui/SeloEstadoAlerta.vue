<template>
  <span class="selo" :class="classe">
    <Icone :nome="icone" :tamanho="16" />
    <span>{{ rotulo }}</span>
  </span>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { NomeIcone } from '@/data/icones'
import type { AlertState } from '@/types/alerta'

const INFO: Record<AlertState, { rotulo: string; icone: NomeIcone; classe: string }> = {
  OPEN: { rotulo: 'Aberto', icone: 'dot-circle', classe: 'aberto' },
  ACKNOWLEDGED: { rotulo: 'Reconhecido', icone: 'eye', classe: 'reconhecido' },
  DISMISSED: { rotulo: 'Descartado', icone: 'x', classe: 'descartado' },
  RESOLVED: { rotulo: 'Resolvido', icone: 'check-circle', classe: 'resolvido' },
}

/** Selo de estado do alerta (raio 8 px, borda 1,5 px): ícone + texto. Recebe o enum da API (`AlertDto.state`). */
@Component({ components: { Icone } })
export default class SeloEstadoAlerta extends Vue {
  @Prop({ required: true }) readonly estado!: AlertState

  get rotulo(): string {
    return INFO[this.estado].rotulo
  }
  get icone(): NomeIcone {
    return INFO[this.estado].icone
  }
  get classe(): string {
    return INFO[this.estado].classe
  }
}
</script>

<style scoped>
.selo { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-state); border: 1.5px solid transparent; font-size: 13px; font-weight: 700; line-height: 1.25; white-space: nowrap; }
.aberto { background: var(--color-ink); color: var(--color-on-ink); border-color: var(--color-ink); }
.reconhecido { background: var(--color-surface); color: var(--color-ink); border-color: var(--color-ink); }
.descartado { background: var(--color-sand); color: var(--color-ink-2); border-color: var(--color-line-strong); }
.resolvido { background: var(--color-pine-light); color: var(--color-pine-dark); border-color: var(--color-pine-line); }
</style>
