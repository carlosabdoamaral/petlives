<template>
  <div class="host" role="status" aria-live="polite" aria-atomic="false">
    <div v-for="a in avisos" :key="a.id" class="aviso">
      <span>{{ a.texto }}</span>
      <button v-if="a.rotuloAcao" type="button" class="acao" @click="$emit('acionar', a.id)">{{ a.rotuloAcao }}</button>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import type { Aviso } from '@/types/ui'

/** Toasts inferiores (16 px, fundo tinta, `role="status"`). Montado uma vez no App.vue com os avisos da LayoutStore. */
@Component({ emits: ['acionar'] })
export default class ToastHost extends Vue {
  @Prop({ default: () => [] }) readonly avisos!: Aviso[]
}
</script>

<style scoped>
.host { position: fixed; z-index: 80; left: 0; right: 0; bottom: 24px; display: flex; flex-direction: column; align-items: center; gap: 8px; pointer-events: none; padding: 0 16px; }
.aviso { pointer-events: auto; display: flex; align-items: center; gap: 16px; padding: 14px 20px; border-radius: 16px; background: var(--color-ink); color: #fff; font-size: 16px; box-shadow: var(--shadow-modal); max-width: 100%; }
.acao { border: 0; background: transparent; color: #fff; font-weight: 700; font-size: 15px; text-decoration: underline; padding: 6px 4px; min-height: 40px; }
.acao:focus-visible { outline: var(--focus-ring-on-dark); }
</style>
