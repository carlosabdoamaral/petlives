/** Subconjunto do `CatalogBundle` (contratos §6.2 W3 e §9.1) usado pelas telas de animais e atendimento. */

export interface EspecieCatalogo {
  id: string
  code: string
  name: string
  namePlural: string | null
  bcsScaleCode: string | null
  neonateMaxDays: number | null
  youngMaxDays: number | null
  displayOrder: number
}

export interface RacaCatalogo {
  id: string
  code: string
  speciesId: string
  name: string
  brachycephalic: boolean
  adultWeightMinKg: number | null
  adultWeightMaxKg: number | null
}

export interface CorPelagemCatalogo {
  id: string
  code: string
  speciesId: string
  name: string
}

export interface DoseVacina {
  id: string
  code: string
  doseNumber: number
  label: string
  ageWeeks: number | null
  intervalDaysFromPrevious: number | null
}

export interface VacinaCatalogo {
  id: string
  code: string
  name: string
  speciesId: string
  core: boolean
  generatesSchedule: boolean
  boosterIntervalDays: number | null
  withdrawalNote: string | null
  doses: DoseVacina[]
}

export interface AlimentoCatalogo {
  id: string
  code: string
  name: string
  category: string | null
  defaultUnit: 'g' | 'kg' | 'mL'
  speciesId: string | null
}

export interface EscalaEcc {
  id: string
  code: string
  speciesId: string
  aptitude: string | null
  name: string
  minScore: number
  maxScore: number
  step: number
  idealMin: number
  idealMax: number
}

export interface RegraHidratacao {
  mucousMembranes?: 'MOIST' | 'TACKY' | 'DRY'
  skinTurgor?: 'NORMAL' | 'DECREASED' | 'MARKEDLY_DECREASED'
  crtMaxSeconds?: number
  crtMinSeconds?: number
  enophthalmos?: boolean
}

export interface ReferenciaHidratacao {
  id: string
  code: string
  minPercent: number
  maxPercent: number
  signs: string
  rule: RegraHidratacao | null
}

export type TipoCampoAnamnese = 'TEXT' | 'SELECT' | 'MULTISELECT' | 'NUMBER' | 'BOOLEAN'

export interface CampoAnamnese {
  code: string
  label: string
  type: TipoCampoAnamnese
  options?: string[]
}

export interface SecaoAnamnese {
  code: string
  title: string
  fields: CampoAnamnese[]
}

export interface ModeloAnamnese {
  id: string
  code: string
  speciesId: string | null
  sections: SecaoAnamnese[]
  ruleVersion: number
}

export interface MotivoDescarte {
  id: string
  code: string
  label: string
  requiresNote: boolean
  displayOrder: number
}

export interface CatalogosPortal {
  version: number
  species: EspecieCatalogo[]
  breeds: RacaCatalogo[]
  coatColors: CorPelagemCatalogo[]
  vaccines: VacinaCatalogo[]
  foods: AlimentoCatalogo[]
  bcsScales: EscalaEcc[]
  hydrationReferences: ReferenciaHidratacao[]
  anamnesisTemplates: ModeloAnamnese[]
  dismissReasons: MotivoDescarte[]
}
