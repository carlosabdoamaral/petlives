<template>
  <div class="versoes">
    <Carregando v-if="carregando" :quantidade="3" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="$emit('repetir')" />
    <EstadoVazio v-else-if="versoes.length === 0" titulo="Nenhuma versão encontrada." icone="history" />
    <ol v-else class="lista" aria-label="Versões do item, da mais recente para a mais antiga">
      <li v-for="(v, i) in versoes" :key="v.item.id" class="versao" :class="{ vigente: v.vigente }">
        <header class="topo">
          <span class="numero">v{{ v.versao }}</span>
          <span v-if="v.vigente" class="estado vigente-selo"><Icone nome="check-circle" :tamanho="14" /> Em uso</span>
          <span v-else class="estado retirada-selo"><Icone nome="history" :tamanho="14" /> Retirada{{ v.retiredAt ? ` em ${formatarData(v.retiredAt)}` : '' }}</span>
          <SeloPendenteValidacao v-if="v.item.validated === false" />
          <span v-else-if="v.item.validated === true" class="validado"><Icone nome="check-circle" :tamanho="14" /> Validada{{ v.item.validatedAt ? ` em ${formatarData(v.item.validatedAt)}` : '' }}{{ v.item.validatedBy?.name ? ` por ${v.item.validatedBy.name}` : '' }}</span>
        </header>
        <ul v-if="diferencas(i).length" class="mudancas" :aria-label="`Mudanças da v${v.versao}`">
          <li v-for="d in diferencas(i)" :key="d.chave"><span class="campo">{{ d.rotulo }}:</span> {{ d.antes }} → {{ d.depois }}</li>
        </ul>
        <p v-else-if="i === versoes.length - 1" class="apoio">Primeira versão cadastrada.</p>
        <p v-else class="apoio">Sem mudança nos campos acompanhados.</p>
        <p v-if="v.item.source" class="fonte apoio">Fonte: {{ v.item.source }}</p>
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
import SeloPendenteValidacao from '@/components/ui/SeloPendenteValidacao.vue'
import { formatarData } from '@/utils/formatacao'
import { diferencasEntreVersoes, type DiferencaCampo, type VersaoCatalogo } from '@/utils/versoesCatalogo'

/**
 * Histórico de versões de um item de catálogo clínico versionado (ADR-015): da mais recente para a original,
 * com o que mudou entre versões, situação de validação e fonte. Só leitura.
 */
@Component({ components: { Carregando, EstadoErro, EstadoVazio, Icone, SeloPendenteValidacao }, emits: ['repetir'] })
export default class HistoricoVersoes extends Vue {
  /** Mais recente primeiro (`montarHistoricoVersoes`). */
  @Prop({ default: () => [] }) readonly versoes!: VersaoCatalogo[]
  @Prop({ default: () => [] }) readonly campos!: { chave: string; rotulo: string }[]
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  readonly formatarData = formatarData

  /** O que mudou em relação à versão anterior (a próxima da lista). */
  diferencas(i: number): DiferencaCampo[] {
    const anterior = this.versoes[i + 1]
    return anterior ? diferencasEntreVersoes(anterior.item, this.versoes[i].item, this.campos) : []
  }
}
</script>

<style scoped>
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 12px; }
.versao { padding: 14px 16px; border-radius: 20px; background: var(--color-ground); display: flex; flex-direction: column; gap: 8px; }
.versao.vigente { box-shadow: inset 0 0 0 2px var(--color-pine-line); }
.topo { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.numero { font-family: var(--font-display); font-size: 22px; font-weight: 600; }
.estado { display: inline-flex; align-items: center; gap: 4px; padding: 3px 10px; border-radius: var(--radius-pill); font-size: 13px; font-weight: 700; }
.vigente-selo { background: var(--color-pine-light); color: var(--color-pine-dark); }
.retirada-selo { background: var(--color-corrected-bg); color: var(--color-corrected); }
.validado { display: inline-flex; align-items: center; gap: 4px; font-size: 13px; font-weight: 700; color: var(--color-pine-dark); }
.mudancas { margin: 0; padding-left: 18px; font-size: 14px; }
.campo { font-weight: 700; }
.fonte { overflow-wrap: anywhere; }
</style>
