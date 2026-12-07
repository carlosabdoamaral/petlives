<template>
  <section class="sugestoes" aria-labelledby="titulo-sugestoes">
    <h2 id="titulo-sugestoes" class="titulo">Sugestões dos veterinários <span v-if="total" class="contagem">({{ total }})</span></h2>
    <Carregando v-if="carregando" :quantidade="2" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="$emit('repetir')" />
    <p v-else-if="sugestoes.length === 0" class="apoio">Nenhuma sugestão pendente para este catálogo.</p>
    <ul v-else class="lista">
      <li v-for="s in sugestoes" :key="s.id" class="item">
        <p class="quem"><strong>{{ s.suggestedBy.name ?? 'Veterinário' }}</strong> sugeriu {{ s.targetId ? 'alterar um item' : 'um novo item' }} em {{ formatarDataHora(s.createdAt) }}</p>
        <p class="justificativa">“{{ s.justification }}”</p>
        <ul class="payload" aria-label="Alteração sugerida">
          <li v-for="l in linhasDoPayload(s)" :key="l.campo"><span class="campo">{{ l.campo }}:</span> {{ l.valor }}</li>
        </ul>
        <div class="acoes">
          <BotaoPl variante="primaria" :tamanho="44" @click="$emit('aceitar', s)">Aceitar sugestão</BotaoPl>
          <BotaoPl variante="neutra" :tamanho="44" @click="$emit('rejeitar', s)">Rejeitar</BotaoPl>
        </div>
      </li>
    </ul>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import type { CatalogSuggestionDto } from '@/types/admin'
import { formatarDataHora } from '@/utils/formatacao'

/** Sugestões pendentes de catálogo (contratos §5.4) com Aceitar e Rejeitar. Aceitar aplica o `payload` no servidor. */
@Component({ components: { BotaoPl, Carregando, EstadoErro }, emits: ['aceitar', 'rejeitar', 'repetir'] })
export default class ListaSugestoes extends Vue {
  @Prop({ default: () => [] }) readonly sugestoes!: CatalogSuggestionDto[]
  @Prop({ default: 0 }) readonly total!: number
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  readonly formatarDataHora = formatarDataHora

  linhasDoPayload(s: CatalogSuggestionDto): { campo: string; valor: string }[] {
    return Object.entries(s.payload)
      .filter(([k]) => k !== 'baseVersion')
      .map(([campo, v]) => ({ campo, valor: v === null || v === undefined || v === '' ? '—' : typeof v === 'object' ? JSON.stringify(v) : String(v) }))
  }
}
</script>

<style scoped>
.sugestoes { display: flex; flex-direction: column; gap: 12px; background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: 20px 28px; }
.titulo { font-size: var(--fs-h2); }
.contagem { font-weight: 400; color: var(--color-ink-3); }
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 14px; }
.item { padding: 14px 16px; border-radius: 20px; background: var(--color-ground); display: flex; flex-direction: column; gap: 8px; }
.justificativa { font-style: italic; }
.payload { margin: 0; padding-left: 18px; font-size: 14px; overflow-wrap: anywhere; }
.campo { font-weight: 700; }
.acoes { display: flex; flex-wrap: wrap; gap: 8px; }
@media (max-width: 899px) { .sugestoes { padding: 16px; } }
</style>
