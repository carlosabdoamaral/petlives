<template>
  <fieldset class="doses">
    <legend class="titulo">Protocolo de doses</legend>
    <p class="apoio">Cada dose tem a idade recomendada e o intervalo desde a dose anterior. Ao salvar, o conjunto de doses substitui o anterior.</p>
    <p v-if="doses.length === 0" class="apoio">Nenhuma dose cadastrada.</p>
    <ol class="lista">
      <li v-for="(d, i) in doses" :key="i" class="dose">
        <span class="numero" aria-hidden="true">{{ i + 1 }}</span>
        <CampoTexto :id-campo="`${uid}-nome-${i}`" :rotulo="`Dose ${i + 1}: nome`" :model-value="d.label" placeholder="Ex.: 1ª dose" @update:model-value="(v: string | number | null) => alterar(i, { label: String(v ?? '') })" />
        <CampoTexto :id-campo="`${uid}-idade-${i}`" rotulo="Idade (semanas)" inputmode="numeric" :model-value="d.ageWeeks ?? ''" @update:model-value="(v: string | number | null) => alterar(i, { ageWeeks: numero(v) })" />
        <CampoTexto :id-campo="`${uid}-int-${i}`" rotulo="Intervalo desde a anterior (dias)" inputmode="numeric" :model-value="d.intervalDaysFromPrevious ?? ''" @update:model-value="(v: string | number | null) => alterar(i, { intervalDaysFromPrevious: numero(v) })" />
        <div class="acoes-dose">
          <BotaoPl variante="texto" :tamanho="40" :desabilitado="i === 0" @click="mover(i, -1)">Subir</BotaoPl>
          <BotaoPl variante="texto" :tamanho="40" :desabilitado="i === doses.length - 1" @click="mover(i, 1)">Descer</BotaoPl>
          <BotaoPl variante="texto" :tamanho="40" @click="remover(i)">Remover</BotaoPl>
        </div>
      </li>
    </ol>
    <p v-if="erro" class="mensagem-erro"><Icone nome="alert-octagon" :tamanho="18" /><span>{{ erro }}</span></p>
    <div><BotaoPl variante="tonal" :tamanho="44" icone="plus" @click="adicionar">Adicionar dose</BotaoPl></div>
  </fieldset>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import Icone from '@/components/ui/Icone.vue'
import type { DoseVacina } from '@/types/admin'
import { lerDecimal } from '@/utils/formatacao'
import { novoId } from '@/utils/ids'

/** Editor do protocolo de doses de uma vacina (contratos §5.3 `VaccineDto.doses`; o PATCH substitui o conjunto inteiro). */
@Component({ components: { BotaoPl, CampoTexto, Icone }, emits: ['update:doses'] })
export default class DosesVacinaEditor extends Vue {
  @Prop({ default: () => [] }) readonly doses!: DoseVacina[]
  @Prop({ default: '' }) readonly erro!: string
  readonly uid = novoId('dose')

  numero(v: string | number | null): number | null {
    return typeof v === 'number' ? v : lerDecimal(String(v ?? ''))
  }
  alterar(i: number, parte: Partial<DoseVacina>): void {
    this.$emit('update:doses', this.doses.map((d, j) => (j === i ? { ...d, ...parte } : d)))
  }
  adicionar(): void {
    this.$emit('update:doses', [...this.doses, { code: '', doseNumber: this.doses.length + 1, label: '', ageWeeks: null, intervalDaysFromPrevious: null }])
  }
  remover(i: number): void {
    this.$emit('update:doses', this.doses.filter((_d, j) => j !== i))
  }
  mover(i: number, delta: -1 | 1): void {
    const alvo = i + delta
    if (alvo < 0 || alvo >= this.doses.length) return
    const copia = [...this.doses]
    ;[copia[i], copia[alvo]] = [copia[alvo], copia[i]]
    this.$emit('update:doses', copia)
  }
}
</script>

<style scoped>
.doses { border: 0; margin: 0; padding: 0; min-width: 0; display: flex; flex-direction: column; gap: 12px; }
.titulo { padding: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: 20px; margin-bottom: 4px; }
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
.dose { position: relative; display: flex; flex-direction: column; gap: 10px; padding: 14px 16px 10px 52px; border-radius: 20px; background: var(--color-ground); }
.numero { position: absolute; left: 14px; top: 16px; width: 28px; height: 28px; border-radius: 50%; background: var(--color-pine-light); color: var(--color-pine-dark); font-weight: 700; display: flex; align-items: center; justify-content: center; }
.acoes-dose { display: flex; flex-wrap: wrap; gap: 4px; }
.mensagem-erro { display: flex; gap: 8px; color: var(--color-critical); font-size: 15px; font-weight: 700; }
</style>
