<template>
  <section class="nota" aria-labelledby="demo-nota-titulo">
    <h2 id="demo-nota-titulo">Demonstração</h2>
    <p>Dados fictícios. Escolha um usuário (a senha de todos é <strong>{{ senha }}</strong>):</p>
    <ul>
      <li v-for="u in usuarios" :key="u.email">
        <button type="button" class="usuario" @click="$emit('escolher', { email: u.email, senha })">
          <span class="email">{{ u.email }}</span>
          <span class="descricao">{{ u.descricao }}</span>
        </button>
      </li>
    </ul>
  </section>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import { SENHA_DEMO, USUARIOS_DEMO, type UsuarioDemoInfo } from '@/demo/usuariosDemo'

/** Nota da tela de entrada do build de demonstração: lista os usuários e preenche e-mail e senha ao clicar. */
@Component({ emits: ['escolher'] })
export default class DemoNotaLogin extends Vue {
  readonly usuarios: readonly UsuarioDemoInfo[] = USUARIOS_DEMO
  readonly senha = SENHA_DEMO
}
</script>

<style scoped>
.nota { border-top: 1px solid var(--color-line); padding-top: 16px; display: flex; flex-direction: column; gap: 8px; }
h2 { font-size: var(--fs-support); font-family: var(--font-body); font-weight: 700; color: var(--color-info); }
p { font-size: var(--fs-small); color: var(--color-ink-2); }
ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 4px; }
.usuario {
  width: 100%; display: flex; flex-direction: column; align-items: flex-start; gap: 0; text-align: left; cursor: pointer;
  background: var(--color-sand); border: 0; border-radius: var(--radius-icon); padding: 8px 12px; font: inherit; color: var(--color-ink);
}
.usuario:hover { background: var(--color-pine-light); }
.usuario:focus-visible { outline: 3px solid var(--color-pine); outline-offset: 2px; }
.email { font-size: var(--fs-small); font-weight: 700; word-break: break-all; }
.descricao { font-size: var(--fs-label); color: var(--color-ink-3); }
</style>
