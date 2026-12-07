<template>
  <aside class="demo-faixa" aria-label="Aviso de demonstração">
    <span class="texto">Ambiente de demonstração — dados fictícios</span>
    <span v-if="!confirmando" class="acoes">
      <button type="button" class="link" @click="confirmando = true">Restaurar dados da demonstração</button>
    </span>
    <span v-else class="acoes" role="group" aria-label="Confirmar restauração">
      <span class="pergunta">Descartar o que foi alterado e voltar aos dados originais?</span>
      <button type="button" class="link forte" @click="restaurar">Sim, restaurar</button>
      <button type="button" class="link" @click="confirmando = false">Cancelar</button>
    </span>
  </aside>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import { restaurarBanco } from '@/demo/banco'

/**
 * Faixa discreta do build de demonstração (só é carregada com `__DEMO__`). A ação "Restaurar dados da demonstração"
 * regenera o banco simulado (os mesmos ids, por isso os links continuam valendo) e recarrega a página.
 */
@Component
export default class DemoBanner extends Vue {
  confirmando = false

  restaurar(): void {
    restaurarBanco()
    window.location.reload()
  }
}
</script>

<style scoped>
.demo-faixa {
  display: flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 4px 16px;
  min-height: 30px; padding: 2px 16px; background: var(--color-info-bg); color: var(--color-info);
  font-size: var(--fs-small); line-height: 1.3; text-align: center;
}
.texto { font-weight: 700; }
.acoes { display: inline-flex; flex-wrap: wrap; align-items: center; justify-content: center; gap: 4px 12px; }
.pergunta { color: var(--color-ink-2); }
.link {
  background: none; border: 0; padding: 4px 2px; min-height: 28px; font: inherit; color: var(--color-info); text-decoration: underline;
  text-underline-offset: 2px; cursor: pointer; border-radius: 6px;
}
.link.forte { font-weight: 700; }
/* Toque: alvo de 44 px sem aumentar a faixa visualmente (área extra por pseudo-elemento). */
@media (pointer: coarse), (max-width: 899px) { .link { position: relative; min-height: 32px; } .link::after { content: ''; position: absolute; inset: -6px -4px; } }
.link:hover { color: var(--color-ink); }
.link:focus-visible { outline: 3px solid var(--color-pine); outline-offset: 2px; }
</style>
