<template>
  <span class="selo">
    <Icone nome="alert-triangle" :tamanho="16" />
    <span>Pendente de validação veterinária</span>
  </span>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'

/** Selo atenção para faixas de referência e regras de alerta com `validated = false` (telas.md §3.14). */
@Component({ components: { Icone } })
export default class SeloPendenteValidacao extends Vue {}
</script>

<style scoped>
.selo { display: inline-flex; align-items: center; gap: 6px; padding: 4px 10px; border-radius: var(--radius-badge-severity); background: var(--color-warning-bg); color: var(--color-warning); font-size: 13px; font-weight: 700; line-height: 1.25; }
</style>
