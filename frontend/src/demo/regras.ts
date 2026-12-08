/**
 * Regras clínicas simplificadas da demonstração: grupo etário, faixa de referência, limite rígido (422) e geração de
 * alertas a partir das regras da semente (RANGE numéricas, comparação com a faixa, ECC, hidratação, TPC e perda de peso).
 * O servidor real tem mais regras (compostas, categóricas, agenda); aqui basta o que a demonstração exercita.
 */
import type { AlertDto, MeasurementType } from '@/types/alertaDto'
import type { AnimalRec, Banco } from './banco'
import type { AgeGroup, MeasurementContext, MeasurementDto, MeasurementReference, ReferenceStatus, ReferenciaAtendimento } from '@/types/clinico'
import { ESCALAS_ECC } from './catalogo'
import { animalRef, enderecoRef, especieLinha, racaLinha, type Linha } from './refs'
import { ProblemaDemo, arredondar, diasEntre, idadeEmDias, iso, virgula } from './util'

export const QUANTIDADE_DO_TIPO: Record<MeasurementType, string | null> = {
  TEMPERATURE: 'TEMPERATURE',
  HEART_RATE: 'HEART_RATE',
  RESPIRATORY_RATE: 'RESPIRATORY_RATE',
  BLOOD_PRESSURE: 'SYSTOLIC_BP',
  CRT: 'CRT',
  WEIGHT: 'WEIGHT',
  BCS: 'BCS',
  HYDRATION: 'HYDRATION_PERCENT',
  BODY_MEASUREMENT: 'BODY_MEASUREMENT',
}

const NOME_GRANDEZA: Record<string, string> = {
  TEMPERATURE: 'temperatura',
  HEART_RATE: 'frequência cardíaca',
  RESPIRATORY_RATE: 'frequência respiratória',
  CRT: 'TPC',
  WEIGHT: 'peso',
  BCS: 'ECC',
  HYDRATION_PERCENT: 'hidratação',
  SYSTOLIC_BP: 'pressão sistólica',
}

export const unidadeSi = (u: string): string => (u === '°C' ? 'degC' : u === '%' ? 'percent' : u)
const UNIDADE_TEXTO: Record<string, string> = { degC: '°C', percent: '%', score: '', s: 's', kg: 'kg', bpm: 'bpm', mpm: 'mpm', mmHg: 'mmHg', cm: 'cm' }
const textoUnidade = (u: string): string => UNIDADE_TEXTO[u] ?? u

const VIAS_COMPARAVEIS = ['RECTAL', 'CLOACAL']
const PESO_ORDEM: Record<string, number> = { INFO: 1, WARNING: 2, CRITICAL: 3 }

// ---------------------------------------------------------------- animal

export function grupoEtario(b: Banco, a: AnimalRec, ref: Date | number = Date.now()): AgeGroup {
  const esp = especieLinha(b, a.speciesId)
  const dias = idadeEmDias(a.birthDate, ref)
  if (dias === null || !esp || esp.code === 'BIRD') return 'ADULT'
  if (typeof esp.neonateMaxDays === 'number' && dias <= esp.neonateMaxDays) return 'NEONATE'
  if (typeof esp.youngMaxDays === 'number' && dias <= esp.youngMaxDays) return 'YOUNG'
  return 'ADULT'
}

/** Pesos vigentes (não substituídos por correção) do animal, do mais antigo ao mais recente. */
export function pesosVigentes(b: Banco, animalId: string): MeasurementDto[] {
  return b.measurements
    .filter((m) => m.animalId === animalId && m.type === 'WEIGHT' && !m.corrected && m.numericValue !== null)
    .sort((x, y) => x.authorship.eventAt.localeCompare(y.authorship.eventAt))
}

export function classeDePorte(b: Banco, a: AnimalRec): 'SMALL' | 'MEDIUM' | 'LARGE' | null {
  const esp = especieLinha(b, a.speciesId)
  if (!esp?.usesSizeClass || !esp.sizeClassRule) return null
  const regra = esp.sizeClassRule as Record<string, { minKg?: number; maxKg?: number } | string>
  const raca = racaLinha(b, a.breedId)
  const pesos = pesosVigentes(b, a.id)
  const atual = pesos.length ? (pesos[pesos.length - 1].numericValue as number) : null
  const kg = regra.basis === 'CURRENT_WEIGHT' ? (atual ?? (raca?.adultWeightMaxKg as number | null)) : ((raca?.adultWeightMaxKg as number | null) ?? atual)
  if (kg === null || kg === undefined) return null
  for (const classe of ['SMALL', 'MEDIUM', 'LARGE'] as const) {
    const f = regra[classe] as { minKg?: number; maxKg?: number } | undefined
    if (!f) continue
    if ((f.minKg === undefined || kg >= f.minKg) && (f.maxKg === undefined || kg < f.maxKg)) return classe
  }
  return null
}

