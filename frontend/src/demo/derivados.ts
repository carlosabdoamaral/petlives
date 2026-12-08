/** DTOs derivados do banco (resumo/ficha do animal, atendimento, linha do tempo, séries). Nada aqui grava. */
import type { AnimalDetail, AnimalSummary } from '@/types/animal'
import type { AuthorRef } from '@/types/api'
import type { AnamnesisDto, EncounterDto, MeasurementDto, PontoSerie, SeriesResponse, TimelineItem, TimelineMeasurement, TipoSerie, VersionSnapshot } from '@/types/clinico'
import type { FeedingPlanDto } from '@/types/planoAlimentar'
import type { AnimalReproductionResponse, ReproductiveStatus } from '@/types/reproducao'
import type { AnimalRec, AtendimentoRec, Banco, PlanoRec, UsuarioRec } from './banco'
import { faixaDeReferencia, grupoEtario, referenciasDoAtendimento } from './regras'
import { animalRef, autorRef, enderecoRef, especieLinha, racaLinha, tutorRef, usuarioPorId } from './refs'
import { dataLocal, diasEntre, idadeEmDias, idadeEmMeses, iso, somarDias } from './util'

// ---------------------------------------------------------------- escopo

export function escopoEnderecos(b: Banco, u: UsuarioRec): string[] {
  return u.profile === 'ADMIN' ? b.addresses.map((a) => a.id) : u.addressIds
}

export function animalVisivel(b: Banco, u: UsuarioRec, a: AnimalRec): boolean {
  if (u.profile === 'ADMIN') return true
  if (u.profile === 'TUTOR') return !!u.tutorId && a.tutorId === u.tutorId
  return u.addressIds.includes(a.addressId)
}

// ---------------------------------------------------------------- animal

export function contagemAlertas(b: Banco, animalId: string): { critical: number; warning: number; info: number } {
  const c = { critical: 0, warning: 0, info: 0 }
  for (const al of b.alerts) {
    if (al.animal?.id !== animalId || (al.state !== 'OPEN' && al.state !== 'ACKNOWLEDGED')) continue
    if (al.severity === 'CRITICAL') c.critical++
    else if (al.severity === 'WARNING') c.warning++
    else c.info++
  }
  return c
}

export function resumoAnimal(b: Banco, a: AnimalRec, u: UsuarioRec): AnimalSummary {
  const esp = especieLinha(b, a.speciesId)
  const raca = racaLinha(b, a.breedId)
  const observador = u.profile === 'OBSERVER'
  return {
    id: a.id,
    name: a.name,
    species: { id: a.speciesId, code: esp?.code ?? '', name: esp?.name ?? '' },
    breed: raca ? { id: raca.id, name: raca.name } : null,
    breedKind: a.breedKind,
    sex: a.sex,
    birthDate: a.birthDate,
    birthDateEstimated: a.birthDateEstimated,
    ageMonths: idadeEmMeses(a.birthDate),
    address: enderecoRef(b, a.addressId),
    tutor: observador ? null : tutorRef(b, a.tutorId),
    tutorRedacted: observador,
    status: a.status,
    activeAlerts: contagemAlertas(b, a.id),
    validated: a.validated,
  }
}

