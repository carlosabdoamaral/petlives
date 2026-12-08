<template>
  <li class="linha" :class="{ 'com-acoes': mostrarAcoes, compacta }" :data-alerta-id="alerta.id">
    <div class="col-severidade"><SeloSeveridade :severidade="alerta.severity" /></div>

    <div class="col-texto">
      <p class="nome">
        <template v-if="!compacta">
          <RouterLink v-if="alerta.animal" :to="`/animais/${alerta.animal.id}`" class="link-animal">{{ alerta.animal.name }}</RouterLink>
          <strong v-else>{{ alerta.address.name }}</strong>
        </template>
        <span class="valor"><template v-if="!compacta"> · </template>{{ alerta.summary }}</span>
      </p>
      <p class="regra">Regra {{ alerta.ruleCode }} · {{ alerta.ruleDescription }}</p>
      <p v-if="alerta.downgraded" class="meta">Severidade rebaixada pelo contexto da aferição.</p>
      <p v-if="!alerta.ruleValidated" class="meta"><SeloPendenteValidacao /></p>
      <p v-if="desfecho" class="meta">{{ desfecho }}</p>
    </div>

    <div class="col-estado"><SeloEstadoAlerta :estado="alerta.state" /></div>

    <div v-if="mostrarAcoes" class="col-acoes">
      <BotaoPl v-if="alerta.state === 'OPEN'" variante="tonal" :tamanho="40" :desabilitado="ocupado" :aria-label="`Reconhecer alerta de ${alvo}`" @click="$emit('reconhecer')">Reconhecer</BotaoPl>
      <BotaoPl
        :variante="alerta.state === 'OPEN' ? 'texto' : 'tonal'"
        :tamanho="40"
        :desabilitado="ocupado"
        :aria-label="`Resolver alerta de ${alvo}`"
        :aria-expanded="resolvendo ? 'true' : 'false'"
        @click="alternarResolver"
      >Resolver</BotaoPl>
      <BotaoPl variante="texto" :tamanho="40" :desabilitado="ocupado" :aria-label="`Descartar alerta de ${alvo}`" @click="$emit('descartar')">Descartar…</BotaoPl>
    </div>

    <form v-if="mostrarAcoes && resolvendo" class="resolver" @submit.prevent="confirmarResolver">
      <CampoArea v-model="nota" rotulo="Como foi resolvido (opcional)" :linhas="2" :maxlength="500" />
      <div class="botoes">
        <BotaoPl variante="neutra" :tamanho="44" @click="cancelarResolver">Cancelar</BotaoPl>
        <BotaoPl tipo="submit" variante="primaria" :tamanho="44" :desabilitado="ocupado">Marcar como resolvido</BotaoPl>
      </div>
    </form>
  </li>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoArea from '@/components/ui/CampoArea.vue'
import SeloEstadoAlerta from '@/components/ui/SeloEstadoAlerta.vue'
import SeloPendenteValidacao from '@/components/ui/SeloPendenteValidacao.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import type { AlertDto } from '@/types/alertaDto'
import { formatarDataHoraCurta } from '@/utils/formatacao'
import { nomeAutor } from '@/utils/rotulos'

/**
 * Linha da Central de alertas (telas.md §3.4): selo de severidade, animal (link para a ficha) + valor, regra,
 * selo de estado e ações. Só renderiza dados e emite eventos; quem chama decide o que fazer (não usa services nem stores).
 * Deve ficar dentro de uma `<ul>` e de um contexto de router (o nome do animal é um RouterLink).
 *
 * Props: `alerta` (AlertDto), `podeTratar` (false esconde as ações, ex.: Observador), `ocupado` (ação em andamento),
 * `compacta` (layout empilhado e sem o link do animal, para o aside da ficha).
 * Eventos: `reconhecer`, `resolver(nota: string)` (o formulário "Como foi resolvido" abre na própria linha) e `descartar`
 * (abra o `ModalDescartarAlerta`). As ações só aparecem para alertas OPEN (Reconhecer, Resolver, Descartar…) e
 * ACKNOWLEDGED (Resolver, Descartar…); alertas resolvidos e descartados mostram o desfecho.
 */
@Component({ components: { RouterLink, BotaoPl, CampoArea, SeloEstadoAlerta, SeloPendenteValidacao, SeloSeveridade }, emits: ['reconhecer', 'resolver', 'descartar'] })
export default class LinhaAlerta extends Vue {
  @Prop({ required: true }) readonly alerta!: AlertDto
  @Prop({ type: Boolean, default: true }) readonly podeTratar!: boolean
  @Prop({ type: Boolean, default: false }) readonly ocupado!: boolean
  /** Layout empilhado para colunas estreitas (aside da ficha do animal); omite o link do animal, que já é a página. */
  @Prop({ type: Boolean, default: false }) readonly compacta!: boolean

