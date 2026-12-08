<template>
  <ol class="lista" aria-label="Registros de auditoria, do mais recente para o mais antigo">
    <li v-for="e in entradas" :key="e.id" class="entrada">
      <div class="linha">
        <time class="quando" :datetime="e.occurredAt">{{ formatarDataHora(e.occurredAt) }}</time>
        <span class="acao"><Icone :nome="iconeAcao(e.action)" :tamanho="16" /> {{ rotuloAcao(e.action) }}</span>
        <span class="quem">{{ e.actor?.name ?? 'Sistema' }}<template v-if="e.actor?.profile"> ({{ ROTULO_PERFIL[e.actor.profile] ?? e.actor.profile }})</template></span>
        <span class="entidade">{{ rotuloEntidade(e.entity) }}</span>
      </div>
      <p class="detalhe">{{ resumoMudancas(e.changes) }}</p>
      <p v-if="motivo(e)" class="detalhe">Motivo: {{ motivo(e) }}</p>
      <p class="origem">
        {{ ROTULO_ORIGEM[e.sourceDevice] ?? e.sourceDevice }}
        <span v-if="e.correlationId" class="correlacao">· Identificador {{ e.correlationId }}</span>
      </p>
      <details v-if="temDetalhe(e)" class="expandir">
        <summary>Ver o que mudou</summary>
        <ul v-if="linhasDeMudanca(e.changes).length" class="mudancas">
          <li v-for="l in linhasDeMudanca(e.changes)" :key="l.campo"><span class="campo">{{ l.campo }}:</span> {{ l.texto }}</li>
        </ul>
        <pre v-if="e.metadata" class="json" tabindex="0" :aria-label="`Metadados do registro ${e.id}`">{{ JSON.stringify(e.metadata, null, 2) }}</pre>
        <pre v-if="e.changes" class="json" tabindex="0" :aria-label="`Alterações do registro ${e.id} em JSON`">{{ JSON.stringify(e.changes, null, 2) }}</pre>
        <p v-if="e.entityId" class="origem">Registro afetado: {{ e.entityId }}</p>
      </details>
    </li>
  </ol>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Icone from '@/components/ui/Icone.vue'
import type { NomeIcone } from '@/data/icones'
import { ROTULO_ACAO_AUDITORIA, ROTULO_ENTIDADE_AUDITORIA, ROTULO_ORIGEM, ROTULO_PERFIL } from '@/data/rotulosAdmin'
import type { AuditLogEntryDto } from '@/types/admin'
import { linhasDeMudanca, resumoMudancas } from '@/utils/auditoria'
import { formatarDataHora } from '@/utils/formatacao'

const ICONE_ACAO: Record<string, NomeIcone> = { CREATE: 'plus', UPDATE: 'sync', DELETE: 'minus', CORRECT: 'history', EXPORT: 'download', ANONYMIZE: 'shield', LOGIN: 'user', LOGIN_FAILED: 'lock', VALIDATE: 'check-circle' }

/** Lista somente leitura do log de auditoria (telas.md §3.18). Os valores de PII chegam mascarados do servidor. */
@Component({ components: { Icone } })
export default class ListaAuditoria extends Vue {
  @Prop({ default: () => [] }) readonly entradas!: AuditLogEntryDto[]

  readonly ROTULO_ORIGEM = ROTULO_ORIGEM
  readonly ROTULO_PERFIL = ROTULO_PERFIL
  readonly formatarDataHora = formatarDataHora
  readonly linhasDeMudanca = linhasDeMudanca
  readonly resumoMudancas = resumoMudancas

  rotuloAcao(a: string): string {
    return ROTULO_ACAO_AUDITORIA[a] ?? a
  }
  iconeAcao(a: string): NomeIcone {
    return ICONE_ACAO[a] ?? 'dot-circle'
  }
  rotuloEntidade(e: string | null): string {
    return e ? (ROTULO_ENTIDADE_AUDITORIA[e] ?? e) : '—'
  }
  motivo(e: AuditLogEntryDto): string {
    const m = e.metadata
    const v = m && (m.reason ?? m.correctionReason ?? m.dismissReason ?? m.note)
    return typeof v === 'string' ? v : ''
  }
  temDetalhe(e: AuditLogEntryDto): boolean {
    return e.changes !== null || e.metadata !== null || e.entityId !== null
  }
}
</script>

<style scoped>
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 12px; }
.entrada { display: flex; flex-direction: column; gap: 6px; padding: 14px 18px; border-radius: 20px; background: var(--color-surface); box-shadow: var(--shadow-card); }
.linha { display: flex; flex-wrap: wrap; align-items: center; gap: 4px 16px; }
.quando { font-weight: 700; font-variant-numeric: tabular-nums; }
.acao { display: inline-flex; align-items: center; gap: 6px; padding: 2px 10px; border-radius: var(--radius-pill); background: var(--color-pine-light); color: var(--color-pine-dark); font-weight: 700; font-size: 14px; }
.quem { color: var(--color-ink-2); }
.entidade { font-weight: 700; }
.detalhe { margin: 0; overflow-wrap: anywhere; }
.origem { margin: 0; font-size: 14px; color: var(--color-ink-2); overflow-wrap: anywhere; }
.expandir summary { cursor: pointer; font-weight: 700; min-height: 44px; display: flex; align-items: center; }
.mudancas { margin: 0 0 8px; padding-left: 18px; }
.campo { font-weight: 700; }
.json { margin: 8px 0; padding: 12px 14px; border-radius: 14px; background: var(--color-sand); overflow-x: auto; font-size: 13px; }
</style>
