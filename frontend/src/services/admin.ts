/**
 * Administração de cadastros (contratos §5.1, §5.2, §6.1, §6.3, N11): usuários, empresas, endereços e tutores.
 * Usuários, empresas e endereços usam `/api/admin/v1` (só ADMIN); tutores e o histórico usam `/api/web/v1`
 * (ADMIN e VET dentro do escopo). Não importa stores nem views.
 */
import { apiAdmin, apiWeb, type PaginadorCursor } from './api'
import { paginadorDe } from './paginacao'
import type { Page, ParametrosLista } from '@/types/api'
import type {
  AddressCreateRequest,
  AddressDto,
  AddressPatchRequest,
  AuditLogEntryDto,
  CompanyCreateRequest,
  CompanyDto,
  CompanyPatchRequest,
  CompanyRef,
  EntidadeHistorico,
  TutorCreateRequest,
  TutorDto,
  TutorPatchRequest,
  UserCreateRequest,
  UserDto,
  UserLinksRequest,
  UserPatchRequest,
} from '@/types/admin'

/** Limite máximo de página do contrato (§1.2). */
const LIMITE_MAXIMO = 100
/** Trava de segurança ao carregar "todas" as páginas de uma lista de apoio (selects). */
const MAX_PAGINAS_APOIO = 10

/** Carrega todas as páginas de uma listagem curta (empresas e endereços para selects). */
export async function carregarTodas<T>(carregar: (cursor: string | null) => Promise<Page<T>>): Promise<T[]> {
  const itens: T[] = []
  let cursor: string | null = null
  for (let i = 0; i < MAX_PAGINAS_APOIO; i++) {
    const p: Page<T> = await carregar(cursor)
    itens.push(...p.items)
    if (!p.nextCursor) break
    cursor = p.nextCursor
  }
  return itens
}

// ---------------------------------------------------------------- usuários (U1 a U6)

export type FiltrosUsuarios = { q?: string; profile?: string; status?: string; companyId?: string }

export const usuarios = {
  /** U1. */
  paginador(filtros: () => FiltrosUsuarios): PaginadorCursor<UserDto> {
    return paginadorDe<UserDto>(apiAdmin, '/users', () => ({ sort: 'name', ...filtros() }) as ParametrosLista)
  },
  /** U2. */
  obter: (id: string) => apiAdmin.obter<UserDto>(`/users/${encodeURIComponent(id)}`),
  /** U3: cria e envia o e-mail de definição de senha. */
  criar: (corpo: UserCreateRequest) => apiAdmin.criar<UserDto>('/users', corpo),
  /** U4: só os campos alterados + `baseVersion`. */
  atualizar: (id: string, corpo: UserPatchRequest) => apiAdmin.atualizar<UserDto>(`/users/${encodeURIComponent(id)}`, corpo),
  /** U5: exclusão lógica + status INACTIVE. 422 `cannot-delete-self`. */
  inativar: (id: string) => apiAdmin.excluir(`/users/${encodeURIComponent(id)}`),
  /** U6: substitui o conjunto de vínculos. 422 `invalid-links`. */
  substituirVinculos: (id: string, corpo: UserLinksRequest) => apiAdmin.substituir<UserDto>(`/users/${encodeURIComponent(id)}/links`, corpo),
}

// ---------------------------------------------------------------- empresas (C1 a C5)

export type FiltrosEmpresas = { q?: string; status?: string }

export const empresas = {
  /** C1. */
  paginador(filtros: () => FiltrosEmpresas): PaginadorCursor<CompanyDto> {
    return paginadorDe<CompanyDto>(apiAdmin, '/companies', () => filtros() as ParametrosLista)
  },
  /** C2: inclui `addresses`. */
  obter: (id: string) => apiAdmin.obter<CompanyDto>(`/companies/${encodeURIComponent(id)}`),
  /** C3. */
  criar: (corpo: CompanyCreateRequest) => apiAdmin.criar<CompanyDto>('/companies', corpo),
  /** C4: LWW por campo; 409 `field-conflict` em edição concorrente. */
  atualizar: (id: string, corpo: CompanyPatchRequest) => apiAdmin.atualizar<CompanyDto>(`/companies/${encodeURIComponent(id)}`, corpo),
  /** C5: 422 `company-has-active-addresses`. */
  inativar: (id: string) => apiAdmin.excluir(`/companies/${encodeURIComponent(id)}`),
  /** Empresas ativas (selects de vínculo e filtros). */
  todas: () => carregarTodas<CompanyDto>((cursor) => apiAdmin.listar<CompanyDto>('/companies', { limit: LIMITE_MAXIMO, cursor, status: 'ACTIVE' })),
}

