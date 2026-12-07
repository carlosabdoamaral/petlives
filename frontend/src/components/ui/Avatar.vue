<template>
  <span class="avatar" :class="tom" :style="{ width: `${tamanho}px`, height: `${tamanho}px`, fontSize: `${Math.round(tamanho * 0.36)}px` }" aria-hidden="true">{{ sigla }}</span>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { iniciais } from '@/utils/formatacao'

/** Avatar circular com iniciais (decorativo: o nome sempre aparece em texto ao lado). `corrigido` = areia/terracota do usuário; `pinho` = animais. */
@Component
export default class Avatar extends Vue {
  @Prop({ required: true }) readonly nome!: string
  @Prop({ default: 40 }) readonly tamanho!: number
  @Prop({ default: 'corrigido' }) readonly tom!: 'corrigido' | 'pinho'
  get sigla(): string {
    return iniciais(this.nome)
  }
}
</script>

<style scoped>
.avatar { flex: none; display: inline-flex; align-items: center; justify-content: center; border-radius: 50%; font-weight: 700; }
.corrigido { background: var(--color-corrected-bg); color: var(--color-corrected); }
.pinho { background: var(--color-pine-light); color: var(--color-pine-dark); }
</style>
