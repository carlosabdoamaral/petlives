/** Registros clínicos de vacinação, reprodução e plano alimentar (criação e cálculos derivados). */
import type { AnimalCreateRequest } from '@/types/animal'
import type { FeedingExecutionDto, FeedingOccurrence, FeedingPlanVersionDto, FeedingPlanVersionInput, EstadoOcorrencia } from '@/types/planoAlimentar'
import type { ReproductiveEventCreateRequest, ReproductiveEventDto } from '@/types/reproducao'
import type { VaccinationCreateRequest, VaccinationDto } from '@/types/vacinas'
import type { SourceDevice } from '@/types/api'
import type { AnimalRec, Banco, PlanoRec } from './banco'
import { gestacaoDaEspecie } from './derivados'
import { animalRef, autoria, autorRef, especieLinha, type Linha } from './refs'
import { ProblemaDemo, dataLocal, dataPura, iso, somarDias } from './util'

// ---------------------------------------------------------------- vacinação

export interface PedidoVacina extends VaccinationCreateRequest {
  userId: string | null
  animal: AnimalRec
  agora: Date
  novoId: () => string
  origem?: SourceDevice
  anterior?: VaccinationDto
  motivo?: string
}

export function registrarVacinacao(b: Banco, p: PedidoVacina): VaccinationDto {
  const vacina = b.catalogo.vaccines.find((v) => v.id === p.vaccineId) as Linha | undefined
  if (!vacina) throw new ProblemaDemo(404, 'not-found', 'Não encontrado', 'Vacina não encontrada.')
  const aplicacao = new Date(p.eventAt)
  if (p.lotExpiryDate && dataPura(p.lotExpiryDate).getTime() < aplicacao.getTime() - 43_200_000) {
    throw new ProblemaDemo(422, 'lot-expired', 'Lote vencido', 'O lote informado está vencido na data da aplicação.', [
      { field: 'lotExpiryDate', code: 'LOT_EXPIRED', message: 'Lote vencido na data da aplicação.', rejectedValue: p.lotExpiryDate },
    ])
  }
  const doses = (vacina.doses as { id: string; label: string; doseNumber: number; ageWeeks: number | null }[]) ?? []
  const dose = p.doseProtocolId ? doses.find((d) => d.id === p.doseProtocolId) : undefined
  let calculada: string | null = null
  if (vacina.generatesSchedule && vacina.active !== false) {
    const seguinte = dose ? doses.find((d) => d.doseNumber === dose.doseNumber + 1) : undefined
    if (seguinte && seguinte.ageWeeks !== null && p.animal.birthDate) {
      const porIdade = somarDias(dataPura(p.animal.birthDate), seguinte.ageWeeks * 7)
      const minimo = somarDias(aplicacao, 14)
      calculada = dataLocal(porIdade > minimo ? porIdade : minimo)
    } else if (vacina.boosterIntervalDays) calculada = dataLocal(somarDias(aplicacao, Number(vacina.boosterIntervalDays)))
  }
  const proxima = p.nextDoseDueDate ?? calculada
  const fim = (dias: number | undefined): string | null => (typeof dias === 'number' ? iso(somarDias(aplicacao, dias)) : null)
  const maior = Math.max(p.milkWithdrawalDays ?? 0, p.meatWithdrawalDays ?? 0)
  const dto = {
    id: p.id ?? p.novoId(),
    animal: animalRef(b, p.animal),
    vaccine: { id: String(vacina.id), code: String(vacina.code), name: String(vacina.name) },
    doseKind: p.doseKind,
    doseLabel: dose?.label ?? 'Reforço',
    doseNumber: dose?.doseNumber ?? null,
    milkWithdrawalDays: p.milkWithdrawalDays ?? null,
    meatWithdrawalDays: p.meatWithdrawalDays ?? null,
    withdrawalEndsAt: maior > 0 ? fim(maior) : null,
    manufacturer: p.manufacturer ?? null,
    lotNumber: p.lotNumber,
    lotExpiryDate: p.lotExpiryDate ?? null,
    route: p.route ?? null,
    bodySite: p.bodySite ?? null,
    responsibleVet: autorRef(b, p.userId),
    nextDoseDueDate: proxima,
    nextDoseAdjusted: !!p.nextDoseDueDate && p.nextDoseDueDate !== calculada,
    authorship: autoria(b, p.userId, p.eventAt, { recordedAt: p.agora, origem: p.origem }),
    previousVersionId: p.anterior?.id ?? null,
    correctionReason: p.motivo ?? null,
    divergentCorrection: false,
    corrected: false,
  } satisfies VaccinationDto
  if (p.anterior) p.anterior.corrected = true
  b.vaccinations.push(dto)
  return dto
}