// ---------------------------------------------------------------- referência

/** Faixa da semente para a grandeza (grupo etário, porte e via já resolvidos). */
export function faixaDeReferencia(b: Banco, a: AnimalRef2, quantidade: string, via: string | null, grupo: AgeGroup): MeasurementReference | null {
  const animal = a
  const esp = especieLinha(b, animal.speciesId)
  if (!esp) return null
  if (quantidade === 'WEIGHT') {
    const raca = racaLinha(b, animal.breedId)
    if (!raca || raca.adultWeightMinKg === null || raca.adultWeightMaxKg === null || grupo !== 'ADULT') return null
    return { min: raca.adultWeightMinKg, max: raca.adultWeightMaxKg, unit: 'kg', validated: false, rangeCode: null, basis: 'BREED_WEIGHT' }
  }
  if (quantidade === 'BCS') {
    const escala = bcsDaEspecie(b, esp)
    return escala ? { min: escala.idealMin, max: escala.idealMax, unit: 'score', validated: false, rangeCode: escala.code, basis: 'BCS_SCALE' } : null
  }
  const classe = classeDePorte(b, animal)
  const doGrupo = (g: AgeGroup): Linha[] =>
    b.catalogo.referenceRanges.filter((r) => r.speciesId === esp.id && r.quantity === quantidade && r.ageGroup === g && r.active !== false) as Linha[]
  let candidatas = doGrupo(grupo)
  if (candidatas.length === 0 && grupo === 'YOUNG') candidatas = doGrupo('ADULT')
  if (candidatas.length === 0) return null
  if (esp.usesSizeClass) {
    const porPorte = candidatas.filter((r) => r.sizeClass === classe)
    candidatas = porPorte.length ? porPorte : candidatas.filter((r) => r.sizeClass === null)
  }
  if (quantidade === 'TEMPERATURE') {
    if (via && !VIAS_COMPARAVEIS.includes(via)) return null
    if (esp.code === 'BIRD' && via === 'RECTAL') via = 'CLOACAL'
    const porVia = candidatas.filter((r) => r.temperatureRoute === via)
    candidatas = porVia.length ? porVia : candidatas.filter((r) => r.temperatureRoute === null || r.temperatureRoute === undefined)
  }
  const r = candidatas[0]
  if (!r) return null
  return { min: r.minValue ?? null, max: r.maxValue ?? null, unit: unidadeSi(String(r.unit)), validated: !!r.validated, rangeCode: r.code, basis: 'REFERENCE_RANGE' }
}
type AnimalRef2 = AnimalRec

function bcsDaEspecie(_b: Banco, esp: Linha): { code: string; idealMin: number; idealMax: number; max: number } | null {
  return ESCALAS_ECC.find((e) => e.code === esp.bcsScaleCode) ?? null
}

export function statusDaReferencia(valor: number | null, ref: MeasurementReference | null, via: string | null, tipo: MeasurementType): ReferenceStatus {
  if (valor === null) return 'NO_REFERENCE'
  if (tipo === 'TEMPERATURE' && via && !VIAS_COMPARAVEIS.includes(via)) return 'NOT_COMPARABLE'
  if (!ref) return 'NO_REFERENCE'
  if (ref.max !== null && valor > ref.max) return 'ABOVE'
  if (ref.min !== null && valor < ref.min) return 'BELOW'
  return 'WITHIN'
}

/** Referências mostradas no atendimento antes de gravar ("ref. 200 a 450 bpm"). */
export function referenciasDoAtendimento(b: Banco, a: AnimalRec): ReferenciaAtendimento[] {
  const grupo = grupoEtario(b, a)
  const saida: ReferenciaAtendimento[] = []
  const add = (quantidade: string, via: string | null): void => {
    const r = faixaDeReferencia(b, a, quantidade, via, grupo)
    if (r) saida.push({ quantity: quantidade, min: r.min, max: r.max, unit: r.unit, basis: r.basis, rangeCode: r.rangeCode, validated: r.validated, temperatureRoute: via })
  }
  const esp = especieLinha(b, a.speciesId)
  add('TEMPERATURE', esp?.code === 'BIRD' ? 'CLOACAL' : 'RECTAL')
  for (const q of ['HEART_RATE', 'RESPIRATORY_RATE', 'WEIGHT', 'BCS']) add(q, null)
  return saida
}

// ---------------------------------------------------------------- limite rígido

const CASAS: Record<string, number> = { WEIGHT: 3, HEART_RATE: 0, RESPIRATORY_RATE: 0 }

