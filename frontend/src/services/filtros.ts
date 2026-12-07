/**
 * Opções dos filtros do portal (Local e Espécie) e motivos de descarte.
 * - Locais: `GET /addresses` (contratos §6.1 W2), só endereços ativos do escopo.
 * - Espécies e motivos de descarte: `GET /catalogs` (§6.2 W3), uma única requisição guardada em memória.
 */
import { aoSair, apiWeb } from '@/services/api'
import type { AddressRef, Page } from '@/types/api'
import type { MotivoDescarte } from '@/types/alertaDto'
import type { EspecieOpcao } from '@/types/painel'

interface CatalogoLeve {
  species: EspecieOpcao[]
  dismissReasons: MotivoDescarte[]
}

interface EnderecoDto {
  id: string
  companyId: string
  name: string
  status?: 'ACTIVE' | 'INACTIVE'
}

let catalogo: Promise<CatalogoLeve> | null = null

/** Descarta o catálogo guardado (usado ao sair da sessão e nos testes). */
export function limparCatalogoLeve(): void {
  catalogo = null
}
aoSair(limparCatalogoLeve)

function obterCatalogoLeve(): Promise<CatalogoLeve> {
  catalogo ??= apiWeb
    .obter<Partial<CatalogoLeve>>('/catalogs')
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

/** Endereços ativos do escopo do usuário (filtro "Local"). Segue o cursor até 5 páginas de 100. */
export async function listarLocais(): Promise<AddressRef[]> {
  const locais: AddressRef[] = []
  let cursor: string | null = null
  for (let i = 0; i < 5; i++) {
    const pagina: Page<EnderecoDto> = await apiWeb.listar<EnderecoDto>('/addresses', { limit: 100, cursor })
    for (const e of pagina.items) if (e.status !== 'INACTIVE') locais.push({ id: e.id, name: e.name, companyId: e.companyId })
    cursor = pagina.nextCursor
    if (!cursor) break
  }
  return locais.sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
}
