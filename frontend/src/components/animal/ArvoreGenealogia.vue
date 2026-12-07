<template>
  <div class="arvore-wrap" role="region" tabindex="0" aria-label="Árvore genealógica; role a lateral para ver todas as gerações">
    <div class="arvore" role="list" :aria-label="`Genealogia de ${raiz.animal ? raiz.animal.name : 'animal'}: ${geracoes} gerações de ancestrais`" :style="estiloGrade">
      <div
        v-for="c in celulas"
        :key="c.chave"
        role="listitem"
        class="celula"
        :style="{ gridColumn: c.geracao + 1, gridRow: `${c.linhaInicial} / span ${c.linhas}` }"
      >
        <component
          :is="c.idLink ? 'RouterLink' : 'div'"
          :to="c.idLink ? `/animais/${c.idLink}` : undefined"
          class="no"
          :class="[`no-${c.tipo}`, { raiz: c.geracao === 0 }]"
          :aria-label="rotuloNo(c)"
        >
          <span class="papel">{{ c.papel }}</span>
          <span class="nome">{{ c.nome }}</span>
          <span v-if="c.detalhe" class="detalhe">{{ c.detalhe }}</span>
          <span v-if="c.tipo === 'externo'" class="selo-externo">externo</span>
          <span v-if="c.foraDoEscopo" class="fora">fora do seu escopo</span>
        </component>
      </div>
    </div>

    <section v-if="filhotes.length" class="filhos" aria-label="Filhos cadastrados">
      <h3>Filhos no sistema</h3>
      <ul>
        <li v-for="f in filhotes" :key="f.id"><RouterLink :to="`/animais/${f.id}`">{{ f.name }}</RouterLink></li>
      </ul>
    </section>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import type { AnimalRef } from '@/types/api'
import type { GenealogyNode } from '@/types/animal'
import { celulasGenealogia, type CelulaGenealogia } from '@/utils/genealogia'

/**
 * Árvore de 3 gerações em HTML/CSS (grade): o animal à esquerda, pais, avós e bisavós à direita (telas.md §3.8).
 * Nós internos no escopo são links; externos levam o selo "externo" e borda tracejada; desconhecidos dizem "Não informado".
 */
@Component({ components: { RouterLink } })
export default class ArvoreGenealogia extends Vue {
  @Prop({ required: true }) readonly raiz!: GenealogyNode
  @Prop({ default: () => [] }) readonly filhotes!: AnimalRef[]
  @Prop({ default: 3 }) readonly geracoes!: number

  get celulas(): CelulaGenealogia[] {
    return celulasGenealogia(this.raiz, Math.min(Math.max(this.geracoes, 1), 3))
  }
  get estiloGrade(): Record<string, string> {
    const linhas = Math.pow(2, Math.min(Math.max(this.geracoes, 1), 3))
    return { gridTemplateColumns: `repeat(${this.geracoes + 1}, minmax(180px, 1fr))`, gridTemplateRows: `repeat(${linhas}, minmax(76px, auto))` }
  }
  rotuloNo(c: CelulaGenealogia): string {
    const base = `${c.papel}: ${c.nome}`
    if (c.tipo === 'externo') return `${base}, animal externo ao sistema`
    if (c.tipo === 'desconhecido') return `${c.papel}: não informado`
    return c.idLink ? `${base}, abrir ficha` : base
  }
}
</script>

<style scoped>
.arvore-wrap { overflow-x: auto; padding: 6px; margin: -6px; }
.arvore { display: grid; gap: 12px 28px; min-width: 760px; }
.celula { display: flex; align-items: center; min-width: 0; }
.no { position: relative; display: flex; flex-direction: column; gap: 2px; width: 100%; min-height: 64px; padding: 10px 14px; border-radius: 16px; background: var(--color-sand); color: var(--color-ink); text-decoration: none; box-shadow: var(--shadow-hairline); }
a.no:hover { background: var(--color-pine-light); }
a.no:focus-visible { outline: 3px solid var(--color-pine); outline-offset: 2px; }
.no.raiz { background: var(--color-pine-light); }
.no-externo { background: var(--color-surface); box-shadow: none; border: 2px dashed var(--color-line-strong); }
.no-desconhecido { background: transparent; box-shadow: none; border: 2px dashed var(--color-line); color: var(--color-ink-3); }
.papel { font-size: var(--fs-label); color: var(--color-ink-3); }
.nome { font-size: 15px; font-weight: 700; overflow-wrap: anywhere; }
.detalhe { font-size: var(--fs-small); color: var(--color-ink-2); }
.selo-externo, .fora { align-self: flex-start; margin-top: 2px; padding: 1px 8px; border-radius: 999px; font-size: var(--fs-label); font-weight: 700; background: var(--color-offline-bg); color: var(--color-offline); }
.fora { background: var(--color-warning-bg); color: var(--color-warning); }
.filhos { margin-top: 24px; }
.filhos h3 { font-size: 16px; margin: 0 0 8px; }
.filhos ul { margin: 0; padding-left: 20px; }
.filhos a { color: var(--color-pine-dark); font-weight: 700; }
</style>
