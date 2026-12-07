<template>
  <Cartao titulo="Genealogia">
    <Carregando v-if="carregando" :quantidade="4" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />
    <template v-else-if="dados">
      <p class="apoio">Três gerações de ancestrais. Parentes de fora do sistema aparecem com o selo "externo".</p>
      <ArvoreGenealogia :raiz="dados.root" :filhotes="dados.offspring" :geracoes="3" />
    </template>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ArvoreGenealogia from '@/components/animal/ArvoreGenealogia.vue'
import Cartao from '@/components/ui/Cartao.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import { mensagemDeErro } from '@/services/api'
import { obterGenealogia } from '@/services/animais'
import type { AnimalDetail, GenealogyResponse } from '@/types/animal'

/** Aba "Genealogia": árvore de 3 gerações (N10). */
@Component({ components: { ArvoreGenealogia, Cartao, Carregando, EstadoErro } })
export default class AbaGenealogia extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail

  dados: GenealogyResponse | null = null
  carregando = true
  erro = ''

  async mounted(): Promise<void> {
    await this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.dados = await obterGenealogia(this.animal.id, 3)
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }
}
</script>

<style scoped>
.apoio { font-size: var(--fs-support); color: var(--color-ink-2); margin: 0 0 16px; }
</style>
