<template>
  <aside class="alertas" :aria-labelledby="idTitulo">
    <button v-if="colapsavel" type="button" class="cabeca cabeca-botao" :aria-expanded="aberto" :aria-controls="idCorpo" @click="aberto = !aberto">
      <h2 :id="idTitulo">Alertas ativos <span v-if="alertas.length" class="contagem">({{ alertas.length }})</span></h2>
      <Icone :nome="aberto ? 'chevron-up' : 'chevron-down'" :tamanho="20" />
    </button>
    <div v-else class="cabeca"><h2 :id="idTitulo">Alertas ativos</h2></div>

    <div v-show="aberto || !colapsavel" :id="idCorpo" class="corpo">
      <Carregando v-if="carregando && alertas.length === 0" :quantidade="2" />
      <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="$emit('repetir')" />
      <p v-else-if="alertas.length === 0" class="vazio">Nenhum alerta em andamento.</p>
      <ul v-else class="lista">
        <li v-for="a in alertas" :key="a.id" class="alerta">
          <div class="selos">
            <SeloSeveridade :severidade="a.severity" />
            <SeloEstadoAlerta v-if="a.state !== 'OPEN'" :estado="a.state" />
          </div>
          <p class="titulo">{{ a.summary }}</p>
          <p class="regra">Regra {{ a.ruleCode }} · {{ data(a.triggeredAt) }}<span v-if="!a.ruleValidated"> · regra ainda não validada</span></p>
          <div v-if="podeTratar" class="acoes">
            <BotaoPl v-if="a.state === 'OPEN'" variante="tonal" :tamanho="40" :carregando="ocupadoId === a.id" :desabilitado="ocupadoId !== null" @click="$emit('reconhecer', a)">Reconhecer</BotaoPl>
            <BotaoPl variante="texto" :tamanho="40" :desabilitado="ocupadoId !== null" @click="$emit('resolver', a)">Resolver</BotaoPl>
            <BotaoPl variante="texto" :tamanho="40" :desabilitado="ocupadoId !== null" @click="$emit('descartar', a)">Descartar...</BotaoPl>
          </div>
        </li>
      </ul>
      <p v-if="alertas.length" class="nota">Alertas são sinalizações de apoio; a conduta é do veterinário.</p>
    </div>
  </aside>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import Icone from '@/components/ui/Icone.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import SeloEstadoAlerta from '@/components/ui/SeloEstadoAlerta.vue'
import type { AlertDto } from '@/types/clinico'
import { formatarData } from '@/utils/formatacao'
import { novoId } from '@/utils/ids'

/**
 * Aside "Alertas ativos" da ficha (telas.md §3.8): selo + título + regra · data + ações. É só um sinal de apoio:
 * Reconhecer, Resolver e Descartar são emitidos para o contêiner (que chama o serviço). `podeTratar` esconde as
 * ações para quem não trata alerta. <900 px: o contêiner o coloca antes das abas e `colapsavel` o recolhe.
 */
@Component({ components: { BotaoPl, Carregando, EstadoErro, Icone, SeloSeveridade, SeloEstadoAlerta }, emits: ['reconhecer', 'resolver', 'descartar', 'repetir'] })
export default class AlertasAnimal extends Vue {
  @Prop({ default: () => [] }) readonly alertas!: AlertDto[]
  @Prop({ type: Boolean, default: false }) readonly podeTratar!: boolean
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: null }) readonly ocupadoId!: string | null
  @Prop({ type: Boolean, default: false }) readonly colapsavel!: boolean

  readonly idTitulo = novoId('alertas-titulo')
  readonly idCorpo = novoId('alertas-corpo')
  aberto = true

  data(valor: string): string {
    return formatarData(valor)
  }
}
</script>

<style scoped>
.alertas { background: var(--color-surface); border-radius: var(--radius-card); box-shadow: var(--shadow-card); padding: 24px 28px; min-width: 0; }
.cabeca { display: flex; align-items: center; justify-content: space-between; width: 100%; }
.cabeca-botao { background: none; border: 0; padding: 0; text-align: left; cursor: pointer; color: inherit; font: inherit; min-height: 44px; }
.cabeca h2 { font-size: var(--fs-h2); margin: 0; }
.contagem { font-size: var(--fs-lead); color: var(--color-ink-2); font-weight: 400; }
.corpo { margin-top: 12px; }
.lista { list-style: none; margin: 0; padding: 0; }
.alerta { padding: 16px 0; border-bottom: 1px solid var(--color-line); display: flex; flex-direction: column; gap: 8px; }
.alerta:first-child { padding-top: 4px; }
.selos { display: flex; flex-wrap: wrap; gap: 8px; }
.titulo { font-size: 16px; font-weight: 700; margin: 0; }
.regra { font-size: var(--fs-small); color: var(--color-ink-2); margin: 0; }
.acoes { display: flex; flex-wrap: wrap; gap: 4px; margin-left: -8px; }
.vazio, .nota { font-size: var(--fs-support); color: var(--color-ink-2); margin: 0; }
.nota { margin-top: 12px; }
</style>
