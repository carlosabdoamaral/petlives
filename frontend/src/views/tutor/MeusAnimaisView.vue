<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />

    <Carregando v-if="carregando" variante="cartao" :quantidade="2" />
    <EstadoErro v-else-if="erro" :mensagem="erro" @repetir="carregar" />
    <EstadoVazio v-else-if="animais.length === 0" titulo="Você ainda não tem animais vinculados." apoio="Fale com a clínica." icone="paw" />
    <ul v-else class="cartoes" aria-label="Seus animais">
      <li v-for="a in animais" :key="a.id">
        <CartaoAnimalTutor :animal="a" :resumo="resumoDe(a.id)" />
      </li>
    </ul>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import CartaoAnimalTutor from '@/components/tutor/CartaoAnimalTutor.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Carregando from '@/components/ui/Carregando.vue'
import EstadoErro from '@/components/ui/EstadoErro.vue'
import EstadoVazio from '@/components/ui/EstadoVazio.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeErro } from '@/services/api'
import { tutorArea } from '@/services/tutorArea'
import type { AnimalResumoTutor, PendenteAlimentar, ResumoCartaoAnimal, VacinacaoTutor } from '@/types/tutorArea'
import { pendentesPorAnimal, proximaVacina } from '@/utils/tutorArea'

/**
 * Home do tutor (telas.md §3.20): um cartão por animal com a próxima vacina e a alimentação de hoje.
 * Fontes: N1 (animais), V2 (vacinas por animal) e F8 (refeições pendentes). Falha de V2 de um animal não derruba a tela.
 */
@Component({ components: { CabecalhoPagina, CartaoAnimalTutor, Carregando, EstadoErro, EstadoVazio } })
export default class MeusAnimaisView extends Vue {
  readonly titulo: string = PAGINAS.meusAnimais.titulo
  animais: AnimalResumoTutor[] = []
  vacinas: Record<string, VacinacaoTutor[]> = {}
  pendentes: PendenteAlimentar[] = []
  carregando = true
  erro = ''

  mounted(): void {
    void this.carregar()
  }

  async carregar(): Promise<void> {
    this.carregando = true
    this.erro = ''
    try {
      this.animais = await tutorArea.animais()
      const [pendentes, vacinas] = await Promise.all([
        tutorArea.pendentes().catch(() => [] as PendenteAlimentar[]),
        Promise.all(this.animais.map(async (a) => [a.id, await tutorArea.vacinacoes(a.id).catch(() => [] as VacinacaoTutor[])] as const)),
      ])
      this.pendentes = pendentes
      this.vacinas = Object.fromEntries(vacinas)
    } catch (e) {
      this.erro = mensagemDeErro(e)
    } finally {
      this.carregando = false
    }
  }

  resumoDe(animalId: string): ResumoCartaoAnimal {
    const p = pendentesPorAnimal(this.pendentes)[animalId] ?? { pendentes: 0, atrasadas: 0 }
    return { proximaVacina: proximaVacina(this.vacinas[animalId] ?? []), pendentesHoje: p.pendentes, atrasadasHoje: p.atrasadas }
  }
}
</script>

<style scoped>
.cartoes { list-style: none; margin: 0; padding: 0; display: grid; grid-template-columns: repeat(auto-fill, minmax(min(320px, 100%), 1fr)); gap: 20px; }
</style>
