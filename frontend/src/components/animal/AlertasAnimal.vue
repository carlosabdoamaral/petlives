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
        <LinhaAlerta
          v-for="a in alertas"
          :key="a.id"
          :alerta="a"
          :pode-tratar="podeTratar"
          :ocupado="ocupados.includes(a.id)"
          compacta
          @reconhecer="$emit('reconhecer', a)"
          @resolver="(nota: string) => $emit('resolver', a, nota)"
          @descartar="$emit('descartar', a)"
        />
      </ul>
      <p v-if="alertas.length" class="nota">Alertas são sinalizações de apoio; a conduta é do veterinário.</p>
    </div>
  </aside>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import LinhaAlerta from '@/components/alertas/LinhaAlerta.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import Icone from '@/components/ui/Icone.vue'
import type { AlertDto } from '@/types/alertaDto'
import { novoId } from '@/utils/ids'

/**
 * Aside "Alertas ativos" da ficha (telas.md §3.8): lista de `LinhaAlerta` (a mesma da Central de alertas, em modo
 * `compacta`). É só um sinal de apoio: Reconhecer, Resolver (nota opcional) e Descartar são emitidos com o alerta
 * para o contêiner, que chama `services/alertas.ts`. `podeTratar` esconde as ações; `ocupados` (ids) desativa as
 * linhas com requisição em andamento. Abaixo de 900 px o contêiner o coloca antes das abas e `colapsavel` o recolhe.
 */
@Component({ components: { LinhaAlerta, Carregando, EstadoErro, Icone }, emits: ['reconhecer', 'resolver', 'descartar', 'repetir'] })
export default class AlertasAnimal extends Vue {
  @Prop({ default: () => [] }) readonly alertas!: AlertDto[]
  @Prop({ type: Boolean, default: false }) readonly podeTratar!: boolean
  @Prop({ type: Boolean, default: false }) readonly carregando!: boolean
  @Prop({ default: '' }) readonly erro!: string
  @Prop({ default: () => [] }) readonly ocupados!: string[]
  @Prop({ type: Boolean, default: false }) readonly colapsavel!: boolean

  readonly idTitulo = novoId('alertas-titulo')
  readonly idCorpo = novoId('alertas-corpo')
  aberto = true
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
.vazio, .nota { font-size: var(--fs-support); color: var(--color-ink-2); margin: 0; }
.nota { margin-top: 12px; }
</style>