// ---------------------------------------------------------------- reprodução

const TIPOS_FEMEA: ReproductiveEventCreateRequest['type'][] = ['HEAT', 'NATURAL_MATING', 'ARTIFICIAL_INSEMINATION', 'PREGNANCY_DIAGNOSIS', 'BIRTH', 'ABORTION', 'WEANING']

export interface PedidoRepro extends ReproductiveEventCreateRequest {
  userId: string | null
  animal: AnimalRec
  agora: Date
  novoId: () => string
  origem?: SourceDevice
  anterior?: ReproductiveEventDto
  motivo?: string
}

export function registrarEventoReprodutivo(b: Banco, p: PedidoRepro, criarFilhote: (req: AnimalCreateRequest) => AnimalRec): ReproductiveEventDto {
  if (TIPOS_FEMEA.includes(p.type) && p.animal.sex !== 'FEMALE') {
    throw new ProblemaDemo(422, 'invalid-sex-for-event', 'Sexo incompatível', 'Este tipo de evento exige um animal fêmea.', [
      { field: 'type', code: 'INVALID_SEX', message: 'Evento exige fêmea.' },
    ])
  }
  const alive = p.offspringAlive ?? 0
  const still = p.offspringStillborn ?? 0
  if (p.offspringTotal !== undefined && alive + still !== p.offspringTotal) {
    throw new ProblemaDemo(422, 'validation-error', 'Dados inválidos', 'Nascidos vivos + natimortos devem somar o total.', [
      { field: 'offspringTotal', code: 'INVALID', message: 'Vivos + natimortos deve ser igual ao total.' },
    ])
  }
  const esp = especieLinha(b, p.animal.speciesId)
  const gest = gestacaoDaEspecie(esp?.code)
  let esperado: string | null = null
  if (p.type === 'NATURAL_MATING' || p.type === 'ARTIFICIAL_INSEMINATION') esperado = dataLocal(somarDias(new Date(p.eventAt), gest))
  else if (p.type === 'PREGNANCY_DIAGNOSIS' && p.diagnosisResult === 'POSITIVE') {
    const cobertura = b.reproEvents
      .filter((e) => e.animal.id === p.animal.id && (e.type === 'NATURAL_MATING' || e.type === 'ARTIFICIAL_INSEMINATION') && !e.corrected)
      .sort((x, y) => y.authorship.eventAt.localeCompare(x.authorship.eventAt))[0]
    esperado = cobertura ? dataLocal(somarDias(new Date(cobertura.authorship.eventAt), gest)) : p.gestationalAgeDays !== undefined ? dataLocal(somarDias(new Date(p.eventAt), gest - p.gestationalAgeDays)) : null
  }
  const pai = p.sireAnimalId ? b.animals.find((a) => a.id === p.sireAnimalId) : undefined
  const filhotes: AnimalRec[] = []
  if (p.type === 'BIRTH') {
    for (const f of p.offspring ?? []) {
      filhotes.push(
        criarFilhote({
          id: f.id,
          name: f.name,
          speciesId: p.animal.speciesId,
          breedKind: p.animal.breedKind,
          ...(p.animal.breedId ? { breedId: p.animal.breedId } : {}),
          sex: f.sex,
          birthDate: dataLocal(new Date(p.eventAt)),
          ...(f.coatColorId ? { coatColorId: f.coatColorId } : {}),
          ...(f.markingsDescription ? { markingsDescription: f.markingsDescription } : {}),
          ...(p.animal.tutorId ? { tutorId: p.animal.tutorId } : {}),
          addressId: p.animal.addressId,
          motherId: p.animal.id,
          ...(p.sireAnimalId ? { fatherId: p.sireAnimalId } : {}),
          ...(p.sireExternal ? { fatherExternal: p.sireExternal } : {}),
        }),
      )
    }
  }
  const dto: ReproductiveEventDto = {
    id: p.id ?? p.novoId(),
    animal: animalRef(b, p.animal),
    type: p.type,
    sire: pai ? animalRef(b, pai) : null,
    sireExternal: p.sireExternal ? { name: p.sireExternal.name, registry: p.sireExternal.registry ?? null } : null,
    semenCode: p.semenCode ?? null,
    technicianName: p.technicianName ?? null,
    diagnosisMethod: p.diagnosisMethod ?? null,
    diagnosisResult: p.diagnosisResult ?? null,
    gestationalAgeDays: p.gestationalAgeDays ?? null,
    expectedBirthDate: esperado,
    birthType: p.birthType ?? null,
    offspringTotal: p.offspringTotal ?? null,
    offspringAlive: p.offspringAlive ?? null,
    offspringStillborn: p.offspringStillborn ?? null,
    offspring: filhotes.map((f) => animalRef(b, f)),
    note: p.note ?? null,
    authorship: autoria(b, p.userId, p.eventAt, { recordedAt: p.agora, origem: p.origem }),
    previousVersionId: p.anterior?.id ?? null,
    correctionReason: p.motivo ?? null,
    divergentCorrection: false,
    corrected: false,
  }
  if (p.anterior) p.anterior.corrected = true
  b.reproEvents.push(dto)
  return dto
}