export function validarLimiteRigido(b: Banco, a: AnimalRec, tipo: MeasurementType, valor: number | null, campo = 'numericValue'): void {
  const quantidade = QUANTIDADE_DO_TIPO[tipo]
  if (!quantidade || valor === null || tipo === 'BLOOD_PRESSURE') return
  const esp = especieLinha(b, a.speciesId)
  const limites = b.catalogo.hardLimits.filter((l) => l.quantity === quantidade && l.active !== false) as Linha[]
  const l = limites.find((x) => x.speciesId === esp?.id) ?? limites.find((x) => x.speciesId === null)
  if (!l) return
  const min = l.minValue as number | null
  const max = l.maxValue as number | null
  const abaixo = min !== null && (l.minExclusive ? valor <= min : valor < min)
  const acima = max !== null && valor > max
  if (!abaixo && !acima) return
  const casas = CASAS[quantidade] ?? 1
  const dentro = (v: number): boolean => (min === null || (l.minExclusive ? v > min : v >= min)) && (max === null || v <= max)
  let sugestao: number | null = null
  const candidatos = ((l.suggestionDivisors as number[]) ?? [10, 100, 1000]).map((d) => arredondar(valor / d, casas)).filter(dentro)
  if (quantidade === 'WEIGHT') {
    const pesos = pesosVigentes(b, a.id)
    const anterior = pesos.length ? (pesos[pesos.length - 1].numericValue as number) : null
    if (anterior !== null) {
      const plausiveis = candidatos.filter((c) => Math.abs(c - anterior) <= anterior * 0.3)
      plausiveis.sort((x, y) => Math.abs(x - anterior) - Math.abs(y - anterior))
      sugestao = plausiveis[0] ?? null
    }
  } else sugestao = candidatos[0] ?? null
  const un = textoUnidade(unidadeSi(String(l.unit)))
  const plural = String(esp?.namePlural ?? 'a espécie').toLowerCase()
  const msg = `Valor impossível para ${l.speciesId ? plural : 'os animais'} (aceito de ${virgula(min ?? 0, 3)} a ${virgula(max ?? 0, 3)}${un ? ' ' + un : ''}). Verifique a digitação.`
  throw new ProblemaDemo(422, 'hard-limit-violation', 'Valor impossível', msg, [
    { field: campo, code: 'HARD_LIMIT', message: msg, rejectedValue: valor, min: min ?? undefined, max: max ?? undefined, unit: unidadeSi(String(l.unit)), suggestion: sugestao },
  ])
}

// ---------------------------------------------------------------- alertas

function comparar(op: string, v: number, limite: number): boolean {
  switch (op) {
    case '>=':
      return v >= limite
    case '>':
      return v > limite
    case '<=':
      return v <= limite
    case '<':
      return v < limite
    default:
      return false
  }
}

export interface ContextoAlerta {
  animal: AnimalRec
  medicao: MeasurementDto
  encounterId: string | null
  agora: Date
  novoId: () => string
}

function montarAlerta(b: Banco, c: ContextoAlerta, regra: Linha, severidade: string, rebaixado: boolean, resumo: string, contexto: Record<string, unknown>): AlertDto {
  const m = c.medicao
  return {
    id: c.novoId(),
    ruleCode: regra.code,
    ruleVersion: Number(regra.ruleVersion ?? 1),
    ruleDescription: String(regra.description ?? regra.name ?? regra.code),
    ruleValidated: !!regra.validated,
    type: regra.type,
    severity: severidade as AlertDto['severity'],
    state: 'OPEN',
    animal: animalRef(b, c.animal),
    address: enderecoRef(b, c.animal.addressId),
    environmentAssessmentId: null,
    encounterId: c.encounterId,
    downgraded: rebaixado,
    summary: resumo,
    measurementId: m.id,
    measurementType: m.type,
    observedValue: m.numericValue,
    unit: m.unit,
    context: contexto,
    triggeredAt: iso(c.agora),
    acknowledged: null,
    resolved: null,
    dismissed: null,
    version: 1,
  }
}

