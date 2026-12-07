/**
 * Catálogos da demonstração: a semente clínica do projeto (docs/semente-clinica.json, versão enxuta em
 * catalogoSemente.json) com ids determinísticos, mais o que a demonstração acrescenta (periquito-de-colar,
 * cores de pelagem, espécie Ave). Valores clínicos são os provisórios da semente (`validated: false`).
 */
import semente from './catalogoSemente.json'
import { idDet } from './util'

type Linha = Record<string, unknown> & { id: string; code: string }

/** Parte editável do catálogo: vai para o localStorage junto do restante dos dados. */
export interface CatalogoEditavel {
  species: Linha[]
  breeds: Linha[]
  coatColors: Linha[]
  vaccines: Linha[]
  foods: Linha[]
  referenceRanges: Linha[]
  hardLimits: Linha[]
  alertRules: Linha[]
}

/** Partes só de leitura (mudam por changelog novo no sistema real): recalculadas da semente. */
export interface CatalogoLeitura {
  bcsScales: Linha[]
  gestationReferences: Linha[]
  bodyMeasurementTypes: Linha[]
  weightFormulas: Linha[]
  breedPredispositions: Linha[]
  anamnesisTemplates: Linha[]
  environmentChecklistItems: Linha[]
  clinicalSettings: Record<string, unknown>[]
  dismissReasons: Linha[]
  hydrationReferences: Linha[]
  completenessFields: Linha[]
}

const FONTE_DEMO = 'Semente clínica PetLives, valor provisório; demonstração (valores aproximados, validar com a equipe veterinária)'

interface SementeBruta {
  species: Record<string, any>[]
  breeds: Record<string, any>[]
  referenceRanges: Record<string, any>[]
  hardLimits: Record<string, any>[]
  alertRules: Record<string, any>[]
  bcsScales: Record<string, any>[]
  vaccines: Record<string, any>[]
  gestation: Record<string, any>[]
  bodyMeasurements: Record<string, any>[]
  weightFormulas: Record<string, any>[]
  breedPredispositions: Record<string, any>[]
  anamnesis: { version: number; validated: boolean; sections: unknown[] }
  environmentChecklist: { scale: unknown; index: unknown; items: Record<string, any>[] }
  dismissReasons: string[]
  hydrationTable: Record<string, any>[]
  completenessFields: string[]
  foods: Record<string, any>[]
}
const S = semente as unknown as SementeBruta

const NOME_PLURAL: Record<string, string> = {
  DOG: 'Cães',
  CAT: 'Gatos',
  RABBIT: 'Coelhos',
  BIRD: 'Aves',
  EQUINE: 'Equinos',
  BOVINE: 'Bovinos',
  OVINE: 'Ovinos',
  CAPRINE: 'Caprinos',
  SWINE: 'Suínos',
}

const slug = (s: string): string =>
  s
    .normalize('NFD')
    .replace(/[̀-ͯ]/g, '')
    .replace(/[^A-Za-z0-9]+/g, '_')
    .replace(/^_|_$/g, '')
    .toUpperCase()

export const idEspecie = (codigo: string): string => idDet(`species:${codigo}`)
const idEsp = (codigo: string | null | undefined): string | null => (codigo ? idEspecie(codigo) : null)

const base = { active: true, version: 1, retiredAt: null, validatedBy: null, validatedAt: null }

export const NOME_RACA_RING_NECK = 'Periquito-de-colar (Psittacula krameri)'

const CORES: Record<string, string[]> = {
  DOG: ['Preto', 'Branco', 'Caramelo', 'Tricolor', 'Chocolate', 'Rajado'],
  CAT: ['Preto', 'Branco', 'Rajado (tigrado)', 'Laranja', 'Cinza', 'Tricolor (casco de tartaruga)'],
  EQUINE: ['Alazão', 'Baio', 'Tordilho', 'Preto', 'Castanho', 'Pampa'],
  BIRD: ['Verde (selvagem)', 'Azul', 'Lutino', 'Turquesa', 'Cinza', 'Albino', 'Violeta'],
}

