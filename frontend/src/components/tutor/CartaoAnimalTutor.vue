<template>
  <Cartao tag="article" class="animal">
    <div class="cabeca">
      <span class="foto" aria-hidden="true"><Icone nome="paw" :tamanho="28" /></span>
      <div>
        <h2 class="nome"><RouterLink :to="`/meus-animais/${animal.id}`" class="link">{{ animal.name }}</RouterLink></h2>
        <p class="apoio">{{ animal.species.name }}{{ animal.breed ? ` · ${animal.breed.name}` : '' }}{{ idade ? ` · ${idade}` : '' }}</p>
      </div>
    </div>
    <ul class="info">
      <li>
        <Icone nome="calendar" :tamanho="16" />
        <span v-if="resumo.proximaVacina">
          Próxima vacina: {{ resumo.proximaVacina.nome }}, {{ formatarData(resumo.proximaVacina.data) }}
          <span class="prazo" :class="prazo?.severidade ? prazo.severidade.toLowerCase() : ''"><Icone v-if="prazo?.severidade === 'WARNING' || prazo?.severidade === 'CRITICAL'" nome="alert-triangle" :tamanho="14" /> {{ prazo?.texto }}</span>
        </span>
        <span v-else>Nenhuma vacina futura registrada.</span>
      </li>
      <li>
        <Icone nome="list" :tamanho="16" />
        <span>{{ textoAlimentacao }}</span>
      </li>
    </ul>
  </Cartao>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import { RouterLink } from 'vue-router'
import Cartao from '@/components/ui/Cartao.vue'
import Icone from '@/components/ui/Icone.vue'
import type { AnimalResumoTutor, ResumoCartaoAnimal } from '@/types/tutorArea'
import { classificarPrazo, formatarData, formatarIdade, type PrazoClassificado } from '@/utils/formatacao'

/** Cartão de um animal na home do tutor: espécie, raça, próxima vacina e alimentação de hoje. Só props. */
@Component({ components: { Cartao, Icone, RouterLink } })
export default class CartaoAnimalTutor extends Vue {
  @Prop({ required: true }) readonly animal!: AnimalResumoTutor
  @Prop({ required: true }) readonly resumo!: ResumoCartaoAnimal

  readonly formatarData = formatarData

  get idade(): string {
    return this.animal.ageMonths === null ? '' : formatarIdade(this.animal.ageMonths)
  }
  get prazo(): PrazoClassificado | null {
    return this.resumo.proximaVacina ? classificarPrazo(this.resumo.proximaVacina.data) : null
  }
  get textoAlimentacao(): string {
    const { pendentesHoje, atrasadasHoje } = this.resumo
    if (pendentesHoje + atrasadasHoje === 0) return 'Alimentação de hoje: nada pendente.'
    const partes = [`${pendentesHoje + atrasadasHoje} ${pendentesHoje + atrasadasHoje === 1 ? 'refeição pendente' : 'refeições pendentes'}`]
    if (atrasadasHoje > 0) partes.push(`${atrasadasHoje} ${atrasadasHoje === 1 ? 'atrasada' : 'atrasadas'}`)
    return `Alimentação de hoje: ${partes.join(', ')}.`
  }
}
</script>

<style scoped>
.cabeca { display: flex; align-items: center; gap: 14px; margin-bottom: 12px; }
.foto { width: 48px; height: 48px; border-radius: 50%; background: var(--color-pine-light); color: var(--color-pine-dark); display: flex; align-items: center; justify-content: center; flex: none; }
.nome { margin: 0; font-family: var(--font-display); font-weight: var(--display-weight); font-size: var(--fs-h2); }
/* Cartão inteiro clicável: o ::after do link cobre o cartão (um único link para leitores de tela). */
.animal { position: relative; }
.link { color: inherit; text-decoration: none; }
.link::after { content: ''; position: absolute; inset: 0; border-radius: var(--radius-card); }
.link:hover { text-decoration: underline; }
.animal:hover { box-shadow: var(--shadow-card), var(--shadow-hairline); }
.link:focus-visible { outline: none; }
.link:focus-visible::after { outline: var(--focus-ring); outline-offset: 2px; }
.apoio { margin: 2px 0 0; color: var(--color-ink-2); }
.info { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 8px; }
.info li { display: flex; gap: 8px; align-items: flex-start; }
.prazo { font-weight: 700; margin-left: 4px; }
.prazo.warning { color: var(--color-warning); }
.prazo.critical { color: var(--color-critical); }
.prazo.info { color: var(--color-info); }
</style>
