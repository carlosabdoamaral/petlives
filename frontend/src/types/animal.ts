/** Tipos de animais, tutores e genealogia (contratos §3, §6.3, §6.4). */
import type { AddressRef, AnimalRef, AuthorRef, CodeLabel, TutorRef } from './api'
import type { ReproductiveStatus } from './reproducao'

export type BreedKind = 'DEFINED' | 'UNDEFINED' | 'CROSSBREED'
export type Sexo = 'MALE' | 'FEMALE' | 'UNKNOWN'
export type SituacaoAnimal = 'ACTIVE' | 'INACTIVE' | 'DECEASED'
export type TipoIdentificador = 'MICROCHIP' | 'EAR_TAG' | 'TATTOO' | 'PEDIGREE_REGISTRY' | 'SISBOV' | 'NAME' | 'OTHER'
export type SituacaoIdentificador = 'ACTIVE' | 'LOST' | 'REPLACED'

export interface AnimalSummary {
  id: string
  name: string
  species: { id: string; code: string; name: string }
  breed: { id: string; name: string } | null
  breedKind: BreedKind
  sex: Sexo
  birthDate: string | null
  birthDateEstimated: boolean
  ageMonths: number | null
  address: AddressRef
  /** Nulo para Observador (o backend omite) e para animal sem tutor. Decida por `tutorRedacted`. */
  tutor: TutorRef | null
  tutorRedacted: boolean
  status: SituacaoAnimal
  activeAlerts: { critical: number; warning: number; info: number }
  validated: boolean
}

export interface AnimalIdentifierDto {
  id: string
  type: TipoIdentificador
  value: string
  appliedAt: string | null
  status: SituacaoIdentificador
}

export interface AnimalDetail extends AnimalSummary {
  version: number
  coat: { color: CodeLabel | null; pattern: string | null; hairType: string | null; markingsDescription: string | null }
  identifiers: AnimalIdentifierDto[]
  breedOrigins: { id: string; name: string }[]
  mother: AnimalRef | null
  father: AnimalRef | null
  motherExternal: { name: string; registry: string | null } | null
  fatherExternal: { name: string; registry: string | null } | null
  reproductiveStatus: ReproductiveStatus | null
  completeness: { percent: number; missing: CodeLabel[] }
  validatedBy: AuthorRef | null
  validatedAt: string | null
  openConflicts: { field: string; conflictId: string }[]
  createdAt: string
  updatedAt: string
}

export interface ParenteExterno {
  name: string
  registry?: string
}

export interface AnimalCreateRequest {
  id?: string
  name: string
  speciesId: string
  breedKind: BreedKind
  breedId?: string
  breedOriginIds?: string[]
  sex: Sexo
  birthDate?: string
  birthDateEstimated?: boolean
  coatColorId?: string
  coatPattern?: string
  hairType?: string
  markingsDescription?: string
  tutorId?: string
  addressId: string
  motherId?: string
  fatherId?: string
  motherExternal?: ParenteExterno
  fatherExternal?: ParenteExterno
  identifiers?: { type: TipoIdentificador; value: string; appliedAt?: string }[]
}

/** `AnimalPatchRequest` omite `id`, `identifiers` e `speciesId` (contratos §6.4). */
export type AnimalPatchRequest = Partial<Omit<AnimalCreateRequest, 'id' | 'identifiers' | 'speciesId'>> & {
  baseVersion: number
  status?: SituacaoAnimal
}

export interface AnimalIdentifierCreateRequest {
  id?: string
  type: TipoIdentificador
  value: string
  appliedAt?: string
}

export interface TutorDto {
  id: string
  companyId: string
  name: string
  phone: string | null
  email: string | null
  animalCount: number
  anonymized: boolean
  version: number
}

export interface GenealogyNode {
  animal: (AnimalRef & { sex: string; birthDate: string | null; breedName: string | null }) | null
  external: { name: string; registry: string | null } | null
  inScope: boolean
  mother: GenealogyNode | null
  father: GenealogyNode | null
}

export interface GenealogyResponse {
  root: GenealogyNode
  depth: number
  offspring: AnimalRef[]
}

export interface EmpresaRef {
  id: string
  legalName: string
  tradeName: string | null
}

/** `AddressDto` (§6.1): só o que a interface usa; o contrato não detalha mais campos. */
export interface EnderecoDto {
  id: string
  name: string
  companyId: string
}
