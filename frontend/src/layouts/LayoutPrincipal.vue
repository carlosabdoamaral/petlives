<template>
  <div class="app">
    <a href="#conteudo" class="pular-conteudo" @click.prevent="focarConteudo">Pular para o conteúdo</a>

    <header class="barra-topo sobre-escuro">
      <RouterLink to="/" class="marca" aria-label="PetLives: início">
        <span class="marca-icone"><Icone nome="paw" :tamanho="22" /></span>
        <span class="marca-texto">PetLives</span>
      </RouterLink>
      <button ref="botaoMenu" type="button" class="botao-menu" aria-controls="menu-lateral" :aria-expanded="menuAberto" @click="layout.alternarMenu()">
        <Icone nome="menu" :tamanho="20" /><span>Menu</span>
      </button>
    </header>

    <div v-if="menuAberto" class="cortina" @click="fechar" />

    <aside id="menu-lateral" ref="lateral" class="lateral sobre-escuro" :class="{ aberta: menuAberto }" aria-label="Menu principal" @keydown="aoTecla">
      <RouterLink to="/" class="marca marca-lateral" aria-label="PetLives: início">
        <span class="marca-icone"><Icone nome="paw" :tamanho="24" /></span>
        <span class="marca-texto">PetLives</span>
      </RouterLink>

      <nav class="menu" aria-label="Principal">
        <RouterLink v-for="i in menu.principal" :key="i.chave" :to="i.rota" custom v-slot="{ href, navigate }">
          <a :href="href" class="item" :class="{ ativo: ativo(i) }" :aria-current="ativo(i) ? 'page' : undefined" :aria-label="rotuloAcessivel(i)" @click="aoNavegar(navigate, $event)">
            <Icone :nome="i.icone" :tamanho="20" />
            <span class="rotulo">{{ i.rotulo }}</span>
            <span v-if="contador(i) > 0" class="contador" aria-hidden="true">{{ contador(i) }}</span>
          </a>
        </RouterLink>

        <template v-if="menu.cadastros.length">
          <p class="grupo" id="grupo-cadastros">Cadastros</p>
          <div role="group" aria-labelledby="grupo-cadastros" class="grupo-itens">
            <RouterLink v-for="i in menu.cadastros" :key="i.chave" :to="i.rota" custom v-slot="{ href, navigate }">
              <a :href="href" class="item" :class="{ ativo: ativo(i) }" :aria-current="ativo(i) ? 'page' : undefined" @click="aoNavegar(navigate, $event)">
                <Icone :nome="i.icone" :tamanho="20" />
                <span class="rotulo">{{ i.rotulo }}</span>
              </a>
            </RouterLink>
          </div>
        </template>
      </nav>

      <div class="rodape">
        <div class="usuario">
          <Avatar :nome="sessao.nome" :tamanho="40" />
          <div class="usuario-textos">
            <div class="usuario-nome">{{ sessao.nome }}</div>
            <div class="usuario-perfil">{{ sessao.subtitulo }}</div>
            <div v-if="sessao.ehSomenteLeitura" class="selo-leitura"><Icone nome="eye" :tamanho="14" /> Somente leitura</div>
          </div>
        </div>
        <button type="button" class="sair" @click="sair"><Icone nome="logout" :tamanho="18" /><span>Sair</span></button>
        <div class="idioma">Idioma: Português (Brasil)</div>
      </div>
    </aside>

    <main id="conteudo" ref="principal" class="principal" tabindex="-1">
      <RouterView />
    </main>
  </div>
</template>

<script lang="ts">
import { Component, Vue, Watch } from 'vue-facing-decorator'
import { RouterLink, RouterView } from 'vue-router'
import Avatar from '@/components/ui/Avatar.vue'
import Icone from '@/components/ui/Icone.vue'
import { itemAtivo, montarMenu, type ItemMenu, type MenuMontado } from '@/data/menu'
import { LayoutStore } from '@/stores/LayoutStore'
import { SessaoStore } from '@/stores/SessaoStore'
import { prenderFoco } from '@/utils/foco'

const QUERY_ESTREITA = '(max-width: 899px)'

/**
 * Layout do portal: menu lateral pinho (telas.md §1.2 e §2) e `main` com `<RouterView>`.
 * Abaixo de 900 px o menu vira barra superior de 64 px com botão "Menu" e gaveta de 280 px (foco preso, Esc fecha).
 * Itens do menu vêm de `data/menu.ts` conforme o perfil; contador de Sincronização vem de `GET /me`.
 * As views herdam o padding do `main`; use `<div class="pagina">` como raiz (gap de 28 px).
 */
@Component({ components: { Avatar, Icone, RouterLink, RouterView } })
export default class LayoutPrincipal extends Vue {
  readonly layout = LayoutStore.instancia
  readonly sessao = SessaoStore.instancia

  get menu(): MenuMontado {
    return montarMenu(this.sessao.perfil)
  }
  get menuAberto(): boolean {
    return this.layout.estado.menuAberto
  }

  ativo(i: ItemMenu): boolean {
    return itemAtivo(i, this.$route.path)
  }
  contador(i: ItemMenu): number {
    return i.contador === 'sincronizacao' ? this.sessao.conflitosAbertos : 0
  }
  rotuloAcessivel(i: ItemMenu): string | undefined {
    const n = this.contador(i)
    return n > 0 ? `${i.rotulo}, ${n} ${n === 1 ? 'conflito' : 'conflitos'}` : undefined
  }

  private estreita(): boolean {
    return typeof window !== 'undefined' && typeof window.matchMedia === 'function' && window.matchMedia(QUERY_ESTREITA).matches
  }

