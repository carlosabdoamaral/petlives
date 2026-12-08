<template>
  <div class="filtro">
    <label :for="id" class="rotulo">{{ rotulo }}</label>
    <div class="envoltorio">
      <select :id="id" class="entrada" :value="modelValue" @change="aoMudar">
        <option v-for="o in opcoes" :key="o.valor" :value="o.valor">{{ o.rotulo }}</option>
      </select>
      <Icone nome="chevron-down" :tamanho="18" class="seta" />
    </div>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import type { OpcaoUi } from '@/types/ui'
import { novoId } from '@/utils/ids'

/**
 * Filtro de toolbar (telas.md §1.2): rótulo de 12 px sobre um select de 44 px, branco, raio 22, largura mínima 180 px.
 * Inclua a opção "todos" como primeira opção com `valor` vazio. v-model no `valor` da opção.
 */
@Component({ components: { Icone }, emits: ['update:modelValue'] })
export default class FiltroSelect extends Vue {
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ required: true }) readonly opcoes!: OpcaoUi[]
  @Prop({ default: '' }) readonly modelValue!: string
  /** Id do select (padrão: gerado); útil para testes e links de rótulo. */
  @Prop({ default: '' }) readonly idCampo!: string
  readonly uid = novoId('filtro')

  get id(): string {
    return this.idCampo || this.uid
  }

  aoMudar(e: Event): void {
    this.$emit('update:modelValue', (e.target as HTMLSelectElement).value)
  }
}
</script>

<style scoped>
.filtro { display: flex; flex-direction: column; gap: 4px; min-width: min(160px, 100%); flex: 0 1 auto; }
.rotulo { padding-left: 12px; font-size: var(--fs-label); color: var(--color-ink-3); }
.envoltorio { position: relative; }
.entrada {
  appearance: none; -webkit-appearance: none; width: 100%; height: var(--pill-h); padding: 0 40px 0 16px; border: 0; border-radius: calc(var(--pill-h) / 2); text-overflow: ellipsis;
  background: var(--color-surface); box-shadow: var(--shadow-card); font-size: var(--fs-button); color: var(--color-ink);
}
.seta { position: absolute; right: 14px; top: 50%; transform: translateY(-50%); pointer-events: none; color: var(--color-ink-2); }
/* 16 px no mobile: abaixo disso o iOS dá zoom ao focar o campo. */
@media (max-width: 899px) { .filtro { flex: 1 1 140px; } .entrada { font-size: 16px; } }
</style>
