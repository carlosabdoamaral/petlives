<template>
  <li class="item">
    <div class="quando">
      <span class="data">{{ data }}</span>
      <span class="hora">{{ hora }}</span>
    </div>
    <div class="marcador" aria-hidden="true"><span class="ponto" /></div>
    <div class="corpo">
      <div class="titulo-linha">
        <h3 class="titulo">{{ titulo }}</h3>
        <span v-if="item.recordedOffline" class="selo selo-offline"><Icone nome="cloud-off" :tamanho="14" /> Offline</span>
        <span v-if="item.divergentCorrection" class="selo selo-divergente"><Icone nome="alert-triangle" :tamanho="14" /> Correção divergente</span>
        <SeloCorrigida v-if="seloCorrigida" />
      </div>

      <p v-if="detalhe" class="detalhe">{{ detalhe }}</p>

      <!-- Atendimento: aferições vigentes com valor grande -->
      <ul v-if="item.encounter && afericoes.length" class="valores">
        <li v-for="m in afericoes" :key="m.id" class="valor-bloco">
          <span class="rotulo-valor">{{ rotuloTipo(m.type) }}</span>
          <span class="valor display tabular" :class="{ fora: foraDaFaixa(m) }">{{ valor(m) }}</span>
          <span v-if="selo(m)" class="selo selo-ref">
            <Icone :nome="selo(m)!.sentido === 'up' ? 'arrow-up' : 'arrow-down'" :tamanho="12" /> {{ selo(m)!.texto }}
          </span>
          <SeloCorrigida v-if="m.previousVersions.length" />
          <BotaoPl v-if="podeCorrigir && permiteCorrigir(m)" variante="texto" :tamanho="40" :aria-label="`Corrigir ${rotuloTipo(m.type)}`" @click="$emit('corrigir', m)">Corrigir</BotaoPl>
        </li>
      </ul>

      <!-- Versões originais preservadas (imutáveis) -->
      <template v-if="item.encounter">
        <template v-for="m in afericoes" :key="`orig-${m.id}`">
          <div v-for="v in m.previousVersions" :key="v.id" class="original" role="group" :aria-label="`Versão original preservada de ${rotuloTipo(m.type)}`">
            <p class="original-selo"><Icone nome="lock" :tamanho="14" /> Versão original, preservada · {{ rotuloTipo(m.type) }}</p>
            <p v-if="valorOriginal(v, m)" class="original-valor display tabular"><s>{{ valorOriginal(v, m) }}</s></p>
            <p class="autoria">{{ autoria(v) }}</p>
            <p v-if="v.correctionReason" class="motivo"><strong>Motivo da correção:</strong> {{ v.correctionReason }}</p>
          </div>
        </template>
      </template>

      <!-- Demais tipos: original preservada, quando houver -->
      <template v-for="v in versoesDoItem" :key="v.id">
        <div class="original" role="group" aria-label="Versão original preservada">
          <p class="original-selo"><Icone nome="lock" :tamanho="14" /> Versão original, preservada</p>
          <p v-if="resumoOriginal(v)" class="original-resumo"><s>{{ resumoOriginal(v) }}</s></p>
          <p class="autoria">{{ autoria(v) }}</p>
          <p v-if="v.correctionReason" class="motivo"><strong>Motivo da correção:</strong> {{ v.correctionReason }}</p>
        </div>
      </template>

      <p class="autoria">{{ autoriaVigente }}</p>
      <p v-for="m in correcoes" :key="`c-${m.id}`" class="autoria">{{ linhaDeAutoria(m.authorship, 'correção') }} · {{ rotuloTipo(m.type) }}</p>
    </div>
  </li>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import SeloCorrigida from '@/components/ui/SeloCorrigida.vue'
import type { MeasurementType, TimelineItem, TimelineMeasurement, VersionSnapshot } from '@/types/clinico'
import { ROTULO_TIPO, formatarValorAfericao, seloReferencia } from '@/utils/afericao'
import { formatarData, formatarHora } from '@/utils/formatacao'
import { detalheDoItem, linhaDeAutoria, ordenarAfericoes, podeCorrigirValor, resumoDoSnapshot, tituloDoItem, valorDoSnapshot } from '@/utils/linhaDoTempo'

/**
 * Item da linha do tempo (telas.md §3.8): data/hora à esquerda, marcador, título, valores grandes, selos
 * ("Acima da ref.", "Offline", "corrigida"), bloco "Versão original, preservada" (valor riscado, autoria e motivo)
 * e linha de autoria. Registros são imutáveis: corrigir cria nova versão e a original continua visível.
 */
@Component({ components: { Icone, BotaoPl, SeloCorrigida }, emits: ['corrigir'] })
export default class ItemLinhaDoTempo extends Vue {
  @Prop({ required: true }) readonly item!: TimelineItem
  /** Mostra "Corrigir" nas aferições (Admin e Veterinário). */
  @Prop({ type: Boolean, default: false }) readonly podeCorrigir!: boolean

  readonly linhaDeAutoria = linhaDeAutoria

