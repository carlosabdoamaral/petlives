import { createRouter, createWebHashHistory, createWebHistory, type RouteRecordRaw, type RouterHistory } from 'vue-router'
import type { Perfil } from '@/types/api'
import { PAGINAS, type ChavePagina } from '@/data/paginas'
import { catalogoPorSlug } from '@/data/catalogos'
import { SessaoStore } from '@/stores/SessaoStore'
import LayoutPrincipal from '@/layouts/LayoutPrincipal.vue'
import { decidirNavegacao } from './guarda'

declare module 'vue-router' {
  interface RouteMeta {
    /** Rota aberta sem login. */
    publica?: boolean
    /** Chave em `data/paginas.ts` (título e descrição). */
    pagina?: ChavePagina
    /** Perfis que podem abrir a rota (ausente = qualquer usuário autenticado). */
    perfis?: readonly Perfil[]
  }
}

const LEITURA: readonly Perfil[] = ['ADMIN', 'VET', 'OBSERVER'] // Tutor é redirecionado pelo guard onde há equivalente
const ADMIN: readonly Perfil[] = ['ADMIN']
const VET: readonly Perfil[] = ['VET']
const ADMIN_VET: readonly Perfil[] = ['ADMIN', 'VET']
const TUTOR: readonly Perfil[] = ['TUTOR']

/** Rota com view lazy; `nome` = chave de PAGINAS. */
function rota(path: string, nome: ChavePagina, component: RouteRecordRaw['component'], perfis?: readonly Perfil[]): RouteRecordRaw {
  return { path, name: nome, component, meta: { pagina: nome, ...(perfis ? { perfis } : {}) } } as RouteRecordRaw
}

