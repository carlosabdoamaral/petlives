<template>
  <div class="historico">
    <Carregando v-if="carregando" :quantidade="3" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="$emit('repetir')" />
    <EstadoVazio v-else-if="entradas.length === 0" titulo="Nenhuma alteração registrada." icone="history" />
    <ol v-else class="lista" aria-label="Histórico de alterações">
      <li v-for="e in entradas" :key="e.id" class="item">
        <p class="quando"><Icone nome="history" :tamanho="16" /><span>{{ formatarDataHora(e.occurredAt) }}</span><span class="quem">{{ e.actor?.name ?? 'Sistema' }}</span></p>
        <p class="acao">{{ e.action }}</p>
        <ul v-if="linhas(e).length" class="mudancas">
          <li v-for="l in linhas(e)" :key="l.campo"><span class="campo">{{ l.campo }}:</span> {{ l.texto }}</li>
        </ul>
      </li>
    </ol>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import Icone from '@/components/ui/Icone.vue'
import type { AuditLogEntryDto } from '@/types/admin'
import { linhasDeMudanca, type LinhaMudanca } from '@/utils/auditoria'
import { formatarDataHora } from '@/utils/formatacao'

/** Histórico de alterações de um cadastro (padrão CRUD, telas.md §3.14; contratos §6.4 N11). Quem, quando e o que mudou. */
@Component({ components: { Carregando, EstadoErro, EstadoVazio, Icone }, emits: ['repetir'] })
export default class HistoricoCadastro extends Vue {
  @Prop({ default: () => [] }) readonly entradas!: AuditLogEntryDto[]
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  readonly formatarDataHora = formatarDataHora
  linhas(e: AuditLogEntryDto): LinhaMudanca[] {
    return linhasDeMudanca(e.changes)
  }
}
</script>

<style scoped>
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; }
.item { padding: 12px 0; border-bottom: 1px solid var(--color-line); display: flex; flex-direction: column; gap: 4px; }
.item:last-child { border-bottom: 0; }
.quando { display: flex; align-items: center; gap: 8px; font-size: 14px; color: var(--color-ink-3); }
.quem { font-weight: 700; color: var(--color-ink); }
.acao { font-weight: 700; }
.mudancas { margin: 0; padding-left: 18px; font-size: 14px; }
.campo { font-weight: 700; }
</style>
