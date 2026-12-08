<template>
  <span class="selo">
    <Icone nome="history" :tamanho="16" />
    <span>{{ original ? 'Versão original, preservada' : 'corrigida' }}</span>
  </span>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'

/** Selo "corrigida" (registro com nova versão) ou, com `original`, "Versão original, preservada". */
@Component({ components: { Icone } })
export default class SeloCorrigida extends Vue {
  @Prop({ type: Boolean, default: false }) readonly original!: boolean
}
</script>

<style scoped>
.selo { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-severity); background: var(--color-corrected-bg); color: var(--color-corrected); font-size: 13px; font-weight: 700; line-height: 1.25; white-space: nowrap; }
</style>