// ---------------------------------------------------------------- plano alimentar

export interface PedidoVersaoPlano {
  input: FeedingPlanVersionInput
  userId: string | null
  agora: Date
  novoId: () => string
  origem?: SourceDevice
}

export function montarVersaoPlano(b: Banco, plano: PlanoRec | null, p: PedidoVersaoPlano): FeedingPlanVersionDto {
  const v = p.input
  const numero = (plano?.versions.length ?? 0) + 1
  const dto: FeedingPlanVersionDto = {
    id: v.id ?? p.novoId(),
    versionNumber: numero,
    validFrom: v.validFrom,
    validTo: v.validTo ?? null,
    effectiveValidTo: v.validTo ?? null,
    goal: v.goal,
    instructions: v.instructions ?? null,
    prescribedBy: autorRef(b, p.userId),
    changeReason: v.changeReason ?? null,
    authorship: autoria(b, p.userId, v.prescribedAt, { recordedAt: p.agora, origem: p.origem }),
    items: v.items.map((i, n) => {
      const alimento = b.catalogo.foods.find((f) => f.id === i.foodId)
      return {
        id: i.id ?? p.novoId(),
        food: { id: i.foodId, name: String(alimento?.name ?? `Alimento ${n + 1}`) },
        quantity: i.quantity,
        unit: i.unit,
        scheduleTimes: i.scheduleTimes,
        notes: i.notes ?? null,
      }
    }),
  }
  if (plano && plano.versions.length) {
    const ant = plano.versions[plano.versions.length - 1]
    ant.effectiveValidTo = dataLocal(somarDias(dataPura(v.validFrom), -1))
  }
  return dto
}

const horaParaData = (dia: string, hhmm: string): Date => {
  const [h, m] = hhmm.split(':').map(Number)
  const d = dataPura(dia)
  d.setHours(h || 0, m || 0, 0, 0)
  return d
}

