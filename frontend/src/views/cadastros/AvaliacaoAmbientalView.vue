<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import { PAGINAS } from '@/data/paginas'

/** Placeholder da fase 1: o agente da funcionalidade substitui este arquivo (mantenha o nome e o caminho). */
@Component({ components: { CabecalhoPagina } })
export default class AvaliacaoAmbientalView extends Vue {
  readonly titulo: string = PAGINAS.avaliacaoAmbiental.titulo
}
</script>