export const REFERENCIA_PESO_RING_NECK = { min: 0.1, max: 0.14 }

/** Catálogo editável inicial (ids determinísticos). */
export function criarCatalogoEditavel(): CatalogoEditavel {
  const species: Linha[] = S.species.map((s, i) => ({
    ...base,
    id: idEspecie(s.code),
    code: s.code,
    name: s.code === 'BIRD' ? 'Ave (psitacídeo)' : s.name,
    namePlural: NOME_PLURAL[s.code] ?? null,
    scientificName: s.scientificName ?? null,
    bcsScaleCode: s.bcsScaleCode ?? null,
    neonateMaxDays: s.neonateMaxDays ?? null,
    youngMaxDays: s.youngMaxDays ?? null,
    usesSizeClass: !!s.usesSizeClass,
    sizeClassRule: s.sizeClassRule ?? null,
    vaccineAlertLeadDays: s.vaccineAlertLeadDays ?? null,
    bpAlertsEnabled: !!s.bpAlertsEnabled,
    displayOrder: i + 1,
    validated: false,
    source: FONTE_DEMO,
  }))

  const breeds: Linha[] = S.breeds.map((b) => ({
    ...base,
    id: idDet(`breed:${b.speciesCode}:${b.name}`),
    code: `${b.speciesCode}_${slug(b.name)}`,
    speciesId: idEspecie(b.speciesCode),
    name: b.name,
    brachycephalic: !!b.brachycephalic,
    adultWeightMinKg: b.adultWeightMinKg ?? null,
    adultWeightMaxKg: b.adultWeightMaxKg ?? null,
    validated: false,
    source: FONTE_DEMO,
  }))
  breeds.push({
    ...base,
    id: idDet(`breed:BIRD:${NOME_RACA_RING_NECK}`),
    code: 'BIRD_PERIQUITO_DE_COLAR',
    speciesId: idEspecie('BIRD'),
    name: NOME_RACA_RING_NECK,
    brachycephalic: false,
    adultWeightMinKg: REFERENCIA_PESO_RING_NECK.min,
    adultWeightMaxKg: REFERENCIA_PESO_RING_NECK.max,
    validated: false,
    source: 'Demonstração: valores aproximados (Ring Neck, 100 a 140 g); validar com a equipe veterinária',
  })

  const coatColors: Linha[] = Object.entries(CORES).flatMap(([cod, nomes]) =>
    nomes.map((nome) => ({ ...base, id: idDet(`coat:${cod}:${nome}`), code: `${cod}_${slug(nome)}`, speciesId: idEspecie(cod), name: nome })),
  )

  const vaccines: Linha[] = S.vaccines.map((v) => ({
    ...base,
    id: idDet(`vaccine:${v.code}`),
    code: v.code,
    name: v.name,
    speciesId: idEspecie(v.speciesCode),
    core: !!v.core,
    generatesSchedule: !!v.generatesSchedule,
    boosterIntervalDays: v.boosterIntervalDays ?? null,
    withdrawalNote: v.withdrawalNote ?? null,
    notes: v.notes ?? null,
    active: v.active !== false,
    validated: false,
    source: FONTE_DEMO,
    doses: (v.doses as Record<string, any>[]).map((d, i) => ({
      id: idDet(`dose:${v.code}:${i + 1}`),
      code: `${v.code}_D${i + 1}`,
      doseNumber: i + 1,
      label: d.label,
      ageWeeks: d.ageWeeks ?? null,
      intervalDaysFromPrevious: d.intervalDaysFromPrevious ?? null,
    })),
  }))

  const foods: Linha[] = S.foods.map((f) => ({
    ...base,
    id: idDet(`food:${f.name}`),
    code: slug(f.name),
    name: f.name,
    category: f.category ?? null,
    defaultUnit: f.unit,
    speciesId: idEsp(f.speciesCode),
  }))

  const referenceRanges: Linha[] = S.referenceRanges.map((r, i) => ({
    ...base,
    id: idDet(`range:${i}:${r.speciesCode}:${r.ageGroup}:${r.sizeClass}:${r.quantity}:${r.temperatureRoute}`),
    code: `REF-${r.speciesCode}-${r.ageGroup}-${r.sizeClass ?? 'ALL'}-${r.quantity}`,
    ruleVersion: 1,
    speciesId: idEspecie(r.speciesCode),
    ageGroup: r.ageGroup,
    sizeClass: r.sizeClass ?? null,
    temperatureRoute: r.temperatureRoute ?? null,
    quantity: r.quantity,
    minValue: r.min ?? null,
    maxValue: r.max ?? null,
    unit: r.unit,
    validated: false,
    source: FONTE_DEMO,
  }))

  const hardLimits: Linha[] = S.hardLimits.map((h, i) => ({
    ...base,
    id: idDet(`hard:${i}:${h.speciesCode}:${h.quantity}`),
    code: `LIM-${h.speciesCode ?? 'GLOBAL'}-${h.quantity}`,
    ruleVersion: 1,
    speciesId: idEsp(h.speciesCode),
    quantity: h.quantity,
    minValue: h.min ?? null,
    minExclusive: !!h.minExclusive,
    maxValue: h.max ?? null,
    unit: h.unit,
    suggestionDivisors: [10, 100, 1000],
    validated: false,
    source: FONTE_DEMO,
  }))

  const alertRules: Linha[] = S.alertRules.map((r) => ({
    ...base,
    id: idDet(`rule:${r.code}`),
    code: r.code,
    ruleVersion: r.version ?? 1,
    name: r.name,
    type: r.type,
    severity: r.severity,
    speciesId: idEsp(r.speciesCode),
    quantity: r.quantity ?? null,
    params: r.params ?? {},
    description: r.description ?? r.name,
    validated: false,
    source: FONTE_DEMO,
  }))

  return { species, breeds, coatColors, vaccines, foods, referenceRanges, hardLimits, alertRules }
}

