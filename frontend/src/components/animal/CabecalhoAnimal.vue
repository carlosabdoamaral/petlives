<template>
  <Cartao variante="cabecalho" tag="section" class="cabecalho-animal">
    <div class="topo">
      <div class="avatar" aria-hidden="true"><Icone nome="paw" :tamanho="56" /></div>
      <div class="identidade">
        <h1 class="display">{{ animal.name }}</h1>
        <p class="linha">{{ linha }}</p>
        <div v-if="animal.activeAlerts && totalAlertas > 0" class="selos" aria-label="Alertas ativos do animal">
          <SeloSeveridade v-if="animal.activeAlerts.critical" severidade="CRITICAL" :texto="`${animal.activeAlerts.critical} crítico${animal.activeAlerts.critical > 1 ? 's' : ''}`" />
          <SeloSeveridade v-if="animal.activeAlerts.warning" severidade="WARNING" :texto="`${animal.activeAlerts.warning} atenção`" />
          <SeloSeveridade v-if="animal.activeAlerts.info" severidade="INFO" :texto="`${animal.activeAlerts.info} informativo${animal.activeAlerts.info > 1 ? 's' : ''}`" />
        </div>
        <p v-if="animal.status !== 'ACTIVE'" class="situacao"><Icone nome="info" :tamanho="16" /> Situação: {{ situacao }}</p>
      </div>
      <div class="acoes">
        <BotaoPl v-if="podeAtender" :tamanho="52" icone="plus" :para="`/animais/${animal.id}/atendimentos/novo`">Novo atendimento</BotaoPl>
        <BotaoPl v-if="podeEditar" variante="texto" :tamanho="44" :para="`/animais/${animal.id}/editar`">Editar cadastro</BotaoPl>
      </div>
    </div>

    <dl class="dados">
      <div class="dado"><dt>Nascimento</dt><dd>{{ nascimento }}</dd></div>
      <div class="dado"><dt>Pelagem e resenha</dt><dd>{{ pelagem }}</dd></div>
      <div class="dado">
        <dt>Identificação</dt>
        <dd>
          <template v-if="identificacoes.length"><span v-for="i in identificacoes" :key="i" class="bloco">{{ i }}</span></template>
          <template v-else>Não informada</template>
        </dd>
      </div>
      <!-- O backend omite o tutor para o Observador (`tutorRedacted`): o campo some, não aparece "—". -->
      <div v-if="mostrarTutor" class="dado" data-teste="tutor"><dt>Tutor</dt><dd>{{ animal.tutor ? animal.tutor.name : 'Sem tutor' }}</dd></div>
      <div class="dado"><dt>Local</dt><dd>{{ animal.address.name }}</dd></div>
    </dl>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import Cartao from '@/components/ui/Cartao.vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import SeloSeveridade from '@/components/ui/SeloSeveridade.vue'
import type { AnimalDetail } from '@/types/animal'
import { ROTULO_SITUACAO, linhaDoAnimal, textoNascimento, textoPelagem, textosIdentificacao, tutorVisivel } from '@/utils/animal'

/** Cartão de cabeçalho da ficha (3A/3B): avatar com pata, nome, linha do animal, selos e dados em grade. */
@Component({ components: { Cartao, BotaoPl, Icone, SeloSeveridade } })
export default class CabecalhoAnimal extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalDetail
  @Prop({ type: Boolean, default: false }) readonly podeAtender!: boolean
  @Prop({ type: Boolean, default: false }) readonly podeEditar!: boolean

  get linha(): string {
    return linhaDoAnimal(this.animal)
  }
  get situacao(): string {
    return ROTULO_SITUACAO[this.animal.status]
  }
  get nascimento(): string {
    return textoNascimento(this.animal)
  }
  get pelagem(): string {
    return textoPelagem(this.animal.coat)
  }
  get identificacoes(): string[] {
    return textosIdentificacao(this.animal.identifiers)
  }
  get mostrarTutor(): boolean {
    return tutorVisivel(this.animal)
  }
  get totalAlertas(): number {
    const a = this.animal.activeAlerts
    return a.critical + a.warning + a.info
  }
}
</script>

<style scoped>
.cabecalho-animal { display: flex; flex-direction: column; gap: 20px; }
.topo { display: flex; align-items: center; gap: 20px; flex-wrap: wrap; }
.avatar { width: 88px; height: 88px; border-radius: 50%; background: var(--color-pine-light); color: var(--color-pine-dark); display: grid; place-items: center; flex: none; }
.identidade { flex: 1 1 280px; min-width: 0; display: flex; flex-direction: column; gap: 8px; }
.identidade h1 { margin: 0; font-size: var(--fs-h1); line-height: 1.1; overflow-wrap: anywhere; }
.linha { margin: 0; font-size: var(--fs-lead); color: var(--color-ink-2); }
.selos { display: flex; flex-wrap: wrap; gap: 8px; margin-top: 4px; }
.situacao { display: flex; align-items: center; gap: 6px; margin: 0; font-size: var(--fs-support); color: var(--color-ink-2); }
.acoes { display: flex; flex-direction: column; align-items: flex-end; gap: 4px; }
.dados { display: grid; grid-template-columns: repeat(5, minmax(0, 1fr)); gap: 16px 20px; margin: 0; }
.dado { min-width: 0; }
.dado dt { font-size: var(--fs-label); color: var(--color-ink-3); margin-bottom: 4px; }
.dado dd { margin: 0; font-size: var(--fs-button); line-height: 1.45; overflow-wrap: anywhere; }
.bloco { display: block; }
@media (max-width: 1199px) { .dados { grid-template-columns: repeat(3, minmax(0, 1fr)); } }
@media (max-width: 899px) {
  .cabecalho-animal { gap: 16px; }
  .topo { gap: 12px; align-items: flex-start; }
  .identidade { flex-basis: 160px; }
  .avatar { width: 56px; height: 56px; }
  .avatar :deep(svg) { width: 28px; height: 28px; }
  .acoes { flex-direction: row; flex-wrap: wrap; align-items: center; width: 100%; }
  .acoes > :deep(.botao-pl) { flex: 1 1 auto; }
  .dados { grid-template-columns: repeat(2, minmax(0, 1fr)); }
}
</style>
