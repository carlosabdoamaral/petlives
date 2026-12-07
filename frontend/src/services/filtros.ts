/**
 * Opções dos filtros do portal (Local e Espécie) e motivos de descarte.
 * - Locais: `GET /addresses` (contratos §6.1 W2), só endereços ativos do escopo.
 * - Espécies e motivos de descarte: `GET /catalogs` (§6.2 W3), uma única requisição guardada em memória.
 */
import { aoSair } from '@/services/api'
import { escopoPortal } from '@/services/admin'
import { buscarCatalogos } from '@/services/catalogos'
import type { AddressRef } from '@/types/api'
import type { MotivoDescarte } from '@/types/catalogo'
import type { EspecieOpcao } from '@/types/painel'

interface CatalogoLeve {
  species: EspecieOpcao[]
  dismissReasons: MotivoDescarte[]
}

let catalogo: Promise<CatalogoLeve> | null = null

/** Descarta o catálogo guardado (usado ao sair da sessão e nos testes). */
export function limparCatalogoLeve(): void {
  catalogo = null
}
aoSair(limparCatalogoLeve)

function obterCatalogoLeve(): Promise<CatalogoLeve> {
  catalogo ??= buscarCatalogos<Partial<CatalogoLeve>>()
    .then((c) => ({
      species: [...(c.species ?? [])].sort((a, b) => (a.displayOrder ?? 0) - (b.displayOrder ?? 0) || a.name.localeCompare(b.name, 'pt-BR')),
      dismissReasons: [...(c.dismissReasons ?? [])].sort((a, b) => a.displayOrder - b.displayOrder),
    }))
    .catch((e) => {
      catalogo = null
      throw e
    })
  return catalogo
}

export async function listarEspecies(): Promise<EspecieOpcao[]> {
  return (await obterCatalogoLeve()).species
}

/** Motivos de descarte ativos, na ordem de exibição do catálogo. */
export async function listarMotivosDescarte(): Promise<MotivoDescarte[]> {
  return (await obterCatalogoLeve()).dismissReasons
}

/** Endereços ativos do escopo do usuário (filtro "Local"), ordenados por nome. Usa a leitura única de W2 em `admin.ts`. */
export async function listarLocais(): Promise<AddressRef[]> {
  const enderecos = await escopoPortal.enderecos()
  return enderecos
    .filter((e) => e.status !== 'INACTIVE')
    .map((e) => ({ id: e.id, name: e.name, companyId: e.companyId }))
    .sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
}
