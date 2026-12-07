/** Operações clínicas sobre o banco (usadas pela semente e pelos handlers): aferição, correção, atendimento. */
import type { AlertDto } from '@/types/alertaDto'
import type { MeasurementCreateRequest, MeasurementDto } from '@/types/clinico'
import type { SourceDevice } from '@/types/api'
import type { AnimalRec, AtendimentoRec, Banco } from './banco'
import { ESCALAS_ECC } from './catalogo'
import { avaliarAlertas, faixaDeReferencia, grupoEtario, pesosVigentes, QUANTIDADE_DO_TIPO, statusDaReferencia, unidadeSi, validarLimiteRigido } from './regras'
import { autoria, especieLinha } from './refs'
import { arredondar, iso } from './util'

export interface ParametrosMedicao {
  animal: AnimalRec
  encounterId: string
  userId: string | null
  corpo: MeasurementCreateRequest
  agora: Date
  novoId: () => string
  origem?: SourceDevice
  /** Correção: versão anterior e motivo. */
  anterior?: MeasurementDto
  motivo?: string
}

const UNIDADE_PADRAO: Record<string, string> = {
  TEMPERATURE: 'degC',
  HEART_RATE: 'bpm',
  RESPIRATORY_RATE: 'mpm',
  BLOOD_PRESSURE: 'mmHg',
  CRT: 's',
  WEIGHT: 'kg',
  BCS: 'score',
  HYDRATION: 'percent',
  BODY_MEASUREMENT: 'cm',
}

/** Grava uma aferição (limite rígido, faixa de referência e alertas). Lança 422 se o valor for impossível. */
export function gravarAfericao(b: Banco, p: ParametrosMedicao): { medicao: MeasurementDto; alertas: AlertDto[] } {
  const { corpo, animal } = p
  const tipo = corpo.type
  let valor: number | null = typeof corpo.numericValue === 'number' ? corpo.numericValue : null
  const detalhes: Record<string, unknown> = { ...(corpo.details ?? {}) }
  if (tipo === 'BLOOD_PRESSURE') {
    const leituras = Array.isArray(detalhes.readings) ? (detalhes.readings as { systolic?: number; diastolic?: number }[]) : []
    const uteis = (leituras.length > 1 ? leituras.slice(1) : leituras).map((l) => l.systolic).filter((v): v is number => typeof v === 'number')
    valor = uteis.length ? arredondar(uteis.reduce((s, v) => s + v, 0) / uteis.length, 0) : valor
  }
  validarLimiteRigido(b, animal, tipo, valor)
  const grupo = grupoEtario(b, animal, p.agora)
  const quantidade = QUANTIDADE_DO_TIPO[tipo]
  const via = corpo.method ?? null
  const ref = quantidade && tipo !== 'BLOOD_PRESSURE' ? faixaDeReferencia(b, animal, quantidade, via, grupo) : null
  if (tipo === 'BCS') {
    const esp = especieLinha(b, animal.speciesId)
    const escala = ESCALAS_ECC.find((e) => e.code === esp?.bcsScaleCode)
    if (escala && detalhes.scaleMax === undefined) detalhes.scaleMax = escala.max
    if (escala && detalhes.bcsScaleCode === undefined) detalhes.bcsScaleCode = escala.code
  }
  if (tipo === 'HYDRATION' && valor !== null) {
    const pesos = pesosVigentes(b, animal.id)
    const peso = pesos.length ? (pesos[pesos.length - 1].numericValue as number) : null
    detalhes.suggestedPercent = valor
    if (peso !== null && valor >= 5) detalhes.deficitMl = arredondar(peso * valor * 10, 0)
  }
  const eventAt = corpo.eventAt ?? iso(p.agora)
  const medicao: MeasurementDto = {
    id: corpo.id ?? p.novoId(),
    encounterId: p.encounterId,
    animalId: animal.id,
    type: tipo,
    numericValue: valor,
    unit: unidadeSi(corpo.unit ?? UNIDADE_PADRAO[tipo]),
    method: corpo.method ?? null,
    details: detalhes,
    note: corpo.note ?? null,
    context: corpo.context ?? 'REST',
    ageGroup: grupo,
    referenceStatus: statusDaReferencia(valor, ref, via, tipo),
    reference: ref,
    authorship: autoria(b, p.userId, eventAt, { recordedAt: corpo.recordedAt ?? p.agora, origem: p.origem }),
    previousVersionId: p.anterior?.id ?? null,
    correctionReason: p.motivo ?? null,
    divergentCorrection: false,
    corrected: false,
  }
  if (p.anterior) {
    p.anterior.corrected = true
    const quando = iso(p.agora)
    for (const a of b.alerts) {
      if (a.measurementId === p.anterior.id && a.type === 'RANGE' && (a.state === 'OPEN' || a.state === 'ACKNOWLEDGED')) {
        a.state = 'RESOLVED'
        a.resolved = { by: null, at: quando, note: 'Resolvido pelo sistema: a aferição foi corrigida.' }
        a.version++
      }
    }
  }
  b.measurements.push(medicao)
  const novos = avaliarAlertas(b, { animal, medicao, encounterId: p.encounterId, agora: p.agora, novoId: p.novoId })
  // Não repete alerta aberto da mesma regra; se o novo é mais grave, ele substitui o antigo (ADR-018).
  const PESO: Record<string, number> = { INFO: 1, WARNING: 2, CRITICAL: 3 }
  const finais = novos.filter((n) => {
    const abertos = b.alerts.filter((x) => x.animal?.id === animal.id && x.ruleCode === n.ruleCode && (x.state === 'OPEN' || x.state === 'ACKNOWLEDGED'))
    if (abertos.some((x) => PESO[x.severity] >= PESO[n.severity])) return false
    for (const x of abertos) {
      x.state = 'RESOLVED'
      x.resolved = { by: null, at: iso(p.agora), note: 'Substituído por um alerta de maior severidade.' }
      x.version++
    }
    return true
  })
  b.alerts.push(...finais)
  return { medicao, alertas: finais }
}

export function abrirAtendimentoRec(b: Banco, p: { id: string; animal: AnimalRec; vetId: string; reason: string | null; startedAt: string; origem?: SourceDevice }): AtendimentoRec {
  const rec: AtendimentoRec = {
    id: p.id,
    animalId: p.animal.id,
    addressId: p.animal.addressId,
    vetId: p.vetId,
    reason: p.reason,
    notes: null,
    status: 'OPEN',
    startedAt: p.startedAt,
    finishedAt: null,
    version: 1,
    authorship: autoria(b, p.vetId, p.startedAt, { origem: p.origem }),
  }
  b.encounters.push(rec)
  return rec
}
