<template>
  <CartaoAcesso titulo="Esqueci a senha" apoio="Informe o e-mail da sua conta para receber o link de redefinição.">
    <FaixaAviso v-if="enviado" tom="pinho" icone="check-circle"><span>Se este e-mail estiver cadastrado, você receberá um link em alguns minutos.</span></FaixaAviso>
    <form v-else class="form" novalidate @submit.prevent="enviar">
      <FaixaAviso v-if="erroGeral" tom="atencao"><span>{{ erroGeral }}</span></FaixaAviso>
      <CampoTexto v-model="email" rotulo="E-mail" tipo="email" autocomplete="email" inputmode="email" :erro="erro" obrigatorio />
      <BotaoPl tipo="submit" :tamanho="48" cheio :carregando="enviando">{{ enviando ? 'Enviando…' : 'Enviar link' }}</BotaoPl>
    </form>
    <BotaoPl variante="texto" :tamanho="44" cheio para="/entrar">Voltar para entrar</BotaoPl>
  </CartaoAcesso>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CartaoAcesso from '@/components/ui/CartaoAcesso.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { esqueciSenha } from '@/services/auth'

/** Esqueci a senha (telas.md §3.2). A confirmação é sempre a mesma: não revela se o e-mail existe. */
@Component({ components: { BotaoPl, CampoTexto, CartaoAcesso, FaixaAviso } })
export default class EsqueciSenhaView extends Vue {
  email = ''
  erro = ''
  erroGeral = ''
  enviando = false
  enviado = false

  async enviar(): Promise<void> {
    this.erroGeral = ''
    this.erro = /^\S+@\S+\.\S+$/.test(this.email.trim()) ? '' : 'Informe um e-mail válido.'
    if (this.erro || this.enviando) return
    this.enviando = true
    try {
      await esqueciSenha(this.email.trim())
      this.enviado = true
    } catch (e) {
      // Só falha de conexão ou do servidor aparece; para o resto a resposta é a mesma de sucesso.
      if (e instanceof ProblemaApi && e.status > 0 && e.status < 500) this.enviado = true
      else this.erroGeral = mensagemDeErro(e)
    } finally {
      this.enviando = false
    }
  }
}
</script>

<style scoped>
.form { display: flex; flex-direction: column; gap: 16px; }
</style>
