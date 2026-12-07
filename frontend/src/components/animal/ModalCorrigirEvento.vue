<template>
  <ModalCorrigirRegistro titulo="Corrigir evento reprodutivo" :contexto="contexto" :campos-validos="valido" :salvando="salvando" :erro="erro" @fechar="$emit('fechar')" @confirmar="confirmar">
    <p class="fixo"><strong>{{ rotuloTipo }}</strong>. O tipo do evento não muda na correção{{ evento.type === 'BIRTH' ? '; filhotes já cadastrados não são alterados' : '' }}.</p>
    <CampoTexto v-model="form.eventAtLocal" rotulo="Data e hora do evento" tipo="datetime-local" :obrigatorio="true" :erro="erros.data ?? ''" />

    <template v-if="form.type === 'NATURAL_MATING' || form.type === 'ARTIFICIAL_INSEMINATION'">
      <p v-if="evento.sire" class="fixo">Reprodutor: <strong>{{ evento.sire.name }}</strong></p>
      <template v-else-if="form.sireModo === 'externo'">
        <CampoTexto v-model="form.sireNomeExterno" rotulo="Nome do reprodutor externo" :obrigatorio="true" :erro="erros.reprodutor ?? ''" />
        <CampoTexto v-model="form.sireRegistroExterno" rotulo="Registro (opcional)" />
      </template>
      <template v-if="form.type === 'ARTIFICIAL_INSEMINATION'">
        <CampoTexto v-model="form.semen" rotulo="Código do sêmen (opcional)" />
        <CampoTexto v-model="form.tecnico" rotulo="Técnico (opcional)" />
      </template>
    </template>

    <template v-if="form.type === 'PREGNANCY_DIAGNOSIS'">
      <CampoSelect v-model="form.metodo" rotulo="Método" :opcoes="opcoesMetodo" placeholder="Escolha o método" :obrigatorio="true" :erro="erros.metodo ?? ''" />
      <ControleSegmentado v-model="form.resultado" :opcoes="opcoesResultado" rotulo="Resultado" />
      <p v-if="erros.resultado" class="erro-campo" role="alert">{{ erros.resultado }}</p>
      <CampoTexto v-model="form.idadeGestacional" rotulo="Idade gestacional em dias (opcional)" inputmode="numeric" />
    </template>

    <template v-if="form.type === 'BIRTH'">
      <CampoSelect v-model="form.tipoParto" rotulo="Tipo de parto (opcional)" :opcoes="opcoesParto" placeholder="Não informado" />
      <div class="duas">
        <CampoTexto v-model="form.vivos" rotulo="Nascidos vivos" :obrigatorio="true" inputmode="numeric" :erro="erros.vivos ?? ''" />
        <CampoTexto v-model="form.natimortos" rotulo="Natimortos" :obrigatorio="true" inputmode="numeric" :erro="erros.natimortos ?? ''" />
      </div>
    </template>

    <CampoArea v-model="form.nota" rotulo="Observação (opcional)" :linhas="3" />
  </ModalCorrigirRegistro>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import ModalCorrigirRegistro from '@/components/animal/ModalCorrigirRegistro.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import CampoSelect from '@/components/ui/CampoSelect.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import type { ReproductiveEventCorrectionRequest, ReproductiveEventDto } from '@/types/reproducao'
import type { OpcaoUi } from '@/types/ui'
import { formatarDataHoraCurta } from '@/utils/formatacao'
import { ROTULO_EVENTO_REPRODUTIVO } from '@/utils/linhaDoTempo'
import { corpoCorrecaoEvento, errosDoEvento, formDeEvento, formEventoVazio, type FormEvento } from '@/utils/reproducao'
import { uuidV7 } from '@/utils/uuid'

/**
 * Correção de evento reprodutivo (R4) dentro da casca `ModalCorrigirRegistro`. O tipo é fixo; os campos mostrados
 * dependem dele. O reprodutor cadastrado é mantido (só o externo é editável). Emite `confirmar(corpo)` já com
 * `correctionReason` e sem `offspring`; quem chama faz o POST.
 */
@Component({ components: { ModalCorrigirRegistro, CampoArea, CampoSelect, CampoTexto, ControleSegmentado }, emits: ['fechar', 'confirmar'] })
export default class ModalCorrigirEvento extends Vue {
  @Prop({ required: true }) readonly evento!: ReproductiveEventDto
  @Prop({ default: '' }) readonly nomeAnimal!: string
  @Prop({ type: Boolean, default: false }) readonly salvando!: boolean
  @Prop({ default: '' }) readonly erro!: string

  form: FormEvento = formEventoVazio('')
  private readonly idCorrecao = uuidV7()

  readonly opcoesMetodo: OpcaoUi[] = [
    { valor: 'PALPATION', rotulo: 'Palpação' },
    { valor: 'ULTRASOUND', rotulo: 'Ultrassom' },
    { valor: 'OTHER', rotulo: 'Outro' },
  ]
  readonly opcoesResultado: OpcaoUi[] = [
    { valor: 'POSITIVE', rotulo: 'Positivo' },
    { valor: 'NEGATIVE', rotulo: 'Negativo' },
  ]
  readonly opcoesParto: OpcaoUi[] = [
    { valor: 'EUTOCIC', rotulo: 'Normal (eutócico)' },
    { valor: 'DYSTOCIC', rotulo: 'Com dificuldade (distócico)' },
    { valor: 'CESAREAN', rotulo: 'Cesárea' },
  ]

  created(): void {
    this.form = formDeEvento(this.evento)
  }

  get rotuloTipo(): string {
    return ROTULO_EVENTO_REPRODUTIVO[this.evento.type] ?? this.evento.type
  }
  get contexto(): string {
    return [this.nomeAnimal, this.rotuloTipo, formatarDataHoraCurta(this.evento.authorship.eventAt)].filter(Boolean).join(' · ')
  }
  get erros(): Record<string, string> {
    return errosDoEvento(this.form)
  }
  get valido(): boolean {
    return Object.keys(this.erros).length === 0
  }

  confirmar(p: { motivo: string }): void {
    if (!this.valido) return
    const corpo: ReproductiveEventCorrectionRequest = { ...corpoCorrecaoEvento(this.form, this.evento, this.idCorrecao), correctionReason: p.motivo }
    this.$emit('confirmar', corpo)
  }
}
</script>

<style scoped>
.fixo { margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); }
.duas { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
.erro-campo { margin: 0; font-size: var(--fs-support); color: var(--color-critical); }
</style>