  resolvendo = false
  nota = ''

  get alvo(): string {
    return this.alerta.animal?.name ?? this.alerta.address.name
  }
  get mostrarAcoes(): boolean {
    return this.podeTratar && (this.alerta.state === 'OPEN' || this.alerta.state === 'ACKNOWLEDGED')
  }
  /** Linha de desfecho: quem agiu, quando e por quê. */
  get desfecho(): string {
    const a = this.alerta
    if (a.state === 'DISMISSED' && a.dismissed) {
      const base = `Descartado por ${nomeAutor(a.dismissed.by)} em ${formatarDataHoraCurta(a.dismissed.at)} · Motivo: ${a.dismissed.reason.label}`
      return a.dismissed.note ? `${base} · ${a.dismissed.note}` : base
    }
    if (a.state === 'RESOLVED' && a.resolved) {
      const quem = a.resolved.by ? `por ${nomeAutor(a.resolved.by)}` : 'pelo sistema'
      const base = `Resolvido ${quem} em ${formatarDataHoraCurta(a.resolved.at)}`
      return a.resolved.note ? `${base} · ${a.resolved.note}` : base
    }
    if (a.state === 'ACKNOWLEDGED' && a.acknowledged) return `Reconhecido por ${nomeAutor(a.acknowledged.by)} em ${formatarDataHoraCurta(a.acknowledged.at)}`
    return ''
  }

  alternarResolver(): void {
    this.resolvendo = !this.resolvendo
  }
  cancelarResolver(): void {
    this.resolvendo = false
    this.nota = ''
  }
  confirmarResolver(): void {
    this.$emit('resolver', this.nota.trim())
    this.resolvendo = false
    this.nota = ''
  }
}
</script>

<style scoped>
.linha {
  display: grid; grid-template-columns: 120px minmax(0, 1fr) 128px; align-items: center; gap: 8px 20px;
  padding: 18px 0; border-bottom: 1px solid var(--color-line);
}
.linha.com-acoes { grid-template-columns: 120px minmax(0, 1fr) 128px 320px; }
.linha:last-child { border-bottom: 0; }
.col-texto { min-width: 0; display: flex; flex-direction: column; gap: 2px; }
.nome { font-size: var(--fs-lead); color: var(--color-ink-2); }
.link-animal { font-weight: 700; color: var(--color-ink); text-decoration-thickness: 1px; text-underline-offset: 3px; }
.valor { font-weight: 400; }
.regra { font-size: var(--fs-small); color: var(--color-ink-3); }
.meta { font-size: var(--fs-small); color: var(--color-ink-2); margin-top: 2px; }
.col-acoes { display: flex; align-items: center; justify-content: flex-end; gap: 4px; flex-wrap: wrap; }
.resolver { grid-column: 2 / -1; display: flex; flex-direction: column; gap: 12px; padding: 4px 0 4px; max-width: 560px; }
.botoes { display: flex; gap: 10px; flex-wrap: wrap; }

/* Em coluna estreita (container .central do Painel, 900 a 1199 px de tela) as ações descem para a 2ª linha. */
@media (min-width: 900px) {
  @container (max-width: 860px) {
    .linha.com-acoes { grid-template-columns: 120px minmax(0, 1fr) 128px; }
    .linha.com-acoes .col-acoes { grid-column: 2 / -1; grid-row: 2; justify-content: flex-start; }
  }
}

@media (max-width: 899px) {
  .linha, .linha.com-acoes { grid-template-columns: auto minmax(0, 1fr); padding: 16px 0; }
  .col-severidade { grid-column: 1; grid-row: 1; }
  .col-estado { grid-column: 2; grid-row: 1; justify-self: start; }
  .col-texto { grid-column: 1 / -1; grid-row: 2; }
  .col-acoes { grid-column: 1 / -1; grid-row: 3; justify-content: flex-start; }
  .col-acoes :deep(.botao-pl) { height: var(--btn-h-lg); }
  .resolver { grid-column: 1 / -1; grid-row: 4; max-width: none; }
}
/* Coluna estreita (aside da ficha): o mesmo empilhamento do mobile em qualquer largura. */
.linha.compacta, .linha.compacta.com-acoes { grid-template-columns: auto minmax(0, 1fr); padding: 16px 0; }
.compacta .col-severidade { grid-column: 1; grid-row: 1; }
.compacta .col-estado { grid-column: 2; grid-row: 1; justify-self: start; }
.compacta .col-texto { grid-column: 1 / -1; grid-row: 2; }
.compacta .col-acoes { grid-column: 1 / -1; grid-row: 3; justify-content: flex-start; }
.compacta .col-acoes :deep(.botao-pl) { height: var(--btn-h-lg); }
.compacta .resolver { grid-column: 1 / -1; grid-row: 4; max-width: none; }
</style>
