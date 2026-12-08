<template>
  <CartaoAcesso titulo="Entrar">
    <form class="form" novalidate @submit.prevent="enviar">
      <FaixaAviso v-if="erroGeral" tom="critico" icone="alert-octagon"><span>{{ erroGeral }}</span></FaixaAviso>
      <CampoTexto ref="campoEmail" v-model="email" rotulo="E-mail" tipo="email" autocomplete="username" inputmode="email" :erro="erros.email" obrigatorio />
      <CampoTexto v-model="senha" rotulo="Senha" tipo="password" autocomplete="current-password" :erro="erros.senha" revelavel obrigatorio />
      <BotaoPl tipo="submit" :tamanho="48" cheio :carregando="entrando">{{ entrando ? 'Entrando…' : 'Entrar' }}</BotaoPl>
      <BotaoPl variante="texto" :tamanho="44" cheio para="/esqueci-senha">Esqueci a senha</BotaoPl>
    </form>
    <component :is="demoNota" v-if="demoNota" @escolher="usarDemo" />
  </CartaoAcesso>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import { defineAsyncComponent, markRaw, type Component as VueComponent } from 'vue'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CartaoAcesso from '@/components/ui/CartaoAcesso.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { SessaoStore } from '@/stores/SessaoStore'
import { voltaSegura } from '@/utils/rotas'

/** Login (telas.md §3.1). Mensagem única para credencial inválida; bloqueio por tentativas usa `lockedUntil` do 423. */
@Component({ components: { BotaoPl, CampoTexto, CartaoAcesso, FaixaAviso } })
export default class LoginView extends Vue {
  email = ''
  senha = ''
  entrando = false
  erroGeral = ''
  erros: { email: string; senha: string } = { email: '', senha: '' }
  /** Nota "Demonstração" com os usuários de teste; em build normal `__DEMO__` é falso e o código some do pacote. */
  readonly demoNota: VueComponent | null = __DEMO__ ? markRaw(defineAsyncComponent(() => import('@/components/demo/DemoNotaLogin.vue'))) : null

  get sessao(): SessaoStore {
    return SessaoStore.instancia
  }

  mounted(): void {
    ;(this.$refs.campoEmail as { focar(): void } | undefined)?.focar()
  }

  usarDemo(u: { email: string; senha: string }): void {
    this.email = u.email
    this.senha = u.senha
    this.erroGeral = ''
    this.erros = { email: '', senha: '' }
  }

  validar(): boolean {
    this.erros = { email: this.email.trim() ? '' : 'Informe seu e-mail.', senha: this.senha ? '' : 'Informe sua senha.' }
    return !this.erros.email && !this.erros.senha
  }

  textoDoErro(e: unknown): string {
    if (e instanceof ProblemaApi) {
      if (e.status === 401) return 'E-mail ou senha incorretos.'
      if (e.status === 423) {
        const ate = typeof e.extensoes.lockedUntil === 'string' ? Date.parse(e.extensoes.lockedUntil) : NaN
        const min = Number.isFinite(ate) ? Math.min(15, Math.max(1, Math.ceil((ate - Date.now()) / 60_000))) : 15
        return `Muitas tentativas. Tente de novo em ${min} ${min === 1 ? 'minuto' : 'minutos'}.`
      }
      if (e.status === 403) return 'Esta conta está inativa. Fale com o administrador.'
    }
    return mensagemDeErro(e)
  }

  async enviar(): Promise<void> {
    this.erroGeral = ''
    if (!this.validar() || this.entrando) return
    this.entrando = true
    try {
      const inicial = await this.sessao.entrar(this.email, this.senha)
      this.senha = ''
      await this.$router.replace(voltaSegura(this.$route.query.volta) ?? inicial)
    } catch (e) {
      this.erroGeral = this.textoDoErro(e)
      this.senha = ''
    } finally {
      this.entrando = false
    }
  }
}
</script>

<style scoped>
.form { display: flex; flex-direction: column; gap: 16px; }
</style>
