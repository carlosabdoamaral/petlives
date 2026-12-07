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

    <aside id="menu-lateral" ref="lateral" class="lateral sobre-escuro" :class="{ aberta: menuAberto, recolhida: recolhido }" aria-label="Menu principal" @keydown="aoTecla">
      <div class="topo-lateral">
        <RouterLink to="/" class="marca marca-lateral" aria-label="PetLives: início" :title="recolhido ? 'PetLives: início' : undefined">
          <span class="marca-icone"><Icone nome="paw" :tamanho="24" /></span>
          <span class="marca-texto">PetLives</span>
        </RouterLink>
        <button
          type="button"
          class="alternar-menu"
          aria-controls="menu-lateral"
          :aria-expanded="!recolhido"
          :aria-label="recolhido ? 'Expandir menu' : 'Recolher menu'"
          :title="recolhido ? 'Expandir menu' : 'Recolher menu'"
          @click="layout.alternarRecolhido()"
        >
          <Icone :nome="recolhido ? 'chevron-right' : 'chevron-left'" :tamanho="20" />
        </button>
      </div>

      <nav class="menu" aria-label="Principal">
        <RouterLink v-for="i in menu.principal" :key="i.chave" :to="i.rota" custom v-slot="{ href, navigate }">
          <a :href="href" class="item" :class="{ ativo: ativo(i) }" :aria-current="ativo(i) ? 'page' : undefined" :aria-label="rotuloAcessivel(i)" :title="dica(i)" @click="aoNavegar(navigate, $event)">
            <Icone :nome="i.icone" :tamanho="20" />
            <span class="rotulo">{{ i.rotulo }}</span>
            <span v-if="contador(i) > 0" class="contador" aria-hidden="true">{{ contador(i) }}</span>
          </a>
        </RouterLink>

        <template v-if="menu.cadastros.length">
          <p class="grupo" id="grupo-cadastros">Cadastros</p>
          <div role="group" aria-labelledby="grupo-cadastros" class="grupo-itens">
            <RouterLink v-for="i in menu.cadastros" :key="i.chave" :to="i.rota" custom v-slot="{ href, navigate }">
              <a :href="href" class="item" :class="{ ativo: ativo(i) }" :aria-current="ativo(i) ? 'page' : undefined" :title="dica(i)" @click="aoNavegar(navigate, $event)">
                <Icone :nome="i.icone" :tamanho="20" />
                <span class="rotulo">{{ i.rotulo }}</span>
              </a>
            </RouterLink>
          </div>
        </template>
      </nav>

      <div class="rodape">
        <div class="usuario" :title="recolhido ? dicaUsuario : undefined">
          <Avatar :nome="sessao.nome" :tamanho="40" />
          <div class="usuario-textos">
            <div class="usuario-nome">{{ sessao.nome }}</div>
            <div class="usuario-perfil">{{ sessao.subtitulo }}</div>
            <div v-if="sessao.ehSomenteLeitura" class="selo-leitura"><Icone nome="eye" :tamanho="14" /> Somente leitura</div>
          </div>
        </div>
        <button type="button" class="sair" :title="recolhido ? 'Sair' : undefined" @click="sair"><Icone nome="logout" :tamanho="18" /><span class="sair-texto">Sair</span></button>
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
 * Abaixo de 900 px o menu vira barra superior de 56 px com botão "Menu" e gaveta de 272 px (foco preso, Esc fecha).
 * Itens do menu vêm de `data/menu.ts` conforme o perfil; contador de Sincronização vem de `GET /me`.
 * As views herdam o padding do `main`; use `<div class="pagina">` como raiz (gap de --page-gap).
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
  /** Menu em trilho de ícones (só vale a partir de 900 px; na gaveta mobile o menu é sempre completo). */
  get recolhido(): boolean {
    return this.layout.estado.menuRecolhido
  }
  get dicaUsuario(): string {
    return [this.sessao.nome, this.sessao.subtitulo, this.sessao.ehSomenteLeitura ? 'Somente leitura' : ''].filter(Boolean).join(' · ')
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
  /** Tooltip nativo: no trilho recolhido o rótulo some, então o título o devolve (com o contador, se houver). */
  dica(i: ItemMenu): string | undefined {
    return this.recolhido ? (this.rotuloAcessivel(i) ?? i.rotulo) : undefined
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
  /** Depois de trocar de página, o foco vai para o H1 (leitor de tela anuncia o título); sem H1 cai no `main`. */
  focarTitulo(): void {
    const principal = this.$refs.principal as HTMLElement | undefined
    const h1 = principal?.querySelector<HTMLElement>('h1')
    if (!h1) return this.focarConteudo()
    if (!h1.hasAttribute('tabindex')) h1.setAttribute('tabindex', '-1')
    h1.style.outline = '0'
    h1.focus({ preventScroll: true })
  }
  /** Expõe a largura efetiva do menu ao CSS global (toast, barras fixas): trilho, completo ou nenhum (<900 px). */
  private publicarMenu(): void {
    if (typeof document === 'undefined') return
    document.body.classList.add('com-menu-lateral')
    document.body.classList.toggle('menu-recolhido', this.recolhido)
  }
  async sair(): Promise<void> {
    this.layout.fecharMenu()
    await this.sessao.sair()
    await this.$router.push({ name: 'entrar' })
  }

  mounted(): void {
    this.publicarMenu()
  }
  beforeUnmount(): void {
    if (typeof document !== 'undefined') document.body.classList.remove('com-menu-lateral', 'menu-recolhido')
  }
  @Watch('recolhido')
  aoMudarRecolhido(): void {
    this.publicarMenu()
  }
  @Watch('menuAberto')
  aoMudarMenu(aberto: boolean): void {
    if (aberto && this.estreita()) void this.$nextTick(() => (this.$refs.lateral as HTMLElement | undefined)?.querySelector<HTMLElement>('a, button')?.focus())
  }
  @Watch('$route.path')
  aoMudarRota(): void {
    this.layout.fecharMenu()
    void this.$nextTick(() => this.focarTitulo())
  }
}
</script>

<style scoped>
.app { display: flex; min-height: 100vh; }

/* Menu lateral */
.lateral {
  width: var(--sidebar-width); flex: none; position: sticky; top: 0; height: 100vh; overflow-x: hidden; overflow-y: auto;
  transition: width var(--duration-sidebar) var(--ease-sidebar);
  display: flex; flex-direction: column; gap: 24px; padding: 20px 16px 0;
  background: var(--color-pine-dark); color: var(--color-on-pine-dark);
}
.topo-lateral { display: flex; align-items: center; justify-content: space-between; gap: 8px; }
.marca { display: flex; align-items: center; gap: 12px; padding: 0 6px; text-decoration: none; color: var(--color-on-ink); border-radius: var(--radius-icon); }
.marca-icone { width: 36px; height: 36px; border-radius: var(--radius-icon); background: var(--color-surface); color: var(--color-pine-dark); display: flex; align-items: center; justify-content: center; flex: none; }
.marca-texto { font-family: var(--font-display); letter-spacing: var(--display-tracking); font-size: var(--fs-brand); font-weight: var(--display-weight); color: var(--color-on-ink); }
.menu { display: flex; flex-direction: column; gap: 4px; }
.item {
  position: relative; display: flex; align-items: center; gap: 12px; height: var(--nav-item-h); padding: 0 14px; border-radius: var(--radius-nav);
  text-decoration: none; font-size: 15px; font-weight: 400; background: transparent; color: var(--color-on-pine-dark);
}
.item:hover:not(.ativo) { background: var(--on-dark-hover); }
.item.ativo { background: var(--color-surface); color: var(--color-pine-dark); font-weight: 700; }
.rotulo { min-width: 0; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.contador {
  margin-left: auto; min-width: 24px; height: 22px; padding: 0 7px; border-radius: 11px; background: var(--color-terracotta); color: var(--color-on-ink);
  font-size: 12px; font-weight: 700; display: flex; align-items: center; justify-content: center;
}
.alternar-menu {
  flex: none; display: inline-flex; align-items: center; justify-content: center; width: 36px; height: 36px; padding: 0;
  border: 0; border-radius: var(--radius-icon); background: var(--on-dark-hover); color: var(--color-on-pine-dark);
}
.alternar-menu:hover { background: var(--on-dark-hover-strong); color: var(--color-on-ink); }
.grupo { margin: 14px 14px 4px; font-size: 12px; letter-spacing: .08em; text-transform: uppercase; color: var(--color-on-pine-dark-2); }
.grupo-itens { display: flex; flex-direction: column; gap: 4px; }

/* Rodapé do menu sempre visível: cola na base mesmo quando a lista de itens rola. */
.rodape { margin-top: auto; position: sticky; bottom: 0; display: flex; flex-direction: column; gap: 8px; padding: 12px 0 20px; background: var(--color-pine-dark); }
.usuario { display: flex; align-items: center; gap: 10px; padding: 10px 12px; border-radius: 14px; background: var(--on-dark-hover); }
.usuario-textos { min-width: 0; }
.usuario-nome { font-size: 14px; font-weight: 700; color: var(--color-on-ink); overflow-wrap: anywhere; }
.usuario-perfil { font-size: 13px; color: var(--color-on-pine-dark-2); }
.selo-leitura { display: inline-flex; align-items: center; gap: 4px; margin-top: 4px; padding: 2px 8px; border-radius: 999px; background: var(--color-surface); color: var(--color-pine-dark); font-size: 12px; font-weight: 700; }
.sair { display: flex; align-items: center; gap: 10px; height: var(--nav-item-h); padding: 0 14px; border: 0; border-radius: var(--radius-nav); background: transparent; color: var(--color-on-pine-dark); font-size: 15px; text-align: left; }
.sair:hover { background: var(--on-dark-hover); }
.idioma { font-size: 13px; color: var(--color-on-pine-dark-2); padding: 0 6px; }

/* Trilho recolhido (>= 900 px): só ícones; rótulos continuam no DOM (nome acessível) mas fora da tela. */
@media (min-width: 900px) {
  .lateral.recolhida { width: var(--sidebar-width-collapsed); }
  .recolhida .topo-lateral { flex-direction: column; gap: 12px; }
  .recolhida .marca { padding: 0; }
  .recolhida .marca-texto, .recolhida .rotulo, .recolhida .sair-texto, .recolhida .usuario-textos {
    position: absolute; width: 1px; height: 1px; margin: -1px; padding: 0; overflow: hidden; clip: rect(0, 0, 0, 0); white-space: nowrap; border: 0;
  }
  .recolhida .item { justify-content: center; padding: 0; }
  .recolhida .contador {
    position: absolute; top: 3px; right: 2px; margin: 0; min-width: 18px; height: 18px; padding: 0 4px; border-radius: 9px; font-size: 11px;
    box-shadow: 0 0 0 2px var(--color-pine-dark);
  }
  .recolhida .item.ativo .contador { box-shadow: 0 0 0 2px var(--color-surface); }
  .recolhida .grupo { height: 1px; margin: 12px 8px; padding: 0; overflow: hidden; font-size: 0; background: var(--on-dark-line); }
  .recolhida .usuario { justify-content: center; padding: 0; background: transparent; }
  .recolhida .sair { justify-content: center; padding: 0; }
  .recolhida .idioma { display: none; }
}

/* Conteúdo: limitado a --content-max e centralizado em telas muito largas; 900 a 1199 px usa padding menor. */
.principal { flex: 1; width: 100%; min-width: 0; max-width: calc(var(--content-max) + 2 * var(--page-pad-x)); margin-inline: auto; padding: var(--page-padding); outline: 0; }
/* Telas baixas: itens e espaços do menu mais compactos para o rodapé não empurrar a lista. */
@media (min-width: 900px) and (max-height: 860px) {
  .lateral { gap: 20px; padding-top: 20px; }
  .menu { gap: 2px; }
  .item { height: 36px; }
  .grupo { margin-top: 8px; }
  .rodape { gap: 6px; padding-bottom: 12px; }
  .usuario { padding: 6px 12px; }
  .sair { height: 36px; }
}

/* Barra superior (só <900 px) */
.barra-topo { display: none; }
.cortina { display: none; }

@media (max-width: 899px) {
  .app { flex-direction: column; }
  .barra-topo {
    display: flex; align-items: center; justify-content: space-between; position: sticky; top: 0; z-index: 40; height: var(--topbar-h); padding: 0 16px;
    background: var(--color-pine-dark); color: var(--color-on-ink);
  }
  .botao-menu { display: inline-flex; align-items: center; gap: 8px; height: var(--touch-min); padding: 0 16px; border: 0; border-radius: 22px; background: var(--on-dark-hover); color: var(--color-on-ink); font-size: 15px; font-weight: 700; }
  .cortina { display: block; position: fixed; inset: 0; z-index: 44; background: var(--overlay-scrim); }
  .lateral {
    position: fixed; z-index: 45; top: 0; left: 0; width: 272px; max-width: 86vw; height: 100dvh;
    transform: translateX(-100%); visibility: hidden; transition: transform var(--duration-fast), visibility 0s linear var(--duration-fast);
  }
  .lateral.aberta { transform: none; visibility: visible; transition: transform var(--duration-fast); }
  .topo-lateral { display: none; }
  .lateral { padding-top: 16px; }
  .item { height: var(--nav-item-h); }
  .sair { height: var(--nav-item-h); }
  .principal { padding: var(--page-padding); }
}
@media (min-width: 900px) { .botao-menu { display: none; } }
@media (prefers-reduced-motion: reduce) { .lateral { transition: none; } }
</style>
