<template>
  <FaixaAviso tom="atencao" icone="alert-triangle" role="alert">
    <span>{{ texto }}</span>
    <span v-if="correlationId" class="codigo">Código de suporte: {{ correlationId }}</span>
    <template v-if="repetivel" #acao>
      <BotaoPl variante="escura" :tamanho="44" @click="$emit('repetir')">Tentar de novo</BotaoPl>
    </template>
  </FaixaAviso>
</template>

<script lang="ts">
import { Component, Prop, Vue } from 'vue-facing-decorator'
import FaixaAviso from './FaixaAviso.vue'
import BotaoPl from './BotaoPl.vue'

/**
 * Erro de carregamento: banner atenção com a mensagem padrão ("Não foi possível carregar os dados. Verifique a
 * conexão e tente de novo.") e botão "Tentar de novo" (emite `repetir`). `correlationId` (de `ProblemaApi`)
 * aparece como código de suporte. O banner é `role="alert"`: o leitor de tela anuncia a falha assim que ela surge.
 */
@Component({ components: { FaixaAviso, BotaoPl }, emits: ['repetir'] })
export default class EstadoErro extends Vue {
  @Prop({ default: '' }) readonly mensagem!: string
  @Prop({ default: null }) readonly correlationId!: string | null
  @Prop({ type: Boolean, default: true }) readonly repetivel!: boolean

  get texto(): string {
    return this.mensagem || 'Não foi possível carregar os dados. Verifique a conexão e tente de novo.'
  }
}
</script>

<style scoped>
.codigo { display: block; margin-top: 2px; font-size: 13px; font-weight: 400; }
</style>