// ---------------------------------------------------------------- endereços (D1 a D5)

export const enderecos = {
  /** D1: endereços ativos de uma empresa. */
  daEmpresa: (companyId: string) =>
    carregarTodas<AddressDto>((cursor) => apiAdmin.listar<AddressDto>('/addresses', { limit: LIMITE_MAXIMO, cursor, companyId, status: 'ACTIVE' })),
  /** D1 sem filtro de situação (tela da empresa mostra inativos). */
  todosDaEmpresa: (companyId: string) =>
    carregarTodas<AddressDto>((cursor) => apiAdmin.listar<AddressDto>('/addresses', { limit: LIMITE_MAXIMO, cursor, companyId })),
  /** D2. */
  obter: (id: string) => apiAdmin.obter<AddressDto>(`/addresses/${encodeURIComponent(id)}`),
  /** D3. */
  criar: (corpo: AddressCreateRequest) => apiAdmin.criar<AddressDto>('/addresses', corpo),
  /** D4: `companyId` não muda. */
  atualizar: (id: string, corpo: AddressPatchRequest) => apiAdmin.atualizar<AddressDto>(`/addresses/${encodeURIComponent(id)}`, corpo),
  /** D5: 422 `address-has-active-animals`. */
  inativar: (id: string) => apiAdmin.excluir(`/addresses/${encodeURIComponent(id)}`),
}

// ---------------------------------------------------------------- escopo do portal (W1, W2)

export const escopoPortal = {
  /** W1: empresas do escopo do usuário. */
  empresas: () => carregarTodas<CompanyRef>((cursor) => apiWeb.listar<CompanyRef>('/companies', { limit: LIMITE_MAXIMO, cursor })),
  /** W2: endereços do escopo (opcionalmente de uma empresa). */
  enderecos: (companyId?: string) =>
    carregarTodas<AddressDto>((cursor) => apiWeb.listar<AddressDto>('/addresses', { limit: LIMITE_MAXIMO, cursor, companyId })),
}

// ---------------------------------------------------------------- tutores (T1 a T5)

export type FiltrosTutores = { q?: string; companyId?: string }

export const tutores = {
  /** T1. */
  paginador(filtros: () => FiltrosTutores): PaginadorCursor<TutorDto> {
    return paginadorDe<TutorDto>(apiWeb, '/tutors', () => filtros() as ParametrosLista)
  },
  /** T1 com busca livre (seleção de tutor para vincular ao usuário; busca de tutor na Privacidade). */
  buscar: (q: string, companyId?: string) => apiWeb.listar<TutorDto>('/tutors', { limit: LIMITE_MAXIMO, q, companyId }),
  /** T2. */
  obter: (id: string) => apiWeb.obter<TutorDto>(`/tutors/${encodeURIComponent(id)}`),
  /** T3. */
  criar: (corpo: TutorCreateRequest) => apiWeb.criar<TutorDto>('/tutors', corpo),
  /** T4: 422 `tutor-anonymized` em tutor anonimizado. */
  atualizar: (id: string, corpo: TutorPatchRequest) => apiWeb.atualizar<TutorDto>(`/tutors/${encodeURIComponent(id)}`, corpo),
  /** T5: 422 `tutor-has-animals`. */
  inativar: (id: string) => apiWeb.excluir(`/tutors/${encodeURIComponent(id)}`),
}

// ---------------------------------------------------------------- histórico de cadastro (N11)

/** N11: alterações de um cadastro (PII mascarada pelo servidor). */
export function historicoDe(entidade: EntidadeHistorico, id: string): Promise<Page<AuditLogEntryDto>> {
  return apiWeb.listar<AuditLogEntryDto>(`/history/${entidade}/${encodeURIComponent(id)}`, { limit: 50 })
}
