<template>
  <div class="pagina">
    <section class="bloco" aria-labelledby="titulo-sem-permissao">
      <Icone nome="lock" :tamanho="40" class="icone" />
      <h1 id="titulo-sem-permissao">Sem permissão</h1>
      <p>Você não tem acesso a esta área.</p>
      <BotaoPl :tamanho="48" :para="inicio">Voltar ao início</BotaoPl>
    </section>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import { SessaoStore } from '@/stores/SessaoStore'

/** Estado padrão "Sem permissão" (telas.md §3.0): ícone de cadeado, H1 26 e "Voltar ao início". A API sempre revalida. */
@Component({ components: { BotaoPl, Icone } })
export default class SemPermissaoView extends Vue {
  get inicio(): string {
    return SessaoStore.instancia.rotaInicial
  }
}
</script>

<style scoped>
.bloco { display: flex; flex-direction: column; align-items: flex-start; gap: 12px; padding: 24px 0; max-width: 520px; }
.icone { color: var(--color-ink-3); }
h1 { font-size: var(--fs-h1); line-height: 1.15; }
p { color: var(--color-ink-2); font-size: var(--fs-lead); }
</style>
