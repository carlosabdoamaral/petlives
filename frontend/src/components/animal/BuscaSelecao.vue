<template>
  <div class="busca">
    <div v-if="selecionado" class="escolhido">
      <span class="rotulo-campo">{{ rotulo }}<span v-if="obrigatorio" aria-hidden="true"> *</span></span>
      <div class="chip">
        <span class="chip-texto">{{ selecionado.rotulo }}<span v-if="selecionado.apoio" class="apoio"> · {{ selecionado.apoio }}</span></span>
        <BotaoPl v-if="!desabilitado" variante="texto" :tamanho="40" :aria-label="`Trocar ${rotulo.toLowerCase()}`" @click="$emit('limpar')">Trocar</BotaoPl>
      </div>
    </div>
    <template v-else>
      <CampoTexto
        :model-value="texto"
        :rotulo="rotulo"
        :obrigatorio="obrigatorio"
        :placeholder="placeholder"
        :erro="erro"
        :desabilitado="desabilitado"
        autocomplete="off"
        @update:model-value="digitou"
      />
      <div v-if="texto.trim().length >= minimo" class="resultado" aria-live="polite">
        <p v-if="carregando" class="estado">Buscando…</p>
        <p v-else-if="opcoes.length === 0" class="estado">{{ vazioTexto }}</p>
        <ul v-else class="lista" :aria-label="`Resultados para ${rotulo.toLowerCase()}`">
          <li v-for="o in opcoes" :key="o.valor">
            <button type="button" class="opcao" @click="escolher(o)">
              <span class="opcao-nome">{{ o.rotulo }}</span>
              <span v-if="o.apoio" class="apoio">{{ o.apoio }}</span>
            </button>
          </li>
        </ul>
      </div>
    </template>
  </div>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'

export interface OpcaoBusca {
  valor: string
  rotulo: string
  apoio?: string
}

/**
 * Busca com resultado em lista (tutor, animal genitor). Só apresentação: digitar emite `buscar` (com espera de 300 ms)
 * e o contêiner devolve `opcoes`; escolher emite `selecionar`; "Trocar" emite `limpar`.
 */
@Component({ components: { BotaoPl, CampoTexto }, emits: ['buscar', 'selecionar', 'limpar'] })
export default class BuscaSelecao extends Vue {
  @Prop({ required: true }) readonly rotulo!: string
  @Prop({ default: () => [] }) readonly opcoes!: OpcaoBusca[]
  @Prop({ default: null }) readonly selecionado!: OpcaoBusca | null
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ type: Boolean, default: false }) readonly obrigatorio!: boolean
  @Prop({ type: Boolean, default: false }) readonly desabilitado!: boolean
  @Prop({ default: 'Digite para buscar' }) readonly placeholder!: string
  @Prop({ default: 'Nada encontrado.' }) readonly vazioTexto!: string
  @Prop({ default: 2 }) readonly minimo!: number

  texto = ''
  private espera: ReturnType<typeof setTimeout> | null = null

  digitou(v: string | number | null): void {
    this.texto = String(v ?? '')
    if (this.espera) clearTimeout(this.espera)
    if (this.texto.trim().length < this.minimo) return
    this.espera = setTimeout(() => this.$emit('buscar', this.texto.trim()), 300)
  }

  escolher(o: OpcaoBusca): void {
    this.texto = ''
    this.$emit('selecionar', o)
  }

  beforeUnmount(): void {
    if (this.espera) clearTimeout(this.espera)
  }
}
</script>

<style scoped>
.busca { display: flex; flex-direction: column; gap: 8px; }
.rotulo-campo { font-size: var(--fs-label); color: var(--color-ink-3); font-weight: 700; }
.escolhido { display: flex; flex-direction: column; gap: 6px; }
.chip { display: flex; align-items: center; justify-content: space-between; gap: 8px; padding: 6px 8px 6px 16px; border-radius: var(--radius-field); background: var(--color-sand); }
.chip-texto { font-weight: 700; overflow-wrap: anywhere; }
.apoio { font-size: var(--fs-small); font-weight: 400; color: var(--color-ink-2); }
.resultado { border-radius: var(--radius-field); background: var(--color-surface); box-shadow: var(--shadow-hairline); max-height: 240px; overflow-y: auto; }
.estado { margin: 0; padding: 14px 16px; font-size: var(--fs-support); color: var(--color-ink-2); }
.lista { list-style: none; margin: 0; padding: 4px; }
.opcao { display: flex; flex-direction: column; align-items: flex-start; gap: 2px; width: 100%; min-height: 48px; padding: 8px 12px; border: 0; border-radius: 12px; background: none; text-align: left; cursor: pointer; font: inherit; color: inherit; }
.opcao:hover { background: var(--color-pine-light); }
.opcao:focus-visible { outline: 3px solid var(--color-pine); outline-offset: -3px; }
.opcao-nome { font-weight: 700; }
</style>
