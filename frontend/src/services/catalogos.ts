/** Catálogos e organização em leitura (contratos §6.1 W1/W2 e §6.2 W3). */
import { apiWeb } from './api'
import type { Page } from '@/types/api'
import type { CatalogosPortal } from '@/types/catalogo'
import type { EmpresaRef, EnderecoDto } from '@/types/animal'

/** W3: pacote de catálogos (só linhas ativas). Única chamada de `/catalogs` do portal; `T` deixa a tela pedir só o recorte que usa. */
export function buscarCatalogos<T = CatalogosPortal>(): Promise<T> {
  return apiWeb.obter<T>('/catalogs')
}

/** W1. */
export function listarEmpresas(q?: string): Promise<Page<EmpresaRef>> {
  return apiWeb.listar<EmpresaRef>('/companies', { limit: 100, q })
}

/** W2: endereços do escopo ("Local"). Também liberado ao Tutor. */
export function listarEnderecos(companyId?: string, q?: string): Promise<Page<EnderecoDto>> {
  return apiWeb.listar<EnderecoDto>('/addresses', { limit: 100, companyId, q })
}
