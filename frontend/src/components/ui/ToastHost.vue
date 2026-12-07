<template>
  <div class="host" role="status" aria-live="polite" aria-atomic="false">
    <div v-for="a in avisos" :key="a.id" class="aviso">
      <span class="texto">{{ a.texto }}</span>
      <button v-if="a.rotuloAcao" type="button" class="acao" @click="$emit('acionar', a.id)">{{ a.rotuloAcao }}</button>
      <button type="button" class="fechar" aria-label="Fechar aviso" @click="$emit('fechar', a.id)"><Icone nome="x" :tamanho="18" /></button>
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from './Icone.vue'
import type { Aviso } from '@/types/ui'

/** Toasts inferiores (16 px, fundo tinta, `role="status"`) com botão de fechar. Montado uma vez no App.vue com os avisos da LayoutStore. */
@Component({ components: { Icone }, emits: ['acionar', 'fechar'] })
export default class ToastHost extends Vue {
  @Prop({ default: () => [] }) readonly avisos!: Aviso[]
}
</script>

<style scoped>
/* Acima da barra de ações (quando houver) e ao lado do menu: centraliza na área de conteúdo, não na janela. */
.host { position: fixed; z-index: 80; left: var(--sidebar-current); right: 0; bottom: var(--toast-bottom); display: flex; flex-direction: column; align-items: center; gap: 8px; pointer-events: none; padding: 0 16px; }
.aviso { pointer-events: auto; display: flex; align-items: center; gap: 16px; padding: 14px 20px; border-radius: 16px; background: var(--color-ink); color: var(--color-on-ink); font-size: 16px; box-shadow: var(--shadow-modal); max-width: 100%; }
.acao { border: 0; background: transparent; color: var(--color-on-ink); font-weight: 700; font-size: 15px; text-decoration: underline; padding: 6px 4px; min-height: 40px; }
.acao:focus-visible, .fechar:focus-visible { outline: var(--focus-ring-on-dark); }
.fechar { flex: none; width: 40px; height: 40px; margin: -8px -10px -8px 0; border: 0; border-radius: 50%; background: transparent; color: var(--color-on-ink); display: inline-flex; align-items: center; justify-content: center; }
.fechar:hover { background: var(--on-dark-hover-strong); }
</style>
