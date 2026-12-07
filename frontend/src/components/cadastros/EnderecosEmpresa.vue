<template>
  <section class="enderecos" aria-labelledby="titulo-enderecos">
    <header class="topo">
      <h2 id="titulo-enderecos" class="titulo-secao">Endereços</h2>
      <BotaoPl variante="tonal" :tamanho="44" icone="plus" @click="$emit('adicionar')">Adicionar endereço</BotaoPl>
    </header>
    <p v-if="enderecos.length === 0" class="apoio">Esta empresa ainda não tem endereços. Cadastre ao menos um para vincular usuários e animais.</p>
    <ul v-else class="lista">
      <li v-for="a in enderecos" :key="a.id" class="item" :class="{ inativo: a.status === 'INACTIVE' }">
        <div class="dados">
          <p class="nome">
            <Icone nome="map-pin" :tamanho="18" />
            <span>{{ a.name }}</span>
            <span class="tipo">{{ rotuloTipo(a.type) }}</span>
            <span v-if="a.status === 'INACTIVE'" class="inativo-selo"><Icone nome="x" :tamanho="14" /> Inativo</span>
          </p>
          <p class="apoio">{{ resumo(a) }}<template v-if="a.postalCode"> · CEP {{ a.postalCode }}</template></p>
          <p v-if="a.latitude !== null && a.longitude !== null" class="apoio">Coordenadas: {{ formatarCoord(a.latitude) }}, {{ formatarCoord(a.longitude) }}</p>
        </div>
        <div class="acoes">
          <BotaoPl variante="texto" :tamanho="40" @click="$emit('editar', a)">Editar</BotaoPl>
          <BotaoPl v-if="a.status === 'ACTIVE'" variante="texto" :tamanho="40" :para="rotaAvaliacao(a)">Avaliação ambiental</BotaoPl>
          <BotaoPl variante="texto" :tamanho="40" @click="$emit('historico', a)">Histórico</BotaoPl>
          <BotaoPl v-if="a.status === 'ACTIVE'" variante="texto" :tamanho="40" @click="$emit('inativar', a)">Inativar</BotaoPl>
          <BotaoPl v-else variante="texto" :tamanho="40" @click="$emit('reativar', a)">Reativar</BotaoPl>
        </div>
      </li>
    </ul>
  </section>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import Icone from '@/components/ui/Icone.vue'
import { ROTULO_TIPO_ENDERECO } from '@/data/rotulosAdmin'
import type { AddressDto, TipoEndereco } from '@/types/admin'
import { resumoEndereco } from '@/utils/cadastroEmpresa'
import { formatarNumero } from '@/utils/formatacao'

/** Lista de endereços da empresa (telas.md §3.14). Eventos: adicionar, editar, inativar, reativar, historico. */
@Component({ components: { BotaoPl, Icone }, emits: ['adicionar', 'editar', 'inativar', 'reativar', 'historico'] })
export default class EnderecosEmpresa extends Vue {
  @Prop({ default: () => [] }) readonly enderecos!: AddressDto[]
  @Prop({ required: true }) readonly empresaId!: string

  rotuloTipo(t: TipoEndereco): string {
    return ROTULO_TIPO_ENDERECO[t] ?? t
  }
  resumo(a: AddressDto): string {
    return resumoEndereco(a)
  }
  formatarCoord(n: number): string {
    return formatarNumero(n, 5)
  }
  rotaAvaliacao(a: AddressDto): string {
    return `/cadastros/empresas/${encodeURIComponent(this.empresaId)}/enderecos/${encodeURIComponent(a.id)}/avaliacao`
  }
}
</script>

<style scoped>
.enderecos { display: flex; flex-direction: column; gap: 12px; padding-top: 8px; }
.topo { display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 12px; }
.titulo-secao { font-size: var(--fs-h2); }
.lista { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 12px; }
.item { display: flex; flex-direction: column; gap: 8px; padding: 14px 16px; border-radius: 20px; background: var(--color-ground); }
.item.inativo { color: var(--color-ink-3); }
.nome { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; font-weight: 700; font-size: var(--fs-lead); }
.tipo { font-weight: 400; font-size: 14px; color: var(--color-ink-2); }
.inativo-selo { display: inline-flex; align-items: center; gap: 4px; padding: 2px 8px; border-radius: var(--radius-pill); background: var(--color-sand); font-size: 12px; font-weight: 700; }
.acoes { display: flex; flex-wrap: wrap; gap: 2px; }
</style>
