/** Rotas do portal (`/web/v1`): painel, agenda, alertas, conflitos de sincronização, relatórios e exportação. */
import type { ExpectedBirthItem, PendingExecutionItem, VaccineAgendaItem, AdherenceResponse } from '@/types/agenda'
import type { AlertDto } from '@/types/alertaDto'
import type { PersonalDataExport } from '@/types/admin'
import type { DashboardTodayResponse } from '@/types/painel'
import type { ParametrosRelatorio, ReportSummaryResponse, TipoExportacao } from '@/types/relatorios'
import type { SyncConflictResolveRequest } from '@/types/conflito'
import type { AnimalRec, Banco } from './banco'
import {
  type Ctx,
  Res,
  aud,
  animalDoEscopo,
  enderecosVisiveis,
  empresasVisiveis,
  exigir,
  rota,
} from './contexto'
import { animalVisivel, serieDoAnimal, statusReprodutivo } from './derivados'
import { ocorrenciasDoPlano } from './registros'
import { animalRef, autorRef, enderecoRef, especieLinha } from './refs'
import { leituraCatalogo } from './rotasWeb'
import { ProblemaDemo, arredondar, campoObrigatorio, dataLocal, diasEntre, invalido, iso, naoEncontrado, paginar, proibido, somarDias } from './util'

const W = (metodo: string, caminho: string, h: (c: Ctx) => unknown) => rota('web', metodo, caminho, h)

// ---------------------------------------------------------------- conjuntos de animais

function animaisDoEscopo(c: Ctx, filtros: { addressId?: string; speciesId?: string; ativos?: boolean } = {}): AnimalRec[] {
  return c.b.animals.filter(
    (a) =>
      animalVisivel(c.b, c.u, a) &&
      (filtros.ativos === false || a.status === 'ACTIVE') &&
      (!filtros.addressId || a.addressId === filtros.addressId) &&
      (!filtros.speciesId || a.speciesId === filtros.speciesId),
  )
}

// ---------------------------------------------------------------- agendas (V4, Q3, F7, F8)

export function agendaVacinas(c: Ctx, animais: AnimalRec[], horizonte = 30): VaccineAgendaItem[] {
  const { b } = c
  const hoje = dataLocal(c.agora)
  const ids = new Set(animais.map((a) => a.id))
  const ultima = new Map<string, (typeof b.vaccinations)[number]>()
  for (const v of b.vaccinations) {
    if (v.corrected || !ids.has(v.animal.id)) continue
    const chave = `${v.animal.id}|${v.vaccine.id}`
    const atual = ultima.get(chave)
    if (!atual || v.authorship.eventAt > atual.authorship.eventAt) ultima.set(chave, v)
  }
  const itens: VaccineAgendaItem[] = []
  for (const v of ultima.values()) {
    if (!v.nextDoseDueDate) continue
    const a = b.animals.find((x) => x.id === v.animal.id)
    if (!a) continue
    const vacina = b.catalogo.vaccines.find((x) => x.id === v.vaccine.id)
    const doses = ((vacina?.doses as { doseNumber: number; label: string }[]) ?? []).slice()
    const proxima = doses.find((d) => d.doseNumber === (v.doseNumber ?? 0) + 1)
    const due = v.nextDoseDueDate.slice(0, 10)
    const dias = diasEntre(new Date(`${hoje}T12:00:00`), new Date(`${due}T12:00:00`))
    const status: VaccineAgendaItem['status'] = dias < 0 ? 'OVERDUE' : dias <= horizonte ? 'DUE_SOON' : 'SCHEDULED'
    itens.push({
      animal: animalRef(b, a),
      address: enderecoRef(b, a.addressId),
      vaccine: { id: v.vaccine.id, name: v.vaccine.name },
      doseLabel: proxima?.label ?? 'Reforço',
      dueDate: due,
      status,
      daysOverdue: dias < 0 ? -dias : null,
      daysUntil: dias >= 0 ? dias : null,
      lastVaccinationId: v.id,
    })
  }
  return itens.sort((x, y) => x.dueDate.localeCompare(y.dueDate))
}

