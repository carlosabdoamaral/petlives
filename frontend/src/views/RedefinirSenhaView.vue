<template>
  <CartaoAcesso v-if="tokenAusente || expirado" titulo="Link expirado">
    <FaixaAviso tom="atencao"><span>Este link expirou. Peça um novo.</span></FaixaAviso>
    <BotaoPl :tamanho="48" cheio para="/esqueci-senha">Pedir novo link</BotaoPl>
  </CartaoAcesso>

  <CartaoAcesso v-else-if="concluido" titulo="Senha alterada">
    <FaixaAviso tom="pinho" icone="check-circle"><span>Sua nova senha foi salva. Entre para continuar.</span></FaixaAviso>
    <BotaoPl :tamanho="48" cheio para="/entrar">Entrar</BotaoPl>
  </CartaoAcesso>

  <CartaoAcesso v-else titulo="Redefinir senha">
    <form class="form" novalidate @submit.prevent="enviar">
      <FaixaAviso v-if="erroGeral" tom="critico" icone="alert-octagon"><span>{{ erroGeral }}</span></FaixaAviso>
      <CampoTexto v-model="nova" rotulo="Nova senha" tipo="password" autocomplete="new-password" revelavel obrigatorio :erro="erros.nova" />
      <CampoTexto v-model="confirmacao" rotulo="Confirmar senha" tipo="password" autocomplete="new-password" revelavel obrigatorio :erro="erros.confirmacao" />
      <ul class="regras" aria-label="Regras da senha">
        <li v-for="r in regras" :key="r.texto" :class="{ ok: r.ok }">
          <Icone :nome="r.ok ? 'check-circle' : 'x'" :tamanho="18" />
          <span>{{ r.texto }}<span class="sr-only">{{ r.ok ? ' (atendida)' : ' (não atendida)' }}</span></span>
        </li>
      </ul>
      <BotaoPl tipo="submit" :tamanho="48" cheio :carregando="salvando">{{ salvando ? 'Salvando…' : 'Salvar nova senha' }}</BotaoPl>
    </form>
  </CartaoAcesso>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CampoTexto from '@/components/ui/CampoTexto.vue'
import CartaoAcesso from '@/components/ui/CartaoAcesso.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import Icone from '@/components/ui/Icone.vue'
import { ProblemaApi, mensagemDeErro } from '@/services/api'
import { avaliarSenha, redefinirSenha } from '@/services/auth'

/** Redefinir senha (telas.md §3.3), com `?token=`. Política: 10+ caracteres, letras e números. 410 vira "Este link expirou. Peça um novo." */
@Component({ components: { BotaoPl, CampoTexto, CartaoAcesso, FaixaAviso, Icone } })
export default class RedefinirSenhaView extends Vue {
  nova = ''
  confirmacao = ''
  salvando = false
  concluido = false
  expirado = false
  erroGeral = ''
  erros = { nova: '', confirmacao: '' }

  get token(): string {
    const t = this.$route.query.token
    return typeof t === 'string' ? t : ''
  }
  get tokenAusente(): boolean {
    return this.token === ''
  }
  get regras(): { texto: string; ok: boolean }[] {
    const a = avaliarSenha(this.nova)
    return [
      { texto: 'Mínimo de 10 caracteres', ok: a.minimo },
      { texto: 'Pelo menos uma letra', ok: a.letras },
      { texto: 'Pelo menos um número', ok: a.numeros },
      { texto: 'As duas senhas são iguais', ok: this.nova !== '' && this.nova === this.confirmacao },
    ]
  }

  async enviar(): Promise<void> {
    this.erroGeral = ''
    const a = avaliarSenha(this.nova)
    this.erros = {
      nova: a.valida ? '' : 'A senha precisa ter 10 caracteres ou mais, com letras e números.',
      confirmacao: this.nova === this.confirmacao ? '' : 'As senhas não são iguais.',
    }
    if (this.erros.nova || this.erros.confirmacao || this.salvando) return
    this.salvando = true
    try {
      await redefinirSenha(this.token, this.nova)
      this.concluido = true
    } catch (e) {
      if (e instanceof ProblemaApi && e.status === 410) this.expirado = true
      else if (e instanceof ProblemaApi && e.status === 400) this.erros.nova = e.mensagemDoCampo('newPassword') ?? e.detalhe ?? 'Senha inválida.'
      else this.erroGeral = mensagemDeErro(e)
    } finally {
      this.salvando = false
    }
  }
}
</script>

<style scoped>
.form { display: flex; flex-direction: column; gap: 16px; }
.regras { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 6px; font-size: 14px; color: var(--color-ink-2); }
.regras li { display: flex; align-items: center; gap: 8px; }
.regras li.ok { color: var(--color-pine-dark); font-weight: 700; }
</style>