function rotuloCampoCompletude(c: string): string {
  const [, resto] = c.split('.')
  return (resto ?? c).replace(/\(.*\)/, '').trim()
}

/** Catálogos de leitura (sempre derivados da semente). */
export function criarCatalogoLeitura(): CatalogoLeitura {
  const bcsScales: Linha[] = S.bcsScales.map((b) => ({
    id: idDet(`bcs:${b.code}`),
    code: b.code,
    speciesId: idEspecie(b.speciesCode),
    aptitude: b.aptitude ?? null,
    name: b.name,
    minScore: b.min,
    maxScore: b.max,
    step: b.step,
    idealMin: b.idealMin,
    idealMax: b.idealMax,
    lowWarning: b.lowWarning ?? null,
    lowCritical: b.lowCritical ?? null,
    highWarning: b.highWarning ?? null,
    highCritical: b.highCritical ?? null,
    ruleVersion: 1,
    validated: !!b.validated,
  }))
  const gestationReferences: Linha[] = S.gestation.map((g) => ({
    id: idDet(`gest:${g.speciesCode}:${g.breedName}`),
    code: `GEST-${g.speciesCode}${g.breedName ? `-${slug(g.breedName)}` : ''}`,
    speciesId: idEspecie(g.speciesCode),
    breedId: null,
    meanDays: g.days,
    minDays: g.rangeMin,
    maxDays: g.rangeMax,
    alertDaysBefore: g.alertDaysBefore,
    overdueAfterDays: g.overdueAfterDays,
    postpartumDays: 30,
    lactationMaxDays: null,
    ruleVersion: 1,
    validated: !!g.validated,
  }))
  const bodyMeasurementTypes: Linha[] = S.bodyMeasurements.map((b) => ({
    id: idDet(`bm:${b.speciesCode}:${b.code}`),
    code: b.code,
    speciesId: idEspecie(b.speciesCode),
    name: b.name,
    unit: b.unit,
    validated: !!b.validated,
  }))
  const weightFormulas: Linha[] = S.weightFormulas.map((w) => ({
    id: idDet(`wf:${w.code}`),
    code: w.code,
    speciesId: idEspecie(w.speciesCode),
    expression: w.expression,
    unit: w.unit,
    applicability: w.applicability,
    expectedErrorPercent: w.expectedErrorPercent,
    ruleVersion: 1,
    validated: !!w.validated,
  }))
  const breedPredispositions: Linha[] = S.breedPredispositions.map((p, i) => ({
    id: idDet(`bp:${i}:${p.breed}`),
    code: `PRED-${p.speciesCode}-${slug(p.breed)}-${i + 1}`,
    breedId: idDet(`breed:${p.speciesCode}:${p.breed}`),
    condition: p.condition,
    relatedQuantity: p.relatedQuantity,
    alertRuleCode: p.alertRuleCode,
    validated: !!p.validated,
  }))
  const anamnesisTemplates: Linha[] = [
    { id: idDet('anamnesis:GENERAL'), code: 'ANAMNESIS-GENERAL', speciesId: null, sections: S.anamnesis.sections, ruleVersion: S.anamnesis.version, validated: !!S.anamnesis.validated },
  ]
  const environmentChecklistItems: Linha[] = S.environmentChecklist.items.map((it, i) => ({
    id: idDet(`env:${it.code}`),
    code: it.code,
    groupLabel: it.group,
    label: it.label,
    critical: !!it.critical,
    displayOrder: i + 1,
  }))
  const clinicalSettings = [
    { code: 'ENVIRONMENT_SCALE', value: S.environmentChecklist.scale, ruleVersion: 1, validated: false },
    { code: 'ENVIRONMENT_INDEX', value: S.environmentChecklist.index, ruleVersion: 1, validated: false },
  ]
  const dismissReasons: Linha[] = S.dismissReasons.map((label, i) => ({
    id: idDet(`dismiss:${i}`),
    code: `DISMISS_${String(i + 1).padStart(2, '0')}`,
    label,
    requiresNote: label.startsWith('Outro'),
    displayOrder: i + 1,
  }))
  const hydrationReferences: Linha[] = S.hydrationTable.map((h, i) => ({
    id: idDet(`hyd:${i}`),
    code: `HIDR-${h.minPercent}-${h.maxPercent}`,
    minPercent: h.minPercent,
    maxPercent: h.maxPercent,
    signs: h.signs,
    rule: h.rule ?? null,
    ruleVersion: 1,
    validated: !!h.validated,
  }))
  const completenessFields: Linha[] = S.completenessFields.map((c, i) => ({
    id: idDet(`compl:${i}`),
    code: c.split(' ')[0].replace(/[^A-Za-z0-9_.]/g, '_').toUpperCase(),
    entity: c.split('.')[0],
    fieldPath: c.split(' ')[0],
    label: rotuloCampoCompletude(c),
    weight: 1,
    speciesId: null,
  }))
  return { bcsScales, gestationReferences, bodyMeasurementTypes, weightFormulas, breedPredispositions, anamnesisTemplates, environmentChecklistItems, clinicalSettings, dismissReasons, hydrationReferences, completenessFields }
}

/** Escalas de ECC (condição corporal) da semente: usadas para a faixa ideal e para a escala máxima. */
export const ESCALAS_ECC = S.bcsScales.map((b) => ({ code: b.code as string, speciesCode: b.speciesCode as string, min: b.min as number, max: b.max as number, idealMin: b.idealMin as number, idealMax: b.idealMax as number }))

/** Itens do índice ambiental (faixas e pontos). */
export const ESCALA_AMBIENTE = S.environmentChecklist.scale as { value: string; label: string; points: number | null }[]
export const FAIXAS_INDICE_AMBIENTE = (S.environmentChecklist.index as { bands: { min: number; label: string }[] }).bands
export const MINIMO_ITENS_INDICE = (S.environmentChecklist.index as { minimumItemsForIndex: number }).minimumItemsForIndex