export const rotas: RouteRecordRaw[] = [
  // Públicas
  { path: '/entrar', name: 'entrar', component: () => import('@/views/LoginView.vue'), meta: { publica: true, pagina: 'entrar' } },
  { path: '/esqueci-senha', name: 'esqueciSenha', component: () => import('@/views/EsqueciSenhaView.vue'), meta: { publica: true, pagina: 'esqueciSenha' } },
  { path: '/redefinir-senha', name: 'redefinirSenha', component: () => import('@/views/RedefinirSenhaView.vue'), meta: { publica: true, pagina: 'redefinirSenha' } },

  // Portal (layout com menu lateral)
  {
    path: '/',
    component: LayoutPrincipal,
    children: [
      rota('', 'painel', () => import('@/views/PainelView.vue'), LEITURA),

      // Animais: /animais/novo antes de /animais/:id
      rota('animais', 'animais', () => import('@/views/animais/AnimaisView.vue'), LEITURA),
      rota('animais/novo', 'animalNovo', () => import('@/views/animais/AnimalFormView.vue'), ['ADMIN', 'VET', 'TUTOR']),
      rota('animais/:id/editar', 'animalEditar', () => import('@/views/animais/AnimalFormView.vue'), ['ADMIN', 'VET', 'TUTOR']),
      rota('animais/:id/atendimentos/novo', 'novoAtendimento', () => import('@/views/atendimentos/NovoAtendimentoView.vue'), VET),
      rota('animais/:id', 'fichaAnimal', () => import('@/views/animais/FichaAnimalView.vue'), LEITURA),

      rota('atendimentos', 'atendimentos', () => import('@/views/atendimentos/AtendimentosView.vue'), LEITURA),
      rota('agenda', 'agenda', () => import('@/views/agenda/AgendaView.vue'), LEITURA),
      rota('avaliacoes-ambientais', 'avaliacoesAmbientais', () => import('@/views/cadastros/AvaliacoesAmbientaisView.vue'), LEITURA),
      rota('sincronizacao', 'sincronizacao', () => import('@/views/sincronizacao/SincronizacaoView.vue'), ADMIN_VET),
      rota('relatorios', 'relatorios', () => import('@/views/relatorios/RelatoriosView.vue'), LEITURA),

      // Cadastros (Administrador; catálogos também em leitura para o Veterinário)
      rota('cadastros/empresas', 'empresas', () => import('@/views/cadastros/EmpresasView.vue'), ADMIN),
      rota('cadastros/empresas/nova', 'empresaNova', () => import('@/views/cadastros/EmpresaFormView.vue'), ADMIN),
      rota('cadastros/empresas/:id/editar', 'empresaEditar', () => import('@/views/cadastros/EmpresaFormView.vue'), ADMIN),
      rota('cadastros/empresas/:id/enderecos/:endId/avaliacao', 'avaliacaoAmbiental', () => import('@/views/cadastros/AvaliacaoAmbientalView.vue'), LEITURA),
      rota('cadastros/usuarios', 'usuarios', () => import('@/views/cadastros/UsuariosView.vue'), ADMIN),
      rota('cadastros/usuarios/novo', 'usuarioNovo', () => import('@/views/cadastros/UsuarioFormView.vue'), ADMIN),
      rota('cadastros/usuarios/:id/editar', 'usuarioEditar', () => import('@/views/cadastros/UsuarioFormView.vue'), ADMIN),
      rota('cadastros/tutores', 'tutores', () => import('@/views/cadastros/TutoresView.vue'), ADMIN_VET),
      // Formulários em página inteira das regras de alerta (declarados antes de `:tipo`)
      rota('cadastros/catalogos/regras-alerta/nova', 'regraAlertaNova', () => import('@/views/cadastros/RegraAlertaFormView.vue'), ADMIN),
      rota('cadastros/catalogos/regras-alerta/:id/editar', 'regraAlertaEditar', () => import('@/views/cadastros/RegraAlertaFormView.vue'), ADMIN),
      {
        ...rota('cadastros/catalogos/:tipo', 'catalogos', () => import('@/views/cadastros/CatalogosView.vue'), ADMIN_VET),
        // Slug fora de `data/catalogos.ts`: página não encontrada.
        beforeEnter: (to) => (catalogoPorSlug(to.params.tipo) ? true : { name: 'naoEncontrado', params: { caminho: to.path.split('/').filter(Boolean) }, query: to.query, hash: to.hash }),
      },
      rota('auditoria', 'auditoria', () => import('@/views/auditoria/AuditoriaView.vue'), ADMIN),
      rota('privacidade', 'privacidade', () => import('@/views/privacidade/PrivacidadeView.vue'), ADMIN),

      // Tutor
      rota('meus-animais', 'meusAnimais', () => import('@/views/tutor/MeusAnimaisView.vue'), TUTOR),
      rota('meus-animais/:id', 'meuAnimal', () => import('@/views/tutor/MeuAnimalView.vue'), TUTOR),
      rota('minha-conta', 'minhaConta', () => import('@/views/tutor/MinhaContaView.vue'), TUTOR),

      rota('sem-permissao', 'semPermissao', () => import('@/views/SemPermissaoView.vue')),
    ],
  },

  // 404 (página própria, sem menu)
  { path: '/:caminho(.*)*', name: 'naoEncontrado', component: () => import('@/views/NaoEncontradoView.vue'), meta: { publica: true, pagina: 'naoEncontrado' } },
]

/** Cria o router com o guard. Em testes, passe `createMemoryHistory()`. */
export function criarRouter(history: RouterHistory = __DEMO__ ? createWebHashHistory() : createWebHistory()) {
  const r = createRouter({ history, routes: rotas, scrollBehavior: (_to, _from, salvo) => salvo ?? { top: 0 } })

  r.beforeEach(async (to) => {
    const sessao = SessaoStore.instancia
    await sessao.pronta
    return decidirNavegacao(
      { nome: to.name, fullPath: to.fullPath, params: to.params, meta: to.meta, autenticado: sessao.autenticado, perfil: sessao.perfil },
      to.query.volta,
    )
  })

  r.afterEach((to) => {
    const p = to.meta.pagina ? PAGINAS[to.meta.pagina] : null
    document.title = p ? `${p.titulo} · PetLives` : 'PetLives'
    document.querySelector('meta[name="description"]')?.setAttribute('content', p?.descricao ?? 'PetLives: saúde animal em campo')
  })

  return r
}

export const router = criarRouter()