  aoNavegar(navegar: (e?: MouseEvent) => unknown, e: MouseEvent): void {
    navegar(e)
    this.layout.fecharMenu()
  }
  fechar(): void {
    this.layout.fecharMenu()
    void this.$nextTick(() => (this.$refs.botaoMenu as HTMLElement | undefined)?.focus())
  }
  aoTecla(e: KeyboardEvent): void {
    if (!this.menuAberto || !this.estreita()) return
    if (e.key === 'Escape') {
      e.preventDefault()
      this.fechar()
      return
    }
    prenderFoco(e, this.$refs.lateral as HTMLElement)
  }
  focarConteudo(): void {
    ;(this.$refs.principal as HTMLElement | undefined)?.focus()
  }
  async sair(): Promise<void> {
    this.layout.fecharMenu()
    await this.sessao.sair()
    await this.$router.push({ name: 'entrar' })
  }

  @Watch('menuAberto')
  aoMudarMenu(aberto: boolean): void {
    if (aberto && this.estreita()) void this.$nextTick(() => (this.$refs.lateral as HTMLElement | undefined)?.querySelector<HTMLElement>('a, button')?.focus())
  }
  @Watch('$route.path')
  aoMudarRota(): void {
    this.layout.fecharMenu()
    void this.$nextTick(() => this.focarConteudo())
  }
}
</script>

<style scoped>
.app { display: flex; min-height: 100vh; }

/* Menu lateral */
.lateral {
  width: var(--sidebar-width); flex: none; position: sticky; top: 0; height: 100vh; overflow-y: auto;
  display: flex; flex-direction: column; gap: 32px; padding: 28px 16px;
  background: var(--color-pine-dark); color: var(--color-on-pine-dark);
}
.marca { display: flex; align-items: center; gap: 12px; padding: 0 6px; text-decoration: none; color: #fff; border-radius: var(--radius-icon); }
.marca-icone { width: 40px; height: 40px; border-radius: var(--radius-icon); background: #fff; color: var(--color-pine-dark); display: flex; align-items: center; justify-content: center; flex: none; }
.marca-texto { font-family: var(--font-display); letter-spacing: var(--display-tracking); font-size: var(--fs-brand); font-weight: var(--display-weight); color: #fff; }
.menu { display: flex; flex-direction: column; gap: 4px; }
.item {
  display: flex; align-items: center; gap: 12px; height: 46px; padding: 0 14px; border-radius: var(--radius-nav);
  text-decoration: none; font-size: 16px; font-weight: 400; background: transparent; color: var(--color-on-pine-dark);
}
.item:hover:not(.ativo) { background: var(--on-dark-hover); }
.item.ativo { background: #fff; color: var(--color-pine-dark); font-weight: 700; }
.rotulo { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.contador {
  margin-left: auto; min-width: 24px; height: 22px; padding: 0 7px; border-radius: 11px; background: var(--color-terracotta); color: #fff;
  font-size: 12px; font-weight: 700; display: flex; align-items: center; justify-content: center;
}
.grupo { margin: 20px 14px 6px; font-size: 12px; letter-spacing: .08em; text-transform: uppercase; color: var(--color-on-pine-dark-2); }
.grupo-itens { display: flex; flex-direction: column; gap: 4px; }

.rodape { margin-top: auto; display: flex; flex-direction: column; gap: 12px; }
.usuario { display: flex; align-items: center; gap: 12px; padding: 12px; border-radius: 16px; background: var(--on-dark-hover); }
.usuario-textos { min-width: 0; }
.usuario-nome { font-size: 14px; font-weight: 700; color: #fff; overflow-wrap: anywhere; }
.usuario-perfil { font-size: 13px; color: var(--color-on-pine-dark-2); }
.selo-leitura { display: inline-flex; align-items: center; gap: 4px; margin-top: 4px; padding: 2px 8px; border-radius: 999px; background: #fff; color: var(--color-pine-dark); font-size: 12px; font-weight: 700; }
.sair { display: flex; align-items: center; gap: 10px; height: 44px; padding: 0 14px; border: 0; border-radius: var(--radius-nav); background: transparent; color: var(--color-on-pine-dark); font-size: 15px; text-align: left; }
.sair:hover { background: var(--on-dark-hover); }
.idioma { font-size: 13px; color: var(--color-on-pine-dark-2); padding: 0 6px; }

/* Conteúdo */
.principal { flex: 1; min-width: 0; padding: var(--page-padding); outline: 0; }

/* Barra superior (só <900 px) */
.barra-topo { display: none; }
.cortina { display: none; }

@media (max-width: 899px) {
  .app { flex-direction: column; }
  .barra-topo {
    display: flex; align-items: center; justify-content: space-between; position: sticky; top: 0; z-index: 40; height: 64px; padding: 0 16px;
    background: var(--color-pine-dark); color: #fff;
  }
  .botao-menu { display: inline-flex; align-items: center; gap: 8px; height: 48px; padding: 0 16px; border: 0; border-radius: 24px; background: var(--on-dark-hover); color: #fff; font-size: 15px; font-weight: 700; }
  .cortina { display: block; position: fixed; inset: 0; z-index: 44; background: var(--overlay-scrim); }
  .lateral {
    position: fixed; z-index: 45; top: 0; left: 0; width: 280px; max-width: 86vw; height: 100dvh;
    transform: translateX(-100%); visibility: hidden; transition: transform var(--duration-fast), visibility 0s linear var(--duration-fast);
  }
  .lateral.aberta { transform: none; visibility: visible; transition: transform var(--duration-fast); }
  .marca-lateral { display: none; }
  .item { height: 48px; }
  .principal { padding: 20px 16px; }
}
@media (min-width: 900px) { .botao-menu { display: none; } }
</style>
