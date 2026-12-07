<template>
  <CartaoAcesso titulo="Página não encontrada" apoio="A página que você procura não existe ou foi movida.">
    <BotaoPl :tamanho="48" cheio para="/">Voltar ao início</BotaoPl>
  </CartaoAcesso>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CartaoAcesso from '@/components/ui/CartaoAcesso.vue'

/** 404: página própria, sem menu. "Voltar ao início" cai na rota inicial do perfil (o guard redireciona o Tutor). */
@Component({ components: { BotaoPl, CartaoAcesso } })
export default class NaoEncontradoView extends Vue {}
</script>
