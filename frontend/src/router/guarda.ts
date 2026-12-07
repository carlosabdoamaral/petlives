import type { RouteLocationRaw } from 'vue-router'
import type { Perfil } from '@/types/api'
import { voltaSegura } from '@/utils/rotas'
import { rotaInicial } from '@/utils/permissoes'

export interface EntradaGuarda {
  nome: string | symbol | null | undefined
  fullPath: string
  params: Record<string, unknown>
  meta: { publica?: boolean; perfis?: readonly Perfil[] }
  autenticado: boolean
  perfil: Perfil | null
}

/** Rotas que o Tutor não usa e que têm equivalente na área dele (telas.md §2: "→ /meus-animais"). */
function destinoDoTutor(e: EntradaGuarda): string | null {
  switch (e.nome) {
    case 'painel':
    case 'animais':
      return '/meus-animais'
    case 'fichaAnimal':
      return typeof e.params.id === 'string' ? `/meus-animais/${encodeURIComponent(e.params.id)}` : '/meus-animais'
    default:
      return null
  }
}

/**
 * Decisão do guard de rotas (função pura, testável):
 * 1. sem autenticação em rota protegida: `/entrar?volta=<destino>` (só caminho interno);
 * 2. autenticado em `/entrar`: vai para a rota inicial do perfil (ou `volta` segura);
 * 3. Tutor em rotas com equivalente: redireciona;
 * 4. perfil fora de `meta.perfis`: `/sem-permissao`.
 * A API sempre revalida; o guard só evita telas sem sentido para o perfil.
 */
export function decidirNavegacao(e: EntradaGuarda, volta?: unknown): true | RouteLocationRaw {
  if (!e.meta.publica && !e.autenticado) {
    const v = voltaSegura(e.fullPath)
    return { name: 'entrar', query: v && v !== '/' ? { volta: v } : {} }
  }
  if (e.autenticado && e.nome === 'entrar') return voltaSegura(volta) ?? rotaInicial(e.perfil)
  if (e.autenticado && e.perfil === 'TUTOR') {
    const d = destinoDoTutor(e)
    if (d) return d
  }
  if (e.meta.perfis && (!e.perfil || !e.meta.perfis.includes(e.perfil))) return { name: 'semPermissao' }
  return true
}