export function nascimentosEsperados(c: Ctx, animais: AnimalRec[], horizonte = 60): ExpectedBirthItem[] {
  const limite = dataLocal(somarDias(c.agora, horizonte))
  const itens: ExpectedBirthItem[] = []
  for (const a of animais) {
    const s = statusReprodutivo(c.b, a)
    if (!s || (s.status !== 'BRED' && s.status !== 'PREGNANT') || !s.expectedBirthDate || !s.sinceEventId) continue
    if (s.expectedBirthDate.slice(0, 10) > limite) continue
    itens.push({
      animal: animalRef(c.b, a),
      address: enderecoRef(c.b, a.addressId),
      expectedBirthDate: s.expectedBirthDate.slice(0, 10),
      gestationDay: s.gestationDay ?? 0,
      gestationLengthDays: s.gestationLengthDays ?? 0,
      status: s.status,
      sourceEventId: s.sinceEventId,
    })
  }
  return itens.sort((x, y) => x.expectedBirthDate.localeCompare(y.expectedBirthDate))
}

function planosAtivos(b: Banco, animais: AnimalRec[]): { a: AnimalRec; plano: Banco['plans'][number] }[] {
  const ids = new Set(animais.map((a) => a.id))
  return b.plans.filter((p) => p.status === 'ACTIVE' && ids.has(p.animalId)).map((plano) => ({ a: b.animals.find((x) => x.id === plano.animalId) as AnimalRec, plano }))
}

export function pendentesAlimentares(c: Ctx, animais: AnimalRec[], de: string, ate: string): PendingExecutionItem[] {
  const itens: PendingExecutionItem[] = []
  for (const { a, plano } of planosAtivos(c.b, animais)) {
    for (const o of ocorrenciasDoPlano(c.b, plano, de, ate, c.agora)) {
      if (o.state !== 'PENDING' && o.state !== 'LATE') continue
      itens.push({ animal: animalRef(c.b, a), food: o.food, scheduledAt: o.scheduledAt, state: o.state, lateMinutes: o.lateMinutes, planItemId: o.planItemId })
    }
  }
  return itens.sort((x, y) => x.scheduledAt.localeCompare(y.scheduledAt))
}

export function aderencia(c: Ctx, animais: AnimalRec[], de: string, ate: string, porAnimal: boolean): AdherenceResponse {
  const total = { expected: 0, done: 0, partial: 0, notDone: 0, missing: 0 }
  const lista: NonNullable<AdherenceResponse['byAnimal']> = []
  for (const { a, plano } of planosAtivos(c.b, animais)) {
    const mine = { expected: 0, executed: 0 }
    for (const o of ocorrenciasDoPlano(c.b, plano, de, ate, c.agora)) {
      if (o.state === 'PENDING') continue
      total.expected++
      mine.expected++
      if (o.state === 'DONE') total.done++
      else if (o.state === 'PARTIAL') total.partial++
      else if (o.state === 'NOT_DONE') total.notDone++
      else total.missing++
      if (o.state === 'DONE' || o.state === 'PARTIAL') mine.executed++
    }
    if (mine.expected) lista.push({ animal: animalRef(c.b, a), expected: mine.expected, executed: mine.executed, adherencePercent: arredondar((100 * mine.executed) / mine.expected, 0) })
  }
  const pct = total.expected ? arredondar((100 * (total.done + total.partial)) / total.expected, 0) : 0
  return { from: de, to: ate, ...total, adherencePercent: pct, ...(porAnimal ? { byAnimal: lista.sort((x, y) => x.adherencePercent - y.adherencePercent) } : {}) }
}

// ---------------------------------------------------------------- alertas

const ATIVOS: AlertDto['state'][] = ['OPEN', 'ACKNOWLEDGED']
const PESO: Record<string, number> = { CRITICAL: 3, WARNING: 2, INFO: 1 }

function alertaDoEscopo(c: Ctx, id: string): AlertDto {
  const al = c.b.alerts.find((x) => x.id === id)
  if (!al || !enderecosVisiveis(c.b, c.u).includes(al.address.id)) throw naoEncontrado()
  return al
}

function conferirVersao(al: AlertDto, corpo: any): void {
  if (typeof corpo?.baseVersion === 'number' && corpo.baseVersion !== al.version) {
    throw new ProblemaDemo(409, 'version-conflict', 'Conflito de versão', 'O alerta foi alterado por outra pessoa. Atualize a página e tente de novo.')
  }
}

function fecharSePossivel(al: AlertDto): void {
  if (al.state === 'RESOLVED' || al.state === 'DISMISSED') throw new ProblemaDemo(409, 'alert-already-closed', 'Alerta encerrado', 'Este alerta já foi encerrado.')
}

// ---------------------------------------------------------------- conflitos

