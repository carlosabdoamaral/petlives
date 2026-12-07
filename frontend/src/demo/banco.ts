/**
 * Banco em memória da demonstração, persistido no localStorage (`petlives.demo.v1`).
 * Os dados são gerados em relação a "hoje": quando o dia muda, o banco é recriado para a demonstração parecer atual.
 */
import type { AnimalIdentifierDto, BreedKind, Sexo, SituacaoAnimal } from '@/types/animal'
import type { AddressDto, AuditLogEntryDto, CatalogSuggestionDto, CompanyDto, DataExportRunDto, TutorDto } from '@/types/admin'
import type { AnamnesisDto, CoatHistoryDto, MeasurementDto } from '@/types/clinico'
import type { AlertDto } from '@/types/alertaDto'
import type { Authorship, Perfil } from '@/types/api'
import type { EnvironmentAssessmentDto } from '@/types/ambiente'
import type { SyncConflictDto } from '@/types/conflito'
import type { FeedingExecutionDto, FeedingPlanVersionDto } from '@/types/planoAlimentar'
import type { ReproductiveEventDto } from '@/types/reproducao'
import type { VaccinationDto } from '@/types/vacinas'
import type { CatalogoEditavel } from './catalogo'
import { criarBancoInicial, VERSAO_BANCO } from './semente'
import { dataLocal } from './util'

export const CHAVE_DEMO = 'petlives.demo.v1'

export interface UsuarioRec {
  id: string
  name: string
  email: string
  profile: Perfil
  status: 'ACTIVE' | 'INACTIVE'
  tutorId: string | null
  companyIds: string[]
  addressIds: string[]
  lastLoginAt: string | null
  version: number
}

export interface AnimalRec {
  id: string
  name: string
  speciesId: string
  breedId: string | null
  breedKind: BreedKind
  breedOriginIds: string[]
  sex: Sexo
  birthDate: string | null
  birthDateEstimated: boolean
  addressId: string
  tutorId: string | null
  status: SituacaoAnimal
  coatColorId: string | null
  coatPattern: string | null
  hairType: string | null
  markingsDescription: string | null
  identifiers: AnimalIdentifierDto[]
  motherId: string | null
  fatherId: string | null
  motherExternal: { name: string; registry: string | null } | null
  fatherExternal: { name: string; registry: string | null } | null
  coatChanges: CoatHistoryDto[]
  validated: boolean
  validatedById: string | null
  validatedAt: string | null
  version: number
  createdAt: string
  updatedAt: string
  /** Quem cadastrou e por qual canal (animais cadastrados pelo tutor ficam "pendentes de validação"). */
  createdById: string | null
}

export interface AtendimentoRec {
  id: string
  animalId: string
  addressId: string
  vetId: string
  reason: string | null
  notes: string | null
  status: 'OPEN' | 'FINISHED'
  startedAt: string
  finishedAt: string | null
  version: number
  authorship: Authorship
}

export interface PlanoRec {
  id: string
  animalId: string
  status: 'ACTIVE' | 'ENDED'
  versions: FeedingPlanVersionDto[]
}

export interface Banco {
  versao: number
  /** Dia local (AAAA-MM-DD) em que os dados foram gerados. */
  geradoEm: string
  companies: CompanyDto[]
  addresses: AddressDto[]
  users: UsuarioRec[]
  tutors: TutorDto[]
  animals: AnimalRec[]
  encounters: AtendimentoRec[]
  measurements: MeasurementDto[]
  anamneses: AnamnesisDto[]
  alerts: AlertDto[]
  vaccinations: VaccinationDto[]
  reproEvents: ReproductiveEventDto[]
  plans: PlanoRec[]
  executions: FeedingExecutionDto[]
  assessments: EnvironmentAssessmentDto[]
  conflicts: SyncConflictDto[]
  audit: AuditLogEntryDto[]
  suggestions: CatalogSuggestionDto[]
  exportRuns: DataExportRunDto[]
  catalogo: CatalogoEditavel
  /** Versão do catálogo (sobe a cada edição administrativa). */
  versaoCatalogo: number
  proximoAudit: number
}

let atual: Banco | null = null
let agendado: ReturnType<typeof setTimeout> | null = null

interface Guardado {
  versao: number
  geradoEm: string
  banco: Banco
}

function lerGuardado(): Banco | null {
  try {
    const bruto = localStorage.getItem(CHAVE_DEMO)
    if (!bruto) return null
    const g = JSON.parse(bruto) as Partial<Guardado>
    if (!g || g.versao !== VERSAO_BANCO || g.geradoEm !== dataLocal() || !g.banco || !Array.isArray(g.banco.animals) || !g.banco.catalogo) return null
    return g.banco
  } catch {
    return null
  }
}

/** Grava já (usado nos testes e ao fechar a página). */
export function gravarAgora(): void {
  if (agendado) {
    clearTimeout(agendado)
    agendado = null
  }
  if (!atual) return
  try {
    const g: Guardado = { versao: VERSAO_BANCO, geradoEm: atual.geradoEm, banco: atual }
    localStorage.setItem(CHAVE_DEMO, JSON.stringify(g))
  } catch {
    /* sem armazenamento (ou cheio): a demonstração segue só em memória */
  }
}

/** Agenda a gravação no localStorage (várias escritas seguidas viram uma). */
export function salvar(): void {
  if (agendado) return
  agendado = setTimeout(gravarAgora, 150)
}

/** Banco atual: restaurado do localStorage ou gerado do zero. */
export function obterBanco(): Banco {
  if (atual) return atual
  atual = lerGuardado() ?? criarBancoInicial(new Date())
  gravarAgora()
  return atual
}

/** "Restaurar dados da demonstração": descarta o que foi alterado e gera tudo de novo. */
export function restaurarBanco(): Banco {
  atual = criarBancoInicial(new Date())
  gravarAgora()
  return atual
}

/** Só para testes: esquece o banco em memória e o localStorage. */
export function limparBanco(): void {
  atual = null
  if (agendado) clearTimeout(agendado)
  agendado = null
  try {
    localStorage.removeItem(CHAVE_DEMO)
  } catch {
    /* idem */
  }
}

