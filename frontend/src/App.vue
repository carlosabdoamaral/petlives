<template>
  <component :is="demoBanner" v-if="demoBanner" />
  <RouterView />
  <ToastHost :avisos="layout.estado.avisos" @acionar="acionarAviso" @fechar="(id: number) => layout.dispensar(id)" />
  <ModalDialogo v-if="sessao.estado.expirada" titulo="Sessão expirada" contexto="Sua sessão expirou. Entre de novo para continuar." :fechar-no-scrim="false" @fechar="entrarDeNovo">
    <template #rodape>
      <BotaoPl variante="primaria" :tamanho="52" @click="entrarDeNovo">Entrar</BotaoPl>
    </template>
  </ModalDialogo>
</template>

<script lang="ts">
import { Component, Vue } from 'vue-facing-decorator'
import { defineAsyncComponent, markRaw, type Component as VueComponent } from 'vue'
import { RouterView } from 'vue-router'
import BotaoPl from '@/components/ui/BotaoPl.vue'
import ModalDialogo from '@/components/ui/ModalDialogo.vue'
import ToastHost from '@/components/ui/ToastHost.vue'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import { voltaSegura } from '@/utils/rotas'

/** Raiz: rotas, avisos inferiores (toast) e o modal de sessão expirada ("Sua sessão expirou. Entre de novo para continuar."). */
@Component({ components: { BotaoPl, ModalDialogo, RouterView, ToastHost } })
export default class App extends Vue {
  readonly layout = LayoutStore.instancia
  readonly sessao = SessaoStore.instancia
  /** Faixa do build de demonstração; em build normal `__DEMO__` é falso e o código some do pacote. */
  readonly demoBanner: VueComponent | null = __DEMO__ ? markRaw(defineAsyncComponent(() => import('@/components/demo/DemoBanner.vue'))) : null

  acionarAviso(id: number): void {
    const a = this.layout.estado.avisos.find((x) => x.id === id)
    a?.aoAcionar?.()
    this.layout.dispensar(id)
  }

  async entrarDeNovo(): Promise<void> {
    const volta = voltaSegura(this.$route.fullPath)
    this.sessao.reconhecerExpiracao()
    await this.$router.push({ name: 'entrar', query: volta ? { volta } : {} })
  }
}
</script>