export function statusReprodutivo(b: Banco, a: AnimalRec): ReproductiveStatus | null {
  const esp = especieLinha(b, a.speciesId)
  if (a.sex !== 'FEMALE') return null
  if (esp?.code === 'BIRD') return { status: 'NOT_APPLICABLE', sinceEventId: null, since: null, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
  const eventos = eventosReprodutivos(b, a.id)
  const ultimo = eventos.find((e) => e.type !== 'HEAT' && e.type !== 'WEANING')
  const gest = gestacaoDaEspecie(esp?.code)
  if (!ultimo) return { status: 'EMPTY', sinceEventId: null, since: null, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
  const desde = ultimo.authorship.eventAt
  if (ultimo.type === 'BIRTH') {
    const dias = diasEntre(new Date(desde), new Date())
    return { status: dias <= 30 ? 'POSTPARTUM' : 'LACTATING', sinceEventId: ultimo.id, since: desde, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
  }
  if (ultimo.type === 'ABORTION') return { status: 'EMPTY', sinceEventId: ultimo.id, since: desde, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
  if (ultimo.type === 'PREGNANCY_DIAGNOSIS' && ultimo.diagnosisResult === 'NEGATIVE') return { status: 'EMPTY', sinceEventId: ultimo.id, since: desde, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
  const base = eventos.find((e) => e.type === 'NATURAL_MATING' || e.type === 'ARTIFICIAL_INSEMINATION') ?? ultimo
  const cobertura = base.authorship.eventAt
  const dia = diasEntre(new Date(cobertura), new Date())
  return {
    status: ultimo.type === 'PREGNANCY_DIAGNOSIS' ? 'PREGNANT' : 'BRED',
    sinceEventId: ultimo.id,
    since: desde,
    expectedBirthDate: ultimo.expectedBirthDate ?? dataLocal(somarDias(new Date(cobertura), gest)),
    gestationDay: dia,
    gestationLengthDays: gest,
  }
}

const GESTACAO: Record<string, number> = { DOG: 63, CAT: 65, EQUINE: 340, RABBIT: 31 }
export const gestacaoDaEspecie = (codigo: string | undefined): number => GESTACAO[codigo ?? ''] ?? 60

export function eventosReprodutivos(b: Banco, animalId: string): AnimalReproductionResponse['events'] {
  return b.reproEvents.filter((e) => e.animal.id === animalId && !e.corrected).sort((x, y) => y.authorship.eventAt.localeCompare(x.authorship.eventAt))
}

export function detalheAnimal(b: Banco, a: AnimalRec, u: UsuarioRec): AnimalDetail {
  const resumo = resumoAnimal(b, a, u)
  const cor = a.coatColorId ? b.catalogo.coatColors.find((c) => c.id === a.coatColorId) : undefined
  const mae = a.motherId ? b.animals.find((x) => x.id === a.motherId) : undefined
  const pai = a.fatherId ? b.animals.find((x) => x.id === a.fatherId) : undefined
  const faltando: { code: string; label: string }[] = []
  const campos: [string, string, boolean][] = [
    ['animal.breed', 'Raça', !!a.breedId || a.breedKind !== 'DEFINED'],
    ['animal.birthDate', 'Data de nascimento', !!a.birthDate],
    ['animal.tutor', 'Tutor', !!a.tutorId],
    ['animal.identification', 'Identificação', a.identifiers.some((i) => i.status === 'ACTIVE')],
    ['animal.coatColor', 'Cor da pelagem', !!a.coatColorId],
  ]
  for (const [code, label, ok] of campos) if (!ok) faltando.push({ code, label })
  const abertos = b.conflicts.filter((c) => c.state === 'OPEN' && c.entityId === a.id && c.field).map((c) => ({ field: c.field as string, conflictId: c.id }))
  return {
    ...resumo,
    version: a.version,
    coat: { color: cor ? { code: cor.code, label: String(cor.name) } : null, pattern: a.coatPattern, hairType: a.hairType, markingsDescription: a.markingsDescription },
    identifiers: a.identifiers,
    breedOrigins: a.breedOriginIds.map((id) => ({ id, name: String(racaLinha(b, id)?.name ?? '') })),
    mother: mae ? animalRef(b, mae) : null,
    father: pai ? animalRef(b, pai) : null,
    motherExternal: a.motherExternal,
    fatherExternal: a.fatherExternal,
    reproductiveStatus: statusReprodutivo(b, a),
    completeness: { percent: Math.round(((campos.length - faltando.length) / campos.length) * 100), missing: faltando },
    validatedBy: a.validatedById ? autorRef(b, a.validatedById) : null,
    validatedAt: a.validatedAt,
    openConflicts: abertos,
    createdAt: a.createdAt,
    updatedAt: a.updatedAt,
  }
}

// ---------------------------------------------------------------- atendimento

export const medicoesDoAtendimento = (b: Banco, encounterId: string): MeasurementDto[] =>
  b.measurements.filter((m) => m.encounterId === encounterId && !m.corrected).sort((x, y) => x.authorship.recordedAt.localeCompare(y.authorship.recordedAt))

export const anamneseDoAtendimento = (b: Banco, encounterId: string): AnamnesisDto | null =>
  b.anamneses.find((x) => x.encounterId === encounterId && !x.corrected) ?? null

export function dtoAtendimento(b: Banco, e: AtendimentoRec): EncounterDto {
  const a = b.animals.find((x) => x.id === e.animalId) as AnimalRec
  return {
    id: e.id,
    animal: animalRef(b, a),
    address: enderecoRef(b, e.addressId),
    vet: autorRef(b, e.vetId),
    reason: e.reason,
    notes: e.notes,
    status: e.status,
    startedAt: e.startedAt,
    finishedAt: e.finishedAt,
    authorship: e.authorship,
    measurements: medicoesDoAtendimento(b, e.id),
    anamnesis: anamneseDoAtendimento(b, e.id),
    alerts: b.alerts.filter((al) => al.encounterId === e.id),
    version: e.version,
    references: referenciasDoAtendimento(b, a),
  }
}

// ---------------------------------------------------------------- versões e linha do tempo

function cadeia<T extends { id: string; previousVersionId: string | null; correctionReason: string | null; authorship: { author: AuthorRef; eventAt: string; recordedAt: string; sourceDevice: string } }>(
  lista: T[],
  atual: T,
  dados: (x: T) => Record<string, unknown>,
): VersionSnapshot[] {
  const saida: VersionSnapshot[] = []
  let proxima = atual
  while (proxima.previousVersionId) {
    const x = lista.find((y) => y.id === proxima.previousVersionId)
    if (!x) break
    saida.push({
      id: x.id,
      data: dados(x),
      author: x.authorship.author,
      eventAt: x.authorship.eventAt,
      recordedAt: x.authorship.recordedAt,
      sourceDevice: x.authorship.sourceDevice as VersionSnapshot['sourceDevice'],
      correctionReason: proxima.correctionReason,
      correctedBy: proxima.authorship.author,
    })
    proxima = x
  }
  return saida
}

const dadosMedicao = (m: MeasurementDto): Record<string, unknown> => ({ type: m.type, numericValue: m.numericValue, unit: m.unit, method: m.method, details: m.details })

export function linhaDoTempo(b: Banco, animalId: string): TimelineItem[] {
  const itens: TimelineItem[] = []
  const base = (id: string, kind: TimelineItem['kind'], au: { author: AuthorRef; eventAt: string; recordedAt: string; receivedAt: string; sourceDevice: TimelineItem['sourceDevice']; recordedOffline: boolean }): TimelineItem => ({
    id,
    kind,
    eventAt: au.eventAt,
    recordedAt: au.recordedAt,
    receivedAt: au.receivedAt,
    author: au.author,
    sourceDevice: au.sourceDevice,
    recordedOffline: au.recordedOffline,
    corrected: false,
    divergentCorrection: false,
  })
  for (const e of b.encounters.filter((x) => x.animalId === animalId)) {
    const medicoes: TimelineMeasurement[] = medicoesDoAtendimento(b, e.id).map((m) => ({ ...m, previousVersions: cadeia(b.measurements, m, dadosMedicao) }))
    const anam = anamneseDoAtendimento(b, e.id)
    const it = base(e.id, 'ENCOUNTER', e.authorship)
    it.encounter = {
      id: e.id,
      reason: e.reason,
      status: e.status,
      vet: autorRef(b, e.vetId),
      measurements: medicoes,
      anamnesis: anam ? { ...anam, previousVersions: cadeia(b.anamneses, anam, (x) => ({ answers: x.answers, freeText: x.freeText })) } : null,
    }
    it.corrected = medicoes.some((m) => m.previousVersions.length > 0) || !!anam?.previousVersionId
    itens.push(it)
  }
  for (const v of b.vaccinations.filter((x) => x.animal.id === animalId && !x.corrected)) {
    const it = base(v.id, 'VACCINATION', v.authorship)
    it.vaccination = { ...v, previousVersions: cadeia(b.vaccinations, v, (x) => ({ lotNumber: x.lotNumber, manufacturer: x.manufacturer, nextDoseDueDate: x.nextDoseDueDate })) }
    it.corrected = !!v.previousVersionId
    itens.push(it)
  }
  for (const r of b.reproEvents.filter((x) => x.animal.id === animalId && !x.corrected)) {
    const it = base(r.id, 'REPRODUCTIVE_EVENT', r.authorship)
    it.reproductiveEvent = { ...r, previousVersions: cadeia(b.reproEvents, r, (x) => ({ type: x.type, note: x.note })) }
    it.corrected = !!r.previousVersionId
    itens.push(it)
  }
  for (const pl of b.plans.filter((p) => p.animalId === animalId)) {
    for (const v of pl.versions) {
      const it = base(v.id, 'FEEDING_PLAN_VERSION', v.authorship)
      it.feedingPlanVersion = v
      itens.push(it)
    }
    const itensPlano = new Map(pl.versions.flatMap((v) => v.items).map((i) => [i.id, i]))
    for (const x of b.executions.filter((e) => itensPlano.has(e.planItemId) && !e.corrected)) {
      const pi = itensPlano.get(x.planItemId)
      if (!pi) continue
      const it = base(x.id, 'FEEDING_EXECUTION', x.authorship)
      it.feedingExecution = { ...x, foodName: pi.food.name, plannedQuantity: pi.quantity, unit: pi.unit, previousVersions: [] }
      itens.push(it)
    }
  }
  const a = b.animals.find((x) => x.id === animalId)
  for (const c of a?.coatChanges ?? []) {
    const it = base(c.id, 'COAT_CHANGE', c.authorship)
    it.coatChange = c
    itens.push(it)
  }
  return itens.sort((x, y) => y.eventAt.localeCompare(x.eventAt))
}

// ---------------------------------------------------------------- séries

export function serieDoAnimal(b: Banco, a: AnimalRec, tipo: TipoSerie, de?: string, ate?: string): SeriesResponse {
  const unidade = tipo === 'WEIGHT' ? 'kg' : tipo === 'TEMPERATURE' ? 'degC' : 'score'
  const todos = b.measurements
    .filter((m) => m.animalId === a.id && m.type === tipo && m.numericValue !== null && !m.corrected)
    .filter((m) => (!de || m.authorship.eventAt.slice(0, 10) >= de) && (!ate || m.authorship.eventAt.slice(0, 10) <= ate))
    .sort((x, y) => x.authorship.eventAt.localeCompare(y.authorship.eventAt))
  const pontos: PontoSerie[] = todos.map((m) => ({
    measurementId: m.id,
    eventAt: m.authorship.eventAt,
    ageDays: idadeEmDias(a.birthDate, new Date(m.authorship.eventAt)),
    value: m.numericValue as number,
    method: m.method,
    corrected: !!m.previousVersionId,
  }))
  const ultimo = todos[todos.length - 1]
  const ref = tipo === 'WEIGHT' ? faixaDeReferencia(b, a, 'WEIGHT', null, grupoEtario(b, a)) : tipo === 'TEMPERATURE' ? faixaDeReferencia(b, a, 'TEMPERATURE', especieLinha(b, a.speciesId)?.code === 'BIRD' ? 'CLOACAL' : 'RECTAL', 'ADULT') : faixaDeReferencia(b, a, 'BCS', null, 'ADULT')
  return {
    type: tipo,
    unit: unidade,
    current: ultimo ? { value: ultimo.numericValue as number, eventAt: ultimo.authorship.eventAt, referenceStatus: ultimo.referenceStatus } : null,
    points: pontos,
    referenceBand: ref ? [{ fromAgeDays: null, toAgeDays: null, min: ref.min, max: ref.max, basis: tipo === 'WEIGHT' ? 'BREED' : tipo === 'BCS' ? 'BCS_SCALE' : 'SPECIES', validated: ref.validated }] : [],
  }
}

// ---------------------------------------------------------------- plano alimentar

export function dtoPlano(b: Banco, p: PlanoRec): FeedingPlanDto {
  const a = b.animals.find((x) => x.id === p.animalId) as AnimalRec
  const atual = p.versions[p.versions.length - 1]
  return {
    id: p.id,
    animal: animalRef(b, a),
    status: p.status,
    currentVersion: atual,
    versions: p.versions.map((v) => ({ id: v.id, versionNumber: v.versionNumber, validFrom: v.validFrom, effectiveValidTo: v.effectiveValidTo })),
  }
}

export const autorDe = (b: Banco, id: string | null | undefined): AuthorRef => autorRef(b, usuarioPorId(b, id)?.id ?? null)
export const agoraIso = (): string => iso(new Date())
