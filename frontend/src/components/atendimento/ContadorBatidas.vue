<template>
  <section class="contador" aria-labelledby="cb-titulo">
    <h2 id="cb-titulo" class="sr-only">Contador de frequência cardíaca e respiratória</h2>
    <ControleSegmentado v-model="modoSelecionado" :opcoes="opcoesModo" rotulo="O que contar" />
    <ControleSegmentado v-model="janelaTexto" :opcoes="opcoesJanela" rotulo="Janela de contagem" :compacto="true" />
    <p class="cronometro display tabular" role="timer" :aria-label="`Tempo decorrido ${tempo}`">{{ tempo }}</p>
    <button
      type="button"
      class="toque"
      :class="{ encerrada: terminou }"
      :aria-label="`${textoToque}. Contagem atual ${toques}`"
      @click="tocar"
      @keydown.space.prevent="tocar"
      @keyup.space.prevent
    >
      <span class="numero display tabular" aria-live="off">{{ toques }}</span>
      <span class="legenda">{{ terminou ? 'Janela encerrada' : textoToque }}</span>
    </button>
    <p class="projecao" aria-live="polite">
      <template v-if="toques > 0 && projecao.texto"><span class="tabular">{{ projecao.texto }}</span></template>
      <template v-else-if="toques > 0">Contando…</template>
      <template v-else>Toque no botão (ou use a tecla Espaço) a cada {{ modo === 'FC' ? 'batida' : 'respiração' }}.</template>
    </p>
    <p v-if="toques > 0 && !projecao.utilizavel" class="aguarde" role="note">Aguarde pelo menos {{ SEGUNDOS_MINIMOS_CONTAGEM }} s de contagem para usar o valor.</p>
    <div class="acoes">
      <BotaoPl variante="tonal" :tamanho="48" :desabilitado="toques === 0 || !projecao.utilizavel" @click="usar">Usar valor</BotaoPl>
      <BotaoPl variante="neutra" :tamanho="48" @click="zerar">Zerar</BotaoPl>
    </div>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue, Watch } from 'vue-facing-decorator'
import ControleSegmentado from '@/components/ui/ControleSegmentado.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import { SEGUNDOS_MINIMOS_CONTAGEM, formatarCronometro, janelaPadrao, projetarContagem, type JanelaContagem, type ProjecaoContagem } from '@/utils/contagem'
import type { OpcaoUi } from '@/types/ui'

export type ModoContagem = 'FC' | 'FR'
export interface ResultadoContagem {
  modo: ModoContagem
  valor: number
  janelaSeg: JanelaContagem
  /** Segundos efetivamente contados (o tempo decorrido se a janela não fechou): vai para `countSeconds`. */
  segundos: number
  toques: number
}

/**
 * Contador de FC/FR por toque (telas.md §3.9, REV-01): cronômetro, botão grande (também tecla Espaço) e projeção por
 * minuto: toques × 60 ÷ segundos efetivamente contados ("6 × 60 ÷ 7 s = 51 bpm (parcial)"). A contagem começa no
 * primeiro toque e para ao fim da janela (15, 30 ou 60 s). "Usar valor" fica bloqueado com menos de 10 s.
 * Emite `contando` (modo ou null) para a linha correspondente mostrar "Contando…" e `usar` com o resultado.
 * `especie` (código da espécie) define a janela padrão da FR (60 s em grandes animais).
 */
@Component({ components: { ControleSegmentado, BotaoPl }, emits: ['usar', 'contando'] })
export default class ContadorBatidas extends Vue {
  @Prop({ type: String, default: '' }) readonly especie!: string

  modoSelecionado: string = 'FC'
  janelaTexto: string = '15'
  toques = 0
  inicio: number | null = null
  decorridoMs = 0
  private relogio: ReturnType<typeof setInterval> | null = null

  readonly opcoesModo: OpcaoUi[] = [
    { valor: 'FC', rotulo: 'FC · batimentos' },
    { valor: 'FR', rotulo: 'FR · respirações' },
  ]
  readonly opcoesJanela: OpcaoUi[] = [
    { valor: '15', rotulo: '15 s' },
    { valor: '30', rotulo: '30 s' },
    { valor: '60', rotulo: '60 s' },
  ]
  readonly SEGUNDOS_MINIMOS_CONTAGEM = SEGUNDOS_MINIMOS_CONTAGEM