  get data(): string {
    return formatarData(this.item.eventAt)
  }
  get hora(): string {
    return formatarHora(this.item.eventAt)
  }
  get titulo(): string {
    return tituloDoItem(this.item)
  }
  get detalhe(): string {
    return detalheDoItem(this.item)
  }
  get afericoes(): TimelineMeasurement[] {
    return this.item.encounter ? ordenarAfericoes(this.item.encounter.measurements) : []
  }
  /** Correções dentro do atendimento (a autoria delas difere da do item). */
  get correcoes(): TimelineMeasurement[] {
    return this.afericoes.filter((m) => m.previousVersions.length > 0)
  }
  get seloCorrigida(): boolean {
    // No atendimento, o selo fica em cada aferição corrigida; nos demais tipos, no título.
    return this.item.kind !== 'ENCOUNTER' && this.item.corrected
  }
  get versoesDoItem(): VersionSnapshot[] {
    const i = this.item
    return [...(i.vaccination?.previousVersions ?? []), ...(i.reproductiveEvent?.previousVersions ?? []), ...(i.feedingExecution?.previousVersions ?? []), ...(i.encounter?.anamnesis?.previousVersions ?? [])]
  }
  get autoriaVigente(): string {
    return linhaDeAutoria({ author: this.item.author, eventAt: this.item.eventAt, recordedAt: this.item.recordedAt, sourceDevice: this.item.sourceDevice, recordedOffline: this.item.recordedOffline })
  }

  rotuloTipo(t: MeasurementType): string {
    return ROTULO_TIPO[t]
  }
  valor(m: TimelineMeasurement): string {
    return formatarValorAfericao(m)
  }
  foraDaFaixa(m: TimelineMeasurement): boolean {
    return m.referenceStatus === 'ABOVE' || m.referenceStatus === 'BELOW'
  }
  selo(m: TimelineMeasurement): ReturnType<typeof seloReferencia> {
    return seloReferencia(m.referenceStatus)
  }
  permiteCorrigir(m: TimelineMeasurement): boolean {
    return podeCorrigirValor(m)
  }
  valorOriginal(v: VersionSnapshot, m: TimelineMeasurement): string {
    return valorDoSnapshot(v, m.type)
  }
  resumoOriginal(v: VersionSnapshot): string {
    return resumoDoSnapshot(v)
  }
  autoria(v: VersionSnapshot): string {
    return linhaDeAutoria({ author: v.author, eventAt: v.eventAt, recordedAt: v.recordedAt, sourceDevice: v.sourceDevice })
  }
}
</script>

<style scoped>
.item { display: grid; grid-template-columns: 88px 24px minmax(0, 1fr); gap: 0 8px; padding-bottom: 28px; list-style: none; }
.quando { display: flex; flex-direction: column; align-items: flex-end; font-size: var(--fs-small); color: var(--color-ink-2); padding-top: 4px; text-align: right; }
.marcador { position: relative; display: flex; justify-content: center; }
.marcador::before { content: ''; position: absolute; top: 14px; bottom: -28px; left: 50%; width: 2px; margin-left: -1px; background: var(--color-line); }
.item:last-child .marcador::before { display: none; }
.ponto { position: relative; margin-top: 8px; width: 12px; height: 12px; border-radius: 50%; background: var(--color-pine); }
.corpo { display: flex; flex-direction: column; gap: 8px; min-width: 0; }
.titulo-linha { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.titulo { font-size: var(--fs-lead); font-weight: 700; margin: 0; }
.detalhe { font-size: var(--fs-lead); color: var(--color-ink); }
.selo { display: inline-flex; align-items: center; gap: 5px; padding: 3px 10px; border-radius: 999px; font-size: 12px; font-weight: 700; white-space: nowrap; }
.selo-offline, .selo-ref { background: var(--color-offline-bg); color: var(--color-offline); }
.selo-divergente { background: var(--color-warning-bg); color: var(--color-warning); }
.valores { list-style: none; margin: 0; padding: 0; display: flex; flex-wrap: wrap; gap: 8px 32px; }
.valor-bloco { display: flex; flex-direction: column; align-items: flex-start; gap: 4px; }
.rotulo-valor { font-size: var(--fs-label); color: var(--color-ink-3); }
.valor { font-size: var(--fs-value-md); line-height: 1.1; }
.valor.fora { color: var(--color-warning); }
.original { padding: 14px 16px; border-radius: 16px; background: var(--color-sand); display: flex; flex-direction: column; gap: 6px; }
.original-selo { display: flex; align-items: center; gap: 6px; font-size: var(--fs-small); color: var(--color-ink-2); }
.original-valor { font-size: 22px; color: var(--color-ink-3); margin: 0; }
.original-resumo { font-size: var(--fs-body); color: var(--color-ink-3); }
.motivo { font-size: var(--fs-support); color: var(--color-corrected); }
.autoria { font-size: var(--fs-small); color: var(--color-ink-3); line-height: 1.5; }
@media (max-width: 899px) {
  .item { grid-template-columns: 24px minmax(0, 1fr); }
  .quando { grid-column: 2; grid-row: 1; flex-direction: row; gap: 8px; align-items: baseline; justify-content: flex-start; text-align: left; padding: 0; }
  .marcador { grid-column: 1; grid-row: 1 / span 2; }
  .corpo { grid-column: 2; grid-row: 2; }
  .ponto { margin-top: 2px; }
}
</style>
