<template>
  <div class="acesso">
    <main class="coluna">
      <img class="logo" :src="logo" alt="PetLives: saúde animal em campo" width="190" />
      <section class="cartao" :aria-labelledby="idTitulo">
        <h1 :id="idTitulo">{{ titulo }}</h1>
        <p v-if="apoio" class="apoio-titulo">{{ apoio }}</p>
        <slot />
      </section>
    </main>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { novoId } from '@/utils/ids'

/**
 * Moldura das telas públicas (entrar, esqueci a senha, redefinir senha, 404): fundo ground, logo vertical e
 * cartão central de 440 px (raio 28, padding 32). O H1 do cartão vale 30 px.
 */
@Component
export default class CartaoAcesso extends Vue {
  @Prop({ required: true }) readonly titulo!: string
  @Prop({ default: '' }) readonly apoio!: string
  readonly idTitulo = novoId('acesso-titulo')
  /** Respeita a base do build (GitHub Pages serve a demonstração em /petlives/). */
  readonly logo = `${import.meta.env.BASE_URL}logo-petlives.png`
}
</script>

<style scoped>
.acesso { min-height: 100vh; display: flex; justify-content: center; padding: 24px 16px; background: var(--color-ground); }
.coluna { width: 100%; max-width: 440px; display: flex; flex-direction: column; align-items: center; gap: 16px; }
.logo { height: auto; max-width: 190px; }
.cartao { width: 100%; background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: 24px; display: flex; flex-direction: column; gap: 16px; }
.cartao h1 { font-size: var(--fs-modal-title); line-height: 1.15; }
.apoio-titulo { margin-top: -10px; color: var(--color-ink-2); font-size: 15px; }
</style>