  get modo(): ModoContagem {
    return this.modoSelecionado === 'FR' ? 'FR' : 'FC'
  }
  get janela(): JanelaContagem {
    return this.janelaTexto === '60' ? 60 : this.janelaTexto === '30' ? 30 : 15
  }
  get tempo(): string {
    return formatarCronometro(this.decorridoMs)
  }
  get terminou(): boolean {
    return this.inicio !== null && this.decorridoMs >= this.janela * 1000
  }
  get textoToque(): string {
    return this.modo === 'FC' ? 'Toque a cada batida' : 'Toque a cada respiração'
  }
  get unidade(): 'bpm' | 'mpm' {
    return this.modo === 'FC' ? 'bpm' : 'mpm'
  }
  get projecao(): ProjecaoContagem {
    return projetarContagem(this.toques, this.decorridoMs, this.janela, this.unidade)
  }

  tocar(): void {
    if (this.terminou) return
    if (this.inicio === null) this.iniciar()
    this.toques += 1
  }

  private iniciar(): void {
    this.inicio = Date.now()
    this.decorridoMs = 0
    this.$emit('contando', this.modo)
    this.relogio = setInterval(() => {
      if (this.inicio === null) return
      const d = Date.now() - this.inicio
      if (d >= this.janela * 1000) {
        this.decorridoMs = this.janela * 1000
        this.parar()
        this.$emit('contando', null)
      } else {
        this.decorridoMs = d
      }
    }, 100)
  }

  private parar(): void {
    if (this.relogio !== null) clearInterval(this.relogio)
    this.relogio = null
  }

  zerar(): void {
    this.parar()
    this.toques = 0
    this.inicio = null
    this.decorridoMs = 0
    this.$emit('contando', null)
  }

  usar(): void {
    if (this.toques === 0 || this.inicio === null) return
    // Tempo real no instante do toque em "Usar valor" (o relógio da tela atualiza a cada 100 ms).
    const decorrido = Math.min(Date.now() - this.inicio, this.janela * 1000)
    const p = projetarContagem(this.toques, decorrido, this.janela, this.unidade)
    if (!p.utilizavel) return
    // Janela incompleta: valor = toques × 60 ÷ segundos decorridos (nunca a janela inteira).
    this.$emit('usar', { modo: this.modo, valor: p.valor, janelaSeg: this.janela, segundos: p.segundos, toques: this.toques } satisfies ResultadoContagem)
    this.zerar()
  }

  @Watch('especie')
  aoTrocarEspecie(): void {
    this.janelaTexto = String(janelaPadrao(this.modo, this.especie))
  }

  @Watch('modoSelecionado')
  aoTrocarModo(): void {
    this.janelaTexto = String(janelaPadrao(this.modo, this.especie))
    this.zerar()
  }

  @Watch('janelaTexto')
  aoTrocarJanela(): void {
    this.zerar()
  }

  beforeUnmount(): void {
    this.parar()
  }
}
</script>

<style scoped>
.contador { display: flex; flex-direction: column; align-items: center; gap: 14px; }
.contador > :first-child { align-self: stretch; }
.cronometro { margin: 0; font-size: var(--fs-kpi); line-height: 1; }
.toque { touch-action: manipulation; user-select: none; -webkit-user-select: none; -webkit-tap-highlight-color: transparent;
  display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 6px; width: 148px; height: 148px; padding: 12px;
  border: 0; border-radius: 50%; background: var(--color-pine); color: var(--color-on-ink); text-align: center;
}
.toque:active { transform: scale(0.97); }
.toque.encerrada { background: var(--color-ink-3); }
.numero { font-size: var(--fs-value-xl); line-height: 1; }
.legenda { font-size: 14px; font-weight: 700; line-height: 1.2; max-width: 130px; }
.projecao { min-height: 24px; text-align: center; font-size: var(--fs-body); color: var(--color-ink-2); }
.aguarde { margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); text-align: center; }
.acoes { display: flex; gap: 8px; flex-wrap: wrap; justify-content: center; }
@media (prefers-reduced-motion: reduce) { .toque:active { transform: none; } }
</style>