/** Avalia as regras da semente para uma aferição recém-gravada. Devolve só os alertas novos (um por grandeza: o mais grave). */
export function avaliarAlertas(b: Banco, c: ContextoAlerta): AlertDto[] {
  const m = c.medicao
  const quantidade = QUANTIDADE_DO_TIPO[m.type]
  const esp = especieLinha(b, c.animal.speciesId)
  const raca = racaLinha(b, c.animal.breedId)
  if (!quantidade || !esp || m.numericValue === null) return []
  const via = m.method
  if (m.type === 'TEMPERATURE' && via && !VIAS_COMPARAVEIS.includes(via)) return []
  const valor = m.numericValue
  const ctx: MeasurementContext = m.context
  const gerados: { regra: Linha; severidade: string; rebaixado: boolean; resumo: string; extra: Record<string, unknown> }[] = []
  const regras = (b.catalogo.alertRules as Linha[]).filter((r) => r.active !== false && r.quantity === quantidade && (r.speciesId === null || r.speciesId === esp.id))

  for (const r of regras) {
    const p = (r.params ?? {}) as Record<string, any>
    if (p.kind === 'COMPOSITE' || p.kind === 'CATEGORICAL') continue
    if (Array.isArray(p.ageGroups) && !p.ageGroups.includes(m.ageGroup)) continue
    if (m.type === 'TEMPERATURE' && Array.isArray(p.temperatureRoutes) && (!via || !p.temperatureRoutes.includes(via))) continue
    if (p.breedFlag === 'brachycephalic' && !raca?.brachycephalic) continue
    if (Array.isArray(p.excludeSpecies) && p.excludeSpecies.includes(esp.code)) continue
    let dispara = false
    let extra: Record<string, unknown> = {}
    let resumo = `${NOME_GRANDEZA[quantidade] ?? quantidade} ${virgula(valor, CASAS[quantidade] ?? 1)}${textoUnidade(m.unit) ? ' ' + textoUnidade(m.unit) : ''}`
    if (r.type === 'RANGE') {
      if (p.comparison === 'ABOVE_REFERENCE') dispara = !!m.reference && m.reference.max !== null && valor > m.reference.max
      else if (p.comparison === 'BELOW_REFERENCE') dispara = !!m.reference && m.reference.min !== null && valor < m.reference.min
      else if (p.operator && typeof p.threshold === 'number') {
        if (quantidade === 'BCS' && p.scaleCode && p.scaleCode !== esp.bcsScaleCode) continue
        dispara = comparar(p.operator, valor, p.threshold)
        if (dispara && typeof p.below === 'number' && !(valor < p.below)) dispara = false
        if (dispara && typeof p.above === 'number' && !(valor > p.above)) dispara = false
        if (quantidade === 'BCS') resumo = `ECC ${virgula(valor, 1)}`
      }
    } else if (r.type === 'TREND' && quantidade === 'WEIGHT') {
      if (Array.isArray(p.excludeAgeGroups) && p.excludeAgeGroups.includes(m.ageGroup)) continue
      const janela = Number(p.windowDays ?? 14)
      const inicio = new Date(c.agora.getTime() - janela * 86_400_000).toISOString()
      const anteriores = b.measurements.filter(
        (x) => x.animalId === m.animalId && x.type === 'WEIGHT' && !x.corrected && x.id !== m.id && x.numericValue !== null && x.authorship.eventAt >= inicio && x.authorship.eventAt <= m.authorship.eventAt && (!p.sameMethodOnly || x.method === m.method),
      )
      if (anteriores.length + 1 >= Number(p.minMeasurements ?? 2) && anteriores.length > 0) {
        const maior = Math.max(...anteriores.map((x) => x.numericValue as number))
        const perda = ((maior - valor) / maior) * 100
        dispara = perda >= Number(p.lossPercent) && (typeof p.below !== 'number' || perda < p.below)
        if (dispara) {
          resumo = `perda de peso de ${virgula(perda, 0)}% em ${janela} dias`
          extra = { lossPercent: arredondar(perda, 1), windowDays: janela, maxWeightKg: maior }
        }
      }
    }
    if (!dispara) continue
    let severidade = String(r.severity)
    let rebaixado = false
    const rebaixo = p.downgradeToOnContext as { severity: string; contexts: string[] } | null | undefined
    if (rebaixo && rebaixo.contexts.includes(ctx)) {
      severidade = rebaixo.severity
      rebaixado = true
    }
    gerados.push({ regra: r, severidade, rebaixado, resumo, extra: { ...extra, context: ctx } })
  }
  if (gerados.length === 0) return []
  // Substituição (ADR-018): só o de maior severidade por grandeza; empate favorece a regra da espécie.
  gerados.sort((x, y) => (PESO_ORDEM[y.severidade] ?? 0) - (PESO_ORDEM[x.severidade] ?? 0) || Number(y.regra.speciesId !== null) - Number(x.regra.speciesId !== null))
  const g = gerados[0]
  return [montarAlerta(b, c, g.regra, g.severidade, g.rebaixado, g.resumo, g.extra)]
}

/** Dias entre duas datas ISO (usado em resumos). */
export const diasDesde = (isoData: string, agora: Date): number => diasEntre(new Date(isoData), agora)
