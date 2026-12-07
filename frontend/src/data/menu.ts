import type { NomeIcone } from './icones'
import type { Perfil } from '@/types/api'
import { CATALOGO_INICIAL } from './catalogos'

/** Item do menu lateral (telas.md §2). A API revalida tudo: o menu só reflete o que o perfil pode abrir. */
export interface ItemMenu {
  chave: string
  rotulo: string
  rota: string
  icone: NomeIcone
  perfis: readonly Perfil[]
  /** 'exata' só ativa na própria rota (painel); 'prefixo' ativa também nas rotas filhas. */
  correspondencia: 'exata' | 'prefixo'
  /** Prefixo usado para marcar o item ativo (padrão: `rota`). */
  prefixoAtivo?: string
  /** Mostra contador terracota (conflitos de sincronização abertos). */
  contador?: 'sincronizacao'
  secao: 'principal' | 'cadastros'
}

const TODOS_LEITURA: readonly Perfil[] = ['ADMIN', 'VET', 'OBSERVER']

export const ITENS_MENU: readonly ItemMenu[] = [
  { chave: 'painel', rotulo: 'Painel', rota: '/', icone: 'grid', perfis: TODOS_LEITURA, correspondencia: 'exata', secao: 'principal' },
  { chave: 'meus-animais', rotulo: 'Meus animais', rota: '/meus-animais', icone: 'paw', perfis: ['TUTOR'], correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'animais', rotulo: 'Animais', rota: '/animais', icone: 'paw', perfis: TODOS_LEITURA, correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'atendimentos', rotulo: 'Atendimentos', rota: '/atendimentos', icone: 'stethoscope', perfis: TODOS_LEITURA, correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'agenda', rotulo: 'Agenda', rota: '/agenda', icone: 'calendar', perfis: TODOS_LEITURA, correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'avaliacoes-ambientais', rotulo: 'Avaliação ambiental', rota: '/avaliacoes-ambientais', icone: 'map-pin', perfis: TODOS_LEITURA, correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'sincronizacao', rotulo: 'Sincronização', rota: '/sincronizacao', icone: 'sync', perfis: ['ADMIN', 'VET'], correspondencia: 'prefixo', contador: 'sincronizacao', secao: 'principal' },
  { chave: 'relatorios', rotulo: 'Relatórios', rota: '/relatorios', icone: 'file-chart', perfis: TODOS_LEITURA, correspondencia: 'prefixo', secao: 'principal' },
  // Veterinário consulta catálogos em leitura e "sugere" alterações (telas.md §3.14): sem grupo Cadastros.
  { chave: 'catalogos-vet', rotulo: 'Catálogos', rota: `/cadastros/catalogos/${CATALOGO_INICIAL}`, prefixoAtivo: '/cadastros/catalogos', icone: 'library', perfis: ['VET'], correspondencia: 'prefixo', secao: 'principal' },
  { chave: 'minha-conta', rotulo: 'Minha conta', rota: '/minha-conta', icone: 'user', perfis: ['TUTOR'], correspondencia: 'prefixo', secao: 'principal' },
  // Grupo Cadastros (só Administrador)
  { chave: 'empresas', rotulo: 'Empresas e endereços', rota: '/cadastros/empresas', icone: 'building', perfis: ['ADMIN'], correspondencia: 'prefixo', secao: 'cadastros' },
  { chave: 'usuarios', rotulo: 'Usuários e vínculos', rota: '/cadastros/usuarios', icone: 'users', perfis: ['ADMIN'], correspondencia: 'prefixo', secao: 'cadastros' },
  { chave: 'tutores', rotulo: 'Tutores', rota: '/cadastros/tutores', icone: 'contact', perfis: ['ADMIN', 'VET'], correspondencia: 'prefixo', secao: 'cadastros' },
  { chave: 'catalogos', rotulo: 'Catálogos', rota: `/cadastros/catalogos/${CATALOGO_INICIAL}`, prefixoAtivo: '/cadastros/catalogos', icone: 'library', perfis: ['ADMIN'], correspondencia: 'prefixo', secao: 'cadastros' },
  { chave: 'auditoria', rotulo: 'Auditoria', rota: '/auditoria', icone: 'scroll', perfis: ['ADMIN'], correspondencia: 'prefixo', secao: 'cadastros' },
  { chave: 'privacidade', rotulo: 'Privacidade/LGPD', rota: '/privacidade', icone: 'shield', perfis: ['ADMIN'], correspondencia: 'prefixo', secao: 'cadastros' },
]

export interface MenuMontado {
  principal: ItemMenu[]
  /** Itens do grupo "Cadastros" (vazio fora do Administrador). */
  cadastros: ItemMenu[]
}

/** Itens do menu para o perfil. Sem perfil, menu vazio. */
export function montarMenu(perfil: Perfil | null | undefined): MenuMontado {
  const itens = perfil ? ITENS_MENU.filter((i) => i.perfis.includes(perfil)) : []
  return { principal: itens.filter((i) => i.secao === 'principal'), cadastros: itens.filter((i) => i.secao === 'cadastros') }
}

/** O item está ativo para o caminho atual? */
export function itemAtivo(item: ItemMenu, caminho: string): boolean {
  const base = item.prefixoAtivo ?? item.rota
  if (item.correspondencia === 'exata') return caminho === base
  return caminho === base || caminho.startsWith(base + '/')
}
