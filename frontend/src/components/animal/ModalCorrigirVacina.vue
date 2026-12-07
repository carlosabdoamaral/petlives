<template>
  <ModalCorrigirRegistro titulo="Corrigir vacina" :contexto="contexto" :campos-validos="valido" :salvando="salvando" :erro="erro" @fechar="$emit('fechar')" @confirmar="confirmar">
    <p class="fixo"><strong>{{ vacina.vaccine.name }}</strong> · {{ vacina.doseKind === 'SERIES_DOSE' ? 'dose da série' : 'reforço' }}. A vacina e o tipo de dose não mudam na correção.</p>
    <CampoSelect v-if="vacina.doseKind === 'SERIES_DOSE'" v-model="form.protocoloId" rotulo="Dose da série" :opcoes="doses" placeholder="Escolha a dose" :obrigatorio="true" :erro="erros.dose ?? ''" />
    <CampoTexto v-model="form.lote" rotulo="Lote" :obrigatorio="true" :erro="erros.lote ?? ''" />
    <CampoTexto v-model="form.validadeLote" rotulo="Validade do lote" tipo="date" />
    <CampoTexto v-model="form.fabricante" rotulo="Fabricante (opcional)" />
    <CampoTexto v-model="form.aplicadaEm" rotulo="Data e hora da aplicação" tipo="datetime-local" :obrigatorio="true" :erro="erros.data ?? ''" />
    <CampoTexto v-model="form.proximaDose" rotulo="Próxima dose (opcional)" tipo="date" apoio="Se ficar vazia, o sistema calcula pelo protocolo da vacina. Informe só para ajustar." />
  </ModalCorrigirRegistro>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirRegistro from '@/components/animal/ModalCorrigirRegistro.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import type { VaccinationCorrectionRequest, VaccinationDto } from '@/types/vacinas'
import type { OpcaoUi } from '@/types/ui'
import { formatarData } from '@/utils/formatacao'
import { uuidV7 } from '@/utils/uuid'
import { corpoCorrecaoVacina, errosCorrecaoVacina, formCorrecaoVacina, type FormCorrecaoVacina } from '@/utils/vacinas'

/**
 * Correção de vacinação (R3) dentro da casca `ModalCorrigirRegistro`. Campos: dose da série (reescolhida no catálogo,
 * pois a vacinação não traz o protocolo), lote, validade, fabricante, data e hora e próxima dose. Emite
 * `confirmar(corpo)` já com `correctionReason` (e um `id` estável para reenvio idempotente); quem chama faz o POST.
 */
@Component({ components: { ModalCorrigirRegistro, CampoSelect, CampoTexto }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirVacina extends Vue {
  @Prop({ required: true }) readonly vacina!: VaccinationDto
  /** Doses do protocolo da vacina no catálogo (só para dose da série). */
  @Prop({ default: () => [] }) readonly doses!: OpcaoUi[]
  @Prop({ default: '' }) readonly nomeAnimal!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  form: FormCorrecaoVacina = { protocoloId: '', lote: '', validadeLote: '', fabricante: '', aplicadaEm: '', proximaDose: '' }
  private readonly idCorrecao = uuidV7()

  created(): void {
    this.form = formCorrecaoVacina(this.vacina, this.doses.map((d) => ({ id: d.valor, label: d.rotulo })))
  }

  get contexto(): string {
    return [this.nomeAnimal, this.vacina.vaccine.name, formatarData(this.vacina.authorship.eventAt)].filter(Boolean).join(' · ')
  }
  get erros(): Record<string, string> {
    return errosCorrecaoVacina(this.form, this.vacina)
  }
  get valido(): boolean {
    return Object.keys(this.erros).length === 0
  }
  confirmar(p: { motivo: string }): void {
    if (!this.valido) return
    const corpo: VaccinationCorrectionRequest = { ...corpoCorrecaoVacina(this.form, this.vacina, this.idCorrecao), correctionReason: p.motivo }
    this.$emit('confirmar', corpo)
  }
}
</script>

<style scoped>
.fixo { margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); }
</style>