function enderecoDoConflito(b: Banco, cf: Banco['conflicts'][number]): string | null {
  if (cf.entity === 'animal') return b.animals.find((a) => a.id === cf.entityId)?.addressId ?? null
  if (cf.entity === 'measurement') {
    const m = b.measurements.find((x) => x.id === cf.entityId)
    return m ? (b.animals.find((a) => a.id === m.animalId)?.addressId ?? null) : null
  }
  return null
}

function conflitoDoEscopo(c: Ctx, id: string): Banco['conflicts'][number] {
  exigir(c.u, 'ADMIN', 'VET')
  const cf = c.b.conflicts.find((x) => x.id === id)
  if (!cf) throw naoEncontrado()
  const end = enderecoDoConflito(c.b, cf)
  if (end && !enderecosVisiveis(c.b, c.u).includes(end)) throw naoEncontrado()
  return cf
}

// ---------------------------------------------------------------- relatórios

function csv(linhas: (string | number | null | undefined)[][]): string {
  const cel = (v: string | number | null | undefined): string => {
    const s = v === null || v === undefined ? '' : String(v)
    return /[",\n;]/.test(s) ? `"${s.replace(/"/g, '""')}"` : s
  }
  return `﻿${linhas.map((l) => l.map(cel).join(',')).join('\r\n')}\r\n`
}

function conjuntoDoRelatorio(c: Ctx, p: { scope: string; id: string; speciesId?: string }): { rotulo: string; animais: AnimalRec[]; enderecos: string[] } {
  const { b, u } = c
  if (p.scope === 'ANIMAL') {
    const a = animalDoEscopo(b, u, p.id)
    return { rotulo: a.name, animais: [a], enderecos: [a.addressId] }
  }
  exigir(u, 'ADMIN', 'VET', 'OBSERVER')
  const visiveis = enderecosVisiveis(b, u)
  if (p.scope === 'ADDRESS') {
    const e = b.addresses.find((x) => x.id === p.id)
    if (!e || !visiveis.includes(e.id)) throw naoEncontrado()
    return { rotulo: e.name, animais: animaisDoEscopo(c, { addressId: e.id, speciesId: p.speciesId, ativos: false }), enderecos: [e.id] }
  }
  if (p.scope === 'COMPANY') {
    const e = b.companies.find((x) => x.id === p.id)
    if (!e || !empresasVisiveis(b, u).includes(e.id)) throw naoEncontrado()
    const ends = b.addresses.filter((x) => x.companyId === e.id && visiveis.includes(x.id)).map((x) => x.id)
    return { rotulo: e.tradeName ?? e.legalName, animais: animaisDoEscopo(c, { speciesId: p.speciesId, ativos: false }).filter((a) => ends.includes(a.addressId)), enderecos: ends }
  }
  throw invalido([{ field: 'scope', code: 'INVALID_VALUE', message: 'Escopo inválido.' }])
}

const noIntervalo = (dia: string, de: string, ate: string): boolean => dia.slice(0, 10) >= de && dia.slice(0, 10) <= ate

function resumoRelatorio(c: Ctx, p: ParametrosRelatorio): ReportSummaryResponse {
  const { b } = c
  const { rotulo, animais, enderecos } = conjuntoDoRelatorio(c, p)
  const ids = new Set(animais.map((a) => a.id))
  const porEspecie = new Map<string, { speciesCode: string; namePlural: string; count: number }>()
  for (const a of animais) {
    const e = especieLinha(b, a.speciesId)
    const x = porEspecie.get(a.speciesId) ?? { speciesCode: e?.code ?? '', namePlural: String(e?.namePlural ?? e?.name ?? ''), count: 0 }
    x.count++
    porEspecie.set(a.speciesId, x)
  }
  const encontros = b.encounters.filter((e) => ids.has(e.animalId) && noIntervalo(e.startedAt, p.from, p.to))
  const porVet = new Map<string, number>()
  for (const e of encontros) porVet.set(e.vetId, (porVet.get(e.vetId) ?? 0) + 1)
  const medicoes = b.measurements.filter((m) => ids.has(m.animalId) && !m.corrected && m.numericValue !== null && noIntervalo(m.authorship.eventAt, p.from, p.to))
  const porTipo = new Map<string, typeof medicoes>()
  for (const m of medicoes) porTipo.set(m.type, [...(porTipo.get(m.type) ?? []), m])
  const alertas = b.alerts.filter((al) => noIntervalo(al.triggeredAt, p.from, p.to) && (al.animal ? ids.has(al.animal.id) : p.scope !== 'ANIMAL' && enderecos.includes(al.address.id)))
  const porRegra = new Map<string, { count: number; dismissed: number }>()
  const porEstado: Record<string, number> = {}
  const porSeveridade = { CRITICAL: 0, WARNING: 0, INFO: 0 }
  for (const al of alertas) {
    const r = porRegra.get(al.ruleCode) ?? { count: 0, dismissed: 0 }
    r.count++
    if (al.state === 'DISMISSED') r.dismissed++
    porRegra.set(al.ruleCode, r)
    porEstado[al.state] = (porEstado[al.state] ?? 0) + 1
    porSeveridade[al.severity]++
  }
  const nascimentos = b.reproEvents.filter((e) => ids.has(e.animal.id) && !e.corrected && e.type === 'BIRTH' && noIntervalo(e.authorship.eventAt, p.from, p.to))
  const avaliacoes = b.assessments.filter((x) => !x.corrected && enderecos.includes(x.address.id) && noIntervalo(x.authorship.eventAt, p.from, p.to))
  const ader = aderencia(c, animais, p.from, p.to < dataLocal(c.agora) ? p.to : dataLocal(c.agora), false)
  const resumo: ReportSummaryResponse = {
    scope: p.scope,
    id: p.id,
    label: rotulo,
    from: p.from,
    to: p.to,
    animals: { total: animais.length, bySpecies: [...porEspecie.values()].sort((x, y) => y.count - x.count) },
    encounters: { total: encontros.length, byVet: [...porVet.entries()].map(([id, count]) => ({ vet: autorRef(b, id), count })).sort((x, y) => y.count - x.count) },
    measurements: [...porTipo.entries()].map(([type, ms]) => {
      const valores = ms.map((m) => m.numericValue as number)
      return {
        type,
        count: ms.length,
        outOfRange: ms.filter((m) => m.referenceStatus === 'BELOW' || m.referenceStatus === 'ABOVE').length,
        mean: arredondar(valores.reduce((s, v) => s + v, 0) / valores.length, 3),
        min: Math.min(...valores),
        max: Math.max(...valores),
        unit: ms[0].unit,
      }
    }),
    alerts: { total: alertas.length, bySeverity: porSeveridade, byState: porEstado, byRule: [...porRegra.entries()].map(([ruleCode, v]) => ({ ruleCode, count: v.count, dismissed: v.dismissed })).sort((x, y) => y.count - x.count) },
    vaccinations: {
      applied: b.vaccinations.filter((v) => !v.corrected && ids.has(v.animal.id) && noIntervalo(v.authorship.eventAt, p.from, p.to)).length,
      overdueAtEnd: agendaVacinas(c, animais.filter((a) => a.status === 'ACTIVE')).filter((i) => i.status === 'OVERDUE').length,
    },
    reproduction: {
      births: nascimentos.length,
      offspringAlive: nascimentos.reduce((s, e) => s + (e.offspringAlive ?? 0), 0),
      pregnanciesActiveAtEnd: animais.filter((a) => statusReprodutivo(b, a)?.status === 'PREGNANT').length,
    },
    feeding: { adherencePercent: ader.expected ? ader.adherencePercent : null },
    environment: p.scope === 'ANIMAL' ? null : { assessments: avaliacoes.length, lastAssessmentAt: avaliacoes.map((x) => x.authorship.eventAt).sort().pop() ?? null },
  }
  if (p.scope === 'ANIMAL') {
    const s = serieDoAnimal(b, animais[0], 'WEIGHT', p.from, p.to)
    resumo.weightSeries = { type: s.type, unit: s.unit, current: s.current, points: s.points }
  }
  return resumo
}

function exportarCsv(c: Ctx, kind: TipoExportacao, de: string, ate: string, addressId?: string, animalId?: string): string {
  const { b } = c
  const animais = animaisDoEscopo(c, { addressId, ativos: false }).filter((a) => !animalId || a.id === animalId)
  const ids = new Set(animais.map((a) => a.id))
  const nome = (id: string): string => b.animals.find((a) => a.id === id)?.name ?? ''
  const autor = (a: { author: { name: string | null } }): string => a.author.name ?? ''
  switch (kind) {
    case 'MEASUREMENTS':
      return csv([
        ['id', 'animal', 'tipo', 'valor', 'unidade', 'via_metodo', 'situacao_referencia', 'data_evento', 'autor', 'corrigida'],
        ...b.measurements.filter((m) => ids.has(m.animalId) && noIntervalo(m.authorship.eventAt, de, ate)).map((m) => [m.id, nome(m.animalId), m.type, m.numericValue, m.unit, m.method, m.referenceStatus, m.authorship.eventAt, autor(m.authorship), m.corrected ? 'sim' : 'não']),
      ])
    case 'VACCINATIONS':
      return csv([
        ['id', 'animal', 'vacina', 'dose', 'lote', 'validade_lote', 'data_evento', 'proxima_dose', 'autor', 'corrigida'],
        ...b.vaccinations.filter((v) => ids.has(v.animal.id) && noIntervalo(v.authorship.eventAt, de, ate)).map((v) => [v.id, v.animal.name, v.vaccine.name, v.doseLabel, v.lotNumber, v.lotExpiryDate, v.authorship.eventAt, v.nextDoseDueDate, autor(v.authorship), v.corrected ? 'sim' : 'não']),
      ])
    case 'REPRODUCTIVE_EVENTS':
      return csv([
        ['id', 'animal', 'tipo', 'data_evento', 'filhotes_vivos', 'observacao', 'autor', 'corrigido'],
        ...b.reproEvents.filter((e) => ids.has(e.animal.id) && noIntervalo(e.authorship.eventAt, de, ate)).map((e) => [e.id, e.animal.name, e.type, e.authorship.eventAt, e.offspringAlive, e.note, autor(e.authorship), e.corrected ? 'sim' : 'não']),
      ])
    case 'FEEDING_EXECUTIONS': {
      const itens = new Map(b.plans.flatMap((p) => p.versions.flatMap((v) => v.items.map((i) => [i.id, { animalId: p.animalId, alimento: i.food.name }] as const))))
      return csv([
        ['id', 'animal', 'alimento', 'horario_previsto', 'situacao', 'quantidade', 'motivo', 'autor', 'corrigida'],
        ...b.executions.filter((e) => ids.has(itens.get(e.planItemId)?.animalId ?? '') && noIntervalo(e.scheduledAt, de, ate)).map((e) => [e.id, nome(itens.get(e.planItemId)?.animalId ?? ''), itens.get(e.planItemId)?.alimento, e.scheduledAt, e.status, e.actualQuantity, e.notDoneReason, autor(e.authorship), e.corrected ? 'sim' : 'não']),
      ])
    }
    default:
      return csv([
        ['id', 'regra', 'severidade', 'situacao', 'animal', 'resumo', 'disparado_em'],
        ...b.alerts.filter((al) => al.animal && ids.has(al.animal.id) && noIntervalo(al.triggeredAt, de, ate)).map((al) => [al.id, al.ruleCode, al.severity, al.state, al.animal?.name, al.summary, al.triggeredAt]),
      ])
  }
}

/** Dados pessoais do titular (P1, P3): tutor, animais e registros. */
export function dadosPessoais(b: Banco, tutorId: string, agora: Date): PersonalDataExport {
  const t = b.tutors.find((x) => x.id === tutorId)
  if (!t) throw naoEncontrado()
  const animais = b.animals.filter((a) => a.tutorId === t.id)
  return {
    generatedAt: iso(agora),
    tutor: { id: t.id, name: t.name, phone: t.phone, email: t.email, createdAt: `${b.geradoEm}T08:00:00Z` },
    animals: animais.map((a) => ({
      id: a.id,
      name: a.name,
      species: especieLinha(b, a.speciesId)?.name ?? null,
      sex: a.sex,
      birthDate: a.birthDate,
      identifiers: a.identifiers,
      measurements: b.measurements.filter((m) => m.animalId === a.id && !m.corrected).map((m) => ({ type: m.type, value: m.numericValue, unit: m.unit, eventAt: m.authorship.eventAt })),
      vaccinations: b.vaccinations.filter((v) => v.animal.id === a.id && !v.corrected).map((v) => ({ vaccine: v.vaccine.name, dose: v.doseLabel, lot: v.lotNumber, eventAt: v.authorship.eventAt })),
    })),
  }
}

// ---------------------------------------------------------------- rotas

export const rotasPainel = [
  // ----- painel (B1)
  W('GET', '/dashboard/today', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const { b, q } = c
    const endereco = q.texto('addressId')
    const especie = q.texto('speciesId')
    const animais = animaisDoEscopo(c, { addressId: endereco, speciesId: especie })
    const ids = new Set(animais.map((a) => a.id))
    const visiveis = new Set(enderecosVisiveis(b, c.u))
    const hoje = dataLocal(c.agora)
    const semana = dataLocal(somarDias(c.agora, -6))
    const porEspecie = new Map<string, number>()
    for (const a of animais) porEspecie.set(a.speciesId, (porEspecie.get(a.speciesId) ?? 0) + 1)
    const encontros = b.encounters.filter((e) => visiveis.has(e.addressId) && (!endereco || e.addressId === endereco) && ids.has(e.animalId))
    const ativos = b.alerts.filter((al) => ATIVOS.includes(al.state) && visiveis.has(al.address.id) && (!endereco || al.address.id === endereco) && (al.animal ? ids.has(al.animal.id) : !especie))
    const pendentes = pendentesAlimentares(c, animais, hoje, hoje)
    const ader = aderencia(c, animais, semana, hoje, false)
    const resposta: DashboardTodayResponse = {
      date: hoje,
      lastSyncAt: iso(new Date(c.agora.getTime() - 18 * 60_000)),
      animals: {
        activeTotal: animais.length,
        bySpecies: [...porEspecie.entries()]
          .map(([speciesId, count]) => {
            const e = especieLinha(b, speciesId)
            return { speciesId, speciesCode: e?.code ?? '', namePlural: String(e?.namePlural ?? e?.name ?? ''), count }
          })
          .sort((x, y) => y.count - x.count),
      },
      encounters: { week: encontros.filter((e) => e.startedAt.slice(0, 10) >= semana).length, today: encontros.filter((e) => e.startedAt.slice(0, 10) === hoje).length },
      alerts: {
        activeTotal: ativos.length,
        critical: ativos.filter((x) => x.severity === 'CRITICAL').length,
        warning: ativos.filter((x) => x.severity === 'WARNING').length,
        info: ativos.filter((x) => x.severity === 'INFO').length,
      },
      syncConflicts: { open: c.u.profile === 'OBSERVER' ? 0 : b.conflicts.filter((x) => x.state === 'OPEN').length },
      sanitaryAgenda: agendaVacinas(c, animais).filter((i) => i.status !== 'SCHEDULED').slice(0, 8),
      expectedBirths: nascimentosEsperados(c, animais).slice(0, 5),
      feeding: { adherence7dPercent: ader.expected ? ader.adherencePercent : null, pendingTodayCount: pendentes.length, pendingToday: pendentes.slice(0, 8) },
    }
    return resposta
  }),

  // ----- agenda (V4, Q3, F7, F8)
  W('GET', '/vaccinations/agenda', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const animais = animaisDoEscopo(c, { addressId: c.q.texto('addressId'), speciesId: c.q.texto('speciesId') })
    const status = c.q.texto('status')
    const itens = agendaVacinas(c, animais, c.q.numero('horizonDays') ?? 30).filter((i) => !status || i.status === status)
    return paginar(itens, c.q)
  }),
  W('GET', '/reproductive-events/expected-births', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const animais = animaisDoEscopo(c, { addressId: c.q.texto('addressId'), speciesId: c.q.texto('speciesId') })
    return paginar(nascimentosEsperados(c, animais, c.q.numero('horizonDays') ?? 60), c.q)
  }),
  W('GET', '/feeding-executions/pending', (c) => {
    const animais = animaisDoEscopo(c, { addressId: c.q.texto('addressId'), speciesId: c.q.texto('speciesId') })
    const hoje = dataLocal(c.agora)
    const de = c.q.texto('from') ?? hoje
    let ate = c.q.texto('to') ?? de
    if (diasEntre(new Date(`${de}T12:00:00`), new Date(`${ate}T12:00:00`)) > 6) ate = dataLocal(somarDias(new Date(`${de}T12:00:00`), 6))
    return paginar(pendentesAlimentares(c, animais, de, ate), c.q)
  }),
  W('GET', '/feeding/adherence', (c) => {
    const hoje = dataLocal(c.agora)
    const de = c.q.texto('from') ?? dataLocal(somarDias(c.agora, -6))
    const ate = c.q.texto('to') ?? hoje
    const animalId = c.q.texto('animalId')
    if (animalId) animalDoEscopo(c.b, c.u, animalId)
    const animais = animaisDoEscopo(c, { addressId: c.q.texto('addressId') }).filter((a) => !animalId || a.id === animalId)
    return aderencia(c, animais, de, ate, !animalId)
  }),

  // ----- alertas (L2 a L6)
  W('GET', '/alerts', (c) => {
    const animalId = c.q.texto('animalId')
    if (animalId) animalDoEscopo(c.b, c.u, animalId)
    else exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const visiveis = enderecosVisiveis(c.b, c.u)
    const aba = c.q.texto('tab') ?? 'ACTIVE'
    const endereco = c.q.texto('addressId')
    const especie = c.q.texto('speciesId')
    const codigoEspecie = especie ? c.b.catalogo.species.find((s) => s.id === especie)?.code : undefined
    const severidade = c.q.texto('severity')
    let itens = c.b.alerts.filter((al) => visiveis.includes(al.address.id))
    itens = itens.filter((al) => (aba === 'ACTIVE' ? ATIVOS.includes(al.state) : aba === 'DISMISSED' ? al.state === 'DISMISSED' : al.state === 'RESOLVED'))
    if (animalId) itens = itens.filter((al) => al.animal?.id === animalId)
    if (endereco) itens = itens.filter((al) => al.address.id === endereco)
    if (codigoEspecie) itens = itens.filter((al) => al.animal?.speciesCode === codigoEspecie)
    if (severidade) itens = itens.filter((al) => al.severity === severidade)
    itens = [...itens].sort((x, y) => (aba === 'ACTIVE' ? PESO[y.severity] - PESO[x.severity] : 0) || y.triggeredAt.localeCompare(x.triggeredAt))
    return paginar(itens, c.q)
  }),
  W('GET', '/alerts/:id', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    return alertaDoEscopo(c, c.p[0])
  }),
  W('POST', '/alerts/:id/acknowledge', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const al = alertaDoEscopo(c, c.p[0])
    conferirVersao(al, c.corpo)
    fecharSePossivel(al)
    if (al.state === 'OPEN') {
      al.state = 'ACKNOWLEDGED'
      al.acknowledged = { by: autorRef(c.b, c.u.id), at: iso(c.agora) }
      al.version++
      aud(c, 'STATE_CHANGE', 'alert', al.id, al.address.id, { state: 'ACKNOWLEDGED' })
    }
    return al
  }),
  W('POST', '/alerts/:id/resolve', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const al = alertaDoEscopo(c, c.p[0])
    conferirVersao(al, c.corpo)
    fecharSePossivel(al)
    al.state = 'RESOLVED'
    al.resolved = { by: autorRef(c.b, c.u.id), at: iso(c.agora), note: c.corpo?.note?.trim() || null }
    al.version++
    aud(c, 'STATE_CHANGE', 'alert', al.id, al.address.id, { state: 'RESOLVED' })
    return al
  }),
  W('POST', '/alerts/:id/dismiss', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const al = alertaDoEscopo(c, c.p[0])
    conferirVersao(al, c.corpo)
    fecharSePossivel(al)
    const motivo = leituraCatalogo().dismissReasons.find((r) => r.code === c.corpo?.reasonCode)
    if (!motivo) throw invalido([{ field: 'reasonCode', code: 'INVALID_VALUE', message: 'Motivo de descarte inválido.' }])
    const nota = typeof c.corpo.note === 'string' ? c.corpo.note.trim() : ''
    if (motivo.requiresNote && !nota) throw invalido([{ field: 'note', code: 'REQUIRED', message: 'Descreva o motivo do descarte.' }])
    al.state = 'DISMISSED'
    al.dismissed = { by: autorRef(c.b, c.u.id), at: iso(c.agora), reason: { code: motivo.code, label: String(motivo.label) }, note: nota || null }
    al.version++
    aud(c, 'STATE_CHANGE', 'alert', al.id, al.address.id, { state: 'DISMISSED', motivo: motivo.code })
    return al
  }),

  // ----- conflitos de sincronização (S1 a S3)
  W('GET', '/sync-conflicts', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const visiveis = enderecosVisiveis(c.b, c.u)
    const estado = c.q.texto('state') ?? 'OPEN'
    const entidade = c.q.texto('entity')
    const endereco = c.q.texto('addressId')
    const origem = c.q.texto('sourceDevice')
    const itens = c.b.conflicts
      .filter((cf) => cf.state === estado && (!entidade || cf.entity === entidade) && (!origem || cf.sourceDevice === origem))
      .filter((cf) => {
        const e = enderecoDoConflito(c.b, cf)
        return (!e || visiveis.includes(e)) && (!endereco || e === endereco)
      })
      .sort((x, y) => y.detectedAt.localeCompare(x.detectedAt))
    return paginar(itens, c.q)
  }),
  W('GET', '/sync-conflicts/:id', (c) => conflitoDoEscopo(c, c.p[0])),
  W('POST', '/sync-conflicts/:id/resolve', (c) => {
    const cf = conflitoDoEscopo(c, c.p[0])
    const corpo = c.corpo as SyncConflictResolveRequest
    if (cf.state !== 'OPEN') throw new ProblemaDemo(422, 'conflict-already-resolved', 'Conflito já resolvido', 'Este conflito já foi resolvido.')
    if (!['KEEP_SERVER', 'USE_CLIENT', 'CUSTOM', 'CHOOSE_VERSION'].includes(corpo.resolution)) throw invalido([campoObrigatorio('resolution')])
    let valor: unknown = cf.currentValue
    if (cf.kind === 'DIVERGENT_CORRECTION') {
      const versoes = cf.competingVersions ?? []
      const escolhida = versoes.find((v) => v.id === corpo.chosenVersionId) ?? versoes[0]
      if (!escolhida) throw invalido([campoObrigatorio('chosenVersionId')])
      valor = escolhida.data
      for (const v of versoes) {
        const m = c.b.measurements.find((x) => x.id === v.id)
        if (!m) continue
        m.divergentCorrection = false
        m.corrected = v.id !== escolhida.id
      }
      const pai = c.b.measurements.find((x) => x.id === cf.entityId)
      if (pai) pai.divergentCorrection = false
    } else {
      valor = corpo.resolution === 'USE_CLIENT' ? cf.clientValue : corpo.resolution === 'CUSTOM' ? corpo.customValue : cf.serverValue
      if (cf.entity === 'animal' && cf.field && corpo.resolution !== 'KEEP_SERVER') {
        const a = c.b.animals.find((x) => x.id === cf.entityId)
        if (a && cf.field in a && !['id', 'version'].includes(cf.field)) {
          ;(a as unknown as Record<string, unknown>)[cf.field] = valor
          a.version++
          a.updatedAt = iso(c.agora)
        }
      }
    }
    cf.state = 'RESOLVED'
    cf.resolution = corpo.resolution
    cf.resolvedValue = valor
    cf.resolvedBy = autorRef(c.b, c.u.id)
    cf.resolvedAt = iso(c.agora)
    aud(c, 'CONFLICT_RESOLVE', 'sync_conflict', cf.id, enderecoDoConflito(c.b, cf), { resolucao: corpo.resolution })
    return cf
  }),

  // ----- relatórios (G1, G2)
  W('GET', '/reports/summary', (c) => {
    const p: ParametrosRelatorio = {
      scope: (c.q.texto('scope') ?? 'ADDRESS') as ParametrosRelatorio['scope'],
      id: c.q.texto('id') ?? '',
      from: c.q.texto('from') ?? dataLocal(somarDias(c.agora, -90)),
      to: c.q.texto('to') ?? dataLocal(c.agora),
      speciesId: c.q.texto('speciesId'),
    }
    if (!p.id) throw invalido([campoObrigatorio('id')])
    return resumoRelatorio(c, p)
  }),
  W('GET', '/exports/clinical-records', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'TUTOR')
    const kind = (c.q.texto('kind') ?? 'MEASUREMENTS') as TipoExportacao
    const de = c.q.texto('from') ?? dataLocal(somarDias(c.agora, -90))
    const ate = c.q.texto('to') ?? dataLocal(c.agora)
    const corpo = exportarCsv(c, kind, de, ate, c.q.texto('addressId'), c.q.texto('animalId'))
    aud(c, 'EXPORT', 'animal', null, null, { tipo: kind })
    return new Res(200, corpo, 'text/csv; charset=utf-8', { 'Content-Disposition': `attachment; filename="petlives-${kind.toLowerCase()}.csv"` })
  }),

  // ----- LGPD do próprio tutor (P3)
  W('GET', '/me/personal-data', (c) => {
    exigir(c.u, 'TUTOR')
    if (!c.u.tutorId) throw proibido()
    aud(c, 'EXPORT', 'tutor', c.u.tutorId)
    return dadosPessoais(c.b, c.u.tutorId, c.agora)
  }),
]
