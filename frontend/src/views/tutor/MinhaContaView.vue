<template>
  <div class="pagina">
    <CabecalhoPagina :titulo="titulo" />

    <Cartao titulo="Seus dados de acesso">
      <dl v-if="usuario" class="dados">
        <div><dt>Nome</dt><dd>{{ usuario.name }}</dd></div>
        <div><dt>E-mail</dt><dd>{{ usuario.email }}</dd></div>
        <div v-if="usuario.companies.length"><dt>Clínica</dt><dd>{{ usuario.companies.map((c) => c.name).join(', ') }}</dd></div>
        <div v-if="usuario.addresses.length"><dt>Local</dt><dd>{{ usuario.addresses.map((a) => a.name).join(', ') }}</dd></div>
      </dl>
      <p class="apoio">Para trocar nome, e-mail ou telefone, fale com a clínica.</p>
    </Cartao>

    <Cartao titulo="Meus dados pessoais">
      <p class="apoio">Baixe uma cópia dos seus dados pessoais e dos registros dos seus animais em um arquivo JSON. O pedido fica registrado.</p>
      <FaixaAviso v-if="erro" tom="critico"><span>{{ erro }}</span></FaixaAviso>
      <div class="acoes">
        <BotaoPl icone="download" :carregando="baixando" @click="baixar">Baixar meus dados</BotaoPl>
      </div>
    </Cartao>
  </div>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import CabecalhoPagina from '@/components/ui/CabecalhoPagina.vue'
import Cartao from '@/components/ui/Cartao.vue'
import FaixaAviso from '@/components/ui/FaixaAviso.vue'
import { PAGINAS } from '@/data/paginas'
import { mensagemDeAcao } from '@/services/erros'
import { lgpd } from '@/services/lgpd'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import type { UserMe } from '@/types/usuario'
import { baixarJson, nomeArquivoSeguro } from '@/utils/download'
import { hoje } from '@/utils/formatacao'

/** Minha conta (tutor): dados de acesso e cópia dos próprios dados pessoais (P3, LGPD). */
@Component({ components: { BotaoPl, CabecalhoPagina, Cartao, FaixaAviso } })
export default class MinhaContaView extends Vue {
  readonly titulo: string = PAGINAS.minhaConta.titulo
  baixando = false
  erro = ''

  get usuario(): UserMe | null {
    return SessaoStore.instancia.usuario
  }

  async baixar(): Promise<void> {
    if (this.baixando) return
    this.baixando = true
    this.erro = ''
    try {
      baixarJson(nomeArquivoSeguro(['meus-dados', hoje()], 'json'), await lgpd.exportarMeusDados())
      LayoutStore.instancia.mostrarAviso('Arquivo gerado.')
    } catch (e) {
      this.erro = mensagemDeAcao(e)
    } finally {
      this.baixando = false
    }
  }
}
</script>

<style scoped>
.apoio { margin: 0 0 12px; color: var(--color-ink-2); }
.dados { margin: 0 0 12px; display: grid; grid-template-columns: repeat(auto-fill, minmax(min(240px, 100%), 1fr)); gap: 14px 24px; }
.dados dt { font-size: 13px; font-weight: 700; color: var(--color-ink-2); }
.dados dd { margin: 2px 0 0; font-size: 17px; overflow-wrap: anywhere; }
.acoes { display: flex; gap: 12px; }
</style>