/** Ocorrências previstas (ADR-011) entre duas datas AAAA-MM-DD, com o estado derivado das execuções gravadas. */
export function ocorrenciasDoPlano(b: Banco, plano: PlanoRec, de: string, ate: string, agora: Date): FeedingOccurrence[] {
  const saida: FeedingOccurrence[] = []
  for (const dia of diasDoIntervalo(de, ate)) {
    for (const v of plano.versions) {
      const fim = v.effectiveValidTo ?? v.validTo
      if (dia < v.validFrom || (fim && dia > fim)) continue
      for (const it of v.items) {
        for (const hora of it.scheduleTimes) {
          const quando = horaParaData(dia, hora)
          const exec = b.executions.find((e) => e.planItemId === it.id && new Date(e.scheduledAt).getTime() === quando.getTime() && !e.corrected) ?? null
          let estado: EstadoOcorrencia
          let atraso: number | null = null
          if (exec) estado = exec.status
          else if (quando.getTime() <= agora.getTime()) {
            estado = 'LATE'
            atraso = Math.floor((agora.getTime() - quando.getTime()) / 60_000)
          } else estado = 'PENDING'
          saida.push({ planItemId: it.id, planVersionId: v.id, food: it.food, plannedQuantity: it.quantity, unit: it.unit, scheduledAt: iso(quando), state: estado, lateMinutes: atraso, execution: exec })
        }
      }
    }
  }
  return saida.sort((x, y) => x.scheduledAt.localeCompare(y.scheduledAt))
}

export function diasDoIntervalo(de: string, ate: string): string[] {
  const dias: string[] = []
  let d = dataPura(de)
  const fim = dataPura(ate)
  for (let i = 0; i < 400 && d.getTime() <= fim.getTime(); i++) {
    dias.push(dataLocal(d))
    d = somarDias(d, 1)
  }
  return dias
}

export interface PedidoExecucao {
  id?: string
  planItemId: string
  scheduledAt: string
  status: 'DONE' | 'PARTIAL' | 'NOT_DONE'
  actualQuantity?: number
  notDoneReason?: string
  eventAt: string
  recordedAt?: string
  userId: string | null
  agora: Date
  novoId: () => string
  origem?: SourceDevice
  anterior?: FeedingExecutionDto
  motivo?: string
}

export function marcarExecucaoAlimentar(b: Banco, p: PedidoExecucao): FeedingExecutionDto {
  if (p.status === 'PARTIAL' && p.actualQuantity === undefined) {
    throw new ProblemaDemo(400, 'validation-error', 'Dados inválidos', 'Informe a quantidade oferecida.', [{ field: 'actualQuantity', code: 'REQUIRED', message: 'Informe a quantidade.' }])
  }
  if (p.status === 'NOT_DONE' && !p.notDoneReason?.trim()) {
    throw new ProblemaDemo(400, 'validation-error', 'Dados inválidos', 'Informe o motivo.', [{ field: 'notDoneReason', code: 'REQUIRED', message: 'Informe o motivo.' }])
  }
  const existente = b.executions.find((e) => e.planItemId === p.planItemId && new Date(e.scheduledAt).getTime() === new Date(p.scheduledAt).getTime() && !e.corrected)
  if (existente && !p.anterior) {
    if (existente.status === p.status) return existente
    throw new ProblemaDemo(409, 'execution-already-recorded', 'Já registrada', 'Esta ocorrência já foi registrada. Corrija o registro existente.')
  }
  const dto: FeedingExecutionDto = {
    id: p.id ?? p.novoId(),
    planItemId: p.planItemId,
    scheduledAt: iso(new Date(p.scheduledAt)),
    status: p.status,
    actualQuantity: p.actualQuantity ?? null,
    notDoneReason: p.notDoneReason ?? null,
    authorship: autoria(b, p.userId, p.eventAt, { recordedAt: p.agora, origem: p.origem }),
    previousVersionId: p.anterior?.id ?? null,
    correctionReason: p.motivo ?? null,
    divergentCorrection: false,
    corrected: false,
  }
  if (p.anterior) p.anterior.corrected = true
  b.executions.push(dto)
  return dto
}

export const planoDoItem = (b: Banco, itemId: string): PlanoRec | undefined => b.plans.find((pl) => pl.versions.some((v) => v.items.some((i) => i.id === itemId)))
