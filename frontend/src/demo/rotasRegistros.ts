/** Rotas do portal (`/web/v1`): vacinação, reprodução, plano alimentar e avaliação ambiental. */
import type { FieldError } from '@/types/api'
import type { EnvironmentAssessmentCreateRequest } from '@/types/ambiente'
import type { FeedingExecutionCreateRequest, FeedingPlanCreateRequest, FeedingPlanVersionInput } from '@/types/planoAlimentar'
import type { ReproductiveEventCreateRequest } from '@/types/reproducao'
import type { VaccinationCreateRequest } from '@/types/vacinas'
import type { AnimalRec, PlanoRec } from './banco'
import { registrarAvaliacao } from './ambienteDemo'
import { criarAnimalRec } from './animais'
import {
  type Ctx,
  aud,
  animalDoEscopo,
  animalParaEscrita,
  criado,
  enderecoEmEscopoOuErro,
  enderecosVisiveis,
  exigir,
  exigirMotivo,
  idDe,
  origemDe,
  rota,
} from './contexto'
import { dtoPlano } from './derivados'
import { marcarExecucaoAlimentar, montarVersaoPlano, ocorrenciasDoPlano, planoDoItem, registrarEventoReprodutivo, registrarVacinacao } from './registros'
import { ProblemaDemo, campoObrigatorio, dataLocal, idNovo, invalido, naoEncontrado, paginar, proibido } from './util'

const W = (metodo: string, caminho: string, h: (c: Ctx) => unknown) => rota('web', metodo, caminho, h)

const exigirCampos = (corpo: any, campos: string[]): void => {
  const erros: FieldError[] = campos.filter((f) => corpo?.[f] === undefined || corpo?.[f] === null || corpo?.[f] === '').map(campoObrigatorio)
  if (erros.length) throw invalido(erros)
}

function planoVisivel(c: Ctx, id: string): PlanoRec {
  const p = c.b.plans.find((x) => x.id === id)
  if (!p) throw naoEncontrado()
  animalDoEscopo(c.b, c.u, p.animalId)
  return p
}

/** Animal de uma execução alimentar: ADMIN, VET (vínculo) e TUTOR (próprio animal). */
function animalDaExecucao(c: Ctx, planItemId: string): AnimalRec {
  const plano = planoDoItem(c.b, planItemId)
  if (!plano) throw invalido([{ field: 'planItemId', code: 'NOT_FOUND', message: 'Item do plano não encontrado.' }])
  const a = animalDoEscopo(c.b, c.u, plano.animalId)
  exigir(c.u, 'ADMIN', 'VET', 'TUTOR')
  if (c.u.profile === 'VET' && !c.u.addressIds.includes(a.addressId)) throw proibido('O animal está fora do seu escopo de escrita.')
  return a
}

const filhote = (c: Ctx) => (req: Parameters<typeof criarAnimalRec>[1]): AnimalRec =>
  criarAnimalRec(c.b, req, { userId: c.u.id, agora: c.agora, novoId: idNovo, validado: true, origem: origemDe(c.u) })

export const rotasRegistros = [
  // ----- vacinação (V1, V2, V3, R3)
  W('POST', '/vaccinations', (c) => {
    const corpo = c.corpo as VaccinationCreateRequest
    exigirCampos(corpo, ['animalId', 'vaccineId', 'doseKind', 'lotNumber', 'eventAt'])
    const a = animalParaEscrita(c.b, c.u, corpo.animalId, 'VET')
    const v = registrarVacinacao(c.b, { ...corpo, userId: c.u.id, animal: a, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) })
    aud(c, 'CREATE', 'vaccination', v.id, a.addressId, { vacina: v.vaccine.name })
    return criado(v)
  }),
  W('GET', '/animals/:id/vaccinations', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const itens = c.b.vaccinations.filter((v) => v.animal.id === a.id && !v.corrected).sort((x, y) => y.authorship.eventAt.localeCompare(x.authorship.eventAt))
    return paginar(itens, c.q, 100)
  }),
  W('GET', '/vaccinations', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const ids = enderecosVisiveis(c.b, c.u)
    const vacina = c.q.texto('vaccineId')
    const lote = c.q.texto('lotNumber')
    const endereco = c.q.texto('addressId')
    const de = c.q.texto('from')
    const ate = c.q.texto('to')
    const itens = c.b.vaccinations
      .filter((v) => !v.corrected)
      .filter((v) => {
        const a = c.b.animals.find((x) => x.id === v.animal.id)
        return !!a && ids.includes(a.addressId) && (!endereco || a.addressId === endereco)
      })
      .filter((v) => (!vacina || v.vaccine.id === vacina) && (!lote || v.lotNumber === lote))
      .filter((v) => (!de || v.authorship.eventAt.slice(0, 10) >= de) && (!ate || v.authorship.eventAt.slice(0, 10) <= ate))
      .sort((x, y) => y.authorship.eventAt.localeCompare(x.authorship.eventAt))
    return paginar(itens, c.q)
  }),
  W('POST', '/vaccinations/:id/corrections', (c) => {
    const ant = c.b.vaccinations.find((v) => v.id === c.p[0])
    if (!ant) throw naoEncontrado()
    const a = animalParaEscrita(c.b, c.u, ant.animal.id, 'VET')
    const motivo = exigirMotivo(c.corpo)
    if (ant.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigida', 'Esta vacinação já foi corrigida. Corrija a versão vigente.')
    const corpo = { ...c.corpo, animalId: a.id, vaccineId: c.corpo.vaccineId ?? ant.vaccine.id, doseKind: c.corpo.doseKind ?? ant.doseKind } as VaccinationCreateRequest
    exigirCampos(corpo, ['lotNumber', 'eventAt'])
    const v = registrarVacinacao(c.b, { ...corpo, id: undefined, userId: c.u.id, animal: a, agora: c.agora, novoId: idNovo, origem: origemDe(c.u), anterior: ant, motivo })
    aud(c, 'CORRECT', 'vaccination', v.id, a.addressId, { motivo })
    return criado(v)
  }),

  // ----- reprodução (Q1, R4)
  W('POST', '/reproductive-events', (c) => {
    const corpo = c.corpo as ReproductiveEventCreateRequest
    exigirCampos(corpo, ['animalId', 'type', 'eventAt'])
    const a = animalParaEscrita(c.b, c.u, corpo.animalId, 'VET')
    const e = registrarEventoReprodutivo(c.b, { ...corpo, userId: c.u.id, animal: a, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) }, filhote(c))
    aud(c, 'CREATE', 'reproductive_event', e.id, a.addressId, { tipo: e.type })
    return criado(e)
  }),
  W('POST', '/reproductive-events/:id/corrections', (c) => {
    const ant = c.b.reproEvents.find((e) => e.id === c.p[0])
    if (!ant) throw naoEncontrado()
    const a = animalParaEscrita(c.b, c.u, ant.animal.id, 'VET')
    const motivo = exigirMotivo(c.corpo)
    if (ant.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigido', 'Este evento já foi corrigido. Corrija a versão vigente.')
    const corpo = { ...c.corpo, animalId: a.id, type: c.corpo.type ?? ant.type, eventAt: c.corpo.eventAt ?? ant.authorship.eventAt, offspring: undefined } as ReproductiveEventCreateRequest
    const e = registrarEventoReprodutivo(c.b, { ...corpo, id: undefined, userId: c.u.id, animal: a, agora: c.agora, novoId: idNovo, origem: origemDe(c.u), anterior: ant, motivo }, filhote(c))
    aud(c, 'CORRECT', 'reproductive_event', e.id, a.addressId, { motivo })
    return criado(e)
  }),

  // ----- plano alimentar (F1 a F6, R5)
  W('POST', '/feeding-plans', (c) => {
    const corpo = c.corpo as FeedingPlanCreateRequest
    exigirCampos(corpo, ['animalId', 'version'])
    const a = animalParaEscrita(c.b, c.u, corpo.animalId, 'VET')
    exigirVersao(corpo.version)
    const ativo = c.b.plans.find((p) => p.animalId === a.id && p.status === 'ACTIVE')
    if (ativo) throw new ProblemaDemo(409, 'plan-already-active', 'Plano já existente', 'O animal já tem um plano alimentar ativo. Crie uma nova versão.')
    const plano: PlanoRec = { id: idDe(corpo), animalId: a.id, status: 'ACTIVE', versions: [] }
    plano.versions.push(montarVersaoPlano(c.b, null, { input: corpo.version, userId: c.u.id, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) }))
    c.b.plans.push(plano)
    aud(c, 'CREATE', 'feeding_plan', plano.id, a.addressId)
    return criado(dtoPlano(c.b, plano))
  }),
  W('GET', '/animals/:id/feeding-plans', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const itens = c.b.plans.filter((p) => p.animalId === a.id).map((p) => dtoPlano(c.b, p))
    return paginar(itens, c.q)
  }),
  W('GET', '/feeding-plans/:id', (c) => dtoPlano(c.b, planoVisivel(c, c.p[0]))),
  W('POST', '/feeding-plans/:id/versions', (c) => {
    const plano = planoVisivel(c, c.p[0])
    const a = animalParaEscrita(c.b, c.u, plano.animalId, 'VET')
    const input = c.corpo as FeedingPlanVersionInput
    exigirVersao(input)
    plano.versions.push(montarVersaoPlano(c.b, plano, { input, userId: c.u.id, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) }))
    plano.status = 'ACTIVE'
    aud(c, 'UPDATE', 'feeding_plan', plano.id, a.addressId, { versao: plano.versions.length })
    return criado(dtoPlano(c.b, plano))
  }),
  W('GET', '/feeding-plans/:id/occurrences', (c) => {
    const plano = planoVisivel(c, c.p[0])
    const hoje = dataLocal(c.agora)
    const de = c.q.texto('from') ?? hoje
    const ate = c.q.texto('to') ?? de
    const itens = ocorrenciasDoPlano(c.b, plano, de, ate, c.agora)
    return { items: itens, nextCursor: null, totalCount: itens.length }
  }),
  W('POST', '/feeding-executions', (c) => {
    const corpo = c.corpo as FeedingExecutionCreateRequest
    exigirCampos(corpo, ['planItemId', 'scheduledAt', 'status', 'eventAt'])
    const a = animalDaExecucao(c, corpo.planItemId)
    const e = marcarExecucaoAlimentar(c.b, { ...corpo, userId: c.u.id, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) })
    aud(c, 'CREATE', 'feeding_execution', e.id, a.addressId, { status: e.status })
    return criado(e)
  }),
  W('POST', '/feeding-executions/:id/corrections', (c) => {
    const ant = c.b.executions.find((e) => e.id === c.p[0])
    if (!ant) throw naoEncontrado()
    const a = animalDaExecucao(c, ant.planItemId)
    const motivo = exigirMotivo(c.corpo)
    if (ant.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigida', 'Esta execução já foi corrigida. Corrija a versão vigente.')
    const corpo = { ...c.corpo, planItemId: ant.planItemId, scheduledAt: ant.scheduledAt, eventAt: c.corpo.eventAt ?? iso0(c) } as FeedingExecutionCreateRequest
    const e = marcarExecucaoAlimentar(c.b, { ...corpo, id: undefined, userId: c.u.id, agora: c.agora, novoId: idNovo, origem: origemDe(c.u), anterior: ant, motivo })
    aud(c, 'CORRECT', 'feeding_execution', e.id, a.addressId, { motivo })
    return criado(e)
  }),

  // ----- avaliação ambiental (M1 a M3, R6)
  W('POST', '/environment-assessments', (c) => {
    exigir(c.u, 'VET')
    const corpo = c.corpo as EnvironmentAssessmentCreateRequest
    exigirCampos(corpo, ['addressId', 'eventAt'])
    if (!Array.isArray(corpo.items) || corpo.items.length === 0) throw invalido([{ field: 'items', code: 'REQUIRED', message: 'Avalie ao menos um item do checklist.' }])
    enderecoEmEscopoOuErro(c.b, c.u, corpo.addressId)
    const dto = registrarAvaliacao(c.b, { ...corpo, id: idDe(corpo), userId: c.u.id, agora: c.agora, origem: origemDe(c.u), novoId: idNovo })
    aud(c, 'CREATE', 'environment_assessment', dto.id, corpo.addressId)
    return criado(dto)
  }),
  W('GET', '/environment-assessments', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const ids = enderecosVisiveis(c.b, c.u)
    const endereco = c.q.texto('addressId')
    const de = c.q.texto('from')
    const ate = c.q.texto('to')
    const itens = c.b.assessments
      .filter((x) => !x.corrected && ids.includes(x.address.id) && (!endereco || x.address.id === endereco))
      .filter((x) => (!de || x.authorship.eventAt.slice(0, 10) >= de) && (!ate || x.authorship.eventAt.slice(0, 10) <= ate))
      .sort((x, y) => y.authorship.eventAt.localeCompare(x.authorship.eventAt))
    return paginar(itens, c.q)
  }),
  W('GET', '/environment-assessments/:id', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'OBSERVER')
    const x = c.b.assessments.find((a) => a.id === c.p[0])
    if (!x || !enderecosVisiveis(c.b, c.u).includes(x.address.id)) throw naoEncontrado()
    return x
  }),
  W('POST', '/environment-assessments/:id/corrections', (c) => {
    exigir(c.u, 'VET')
    const ant = c.b.assessments.find((a) => a.id === c.p[0])
    if (!ant) throw naoEncontrado()
    enderecoEmEscopoOuErro(c.b, c.u, ant.address.id)
    const motivo = exigirMotivo(c.corpo)
    if (ant.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigida', 'Esta avaliação já foi corrigida. Corrija a versão vigente.')
    const corpo = c.corpo as EnvironmentAssessmentCreateRequest
    if (!Array.isArray(corpo.items) || corpo.items.length === 0) throw invalido([{ field: 'items', code: 'REQUIRED', message: 'Avalie ao menos um item do checklist.' }])
    const dto = registrarAvaliacao(c.b, {
      ...corpo,
      id: idNovo(),
      addressId: ant.address.id,
      eventAt: corpo.eventAt ?? ant.authorship.eventAt,
      userId: c.u.id,
      agora: c.agora,
      origem: origemDe(c.u),
      novoId: idNovo,
      previousVersionId: ant.id,
      correctionReason: motivo,
    })
    aud(c, 'CORRECT', 'environment_assessment', dto.id, ant.address.id, { motivo })
    return criado(dto)
  }),
]

function exigirVersao(v: FeedingPlanVersionInput | undefined): void {
  const erros: FieldError[] = []
  if (!v) throw invalido([campoObrigatorio('version')])
  if (!v.validFrom) erros.push(campoObrigatorio('validFrom'))
  if (!v.goal) erros.push(campoObrigatorio('goal'))
  if (!v.prescribedAt) erros.push(campoObrigatorio('prescribedAt'))
  if (!Array.isArray(v.items) || v.items.length === 0) erros.push({ field: 'items', code: 'REQUIRED', message: 'Inclua ao menos um item no plano.' })
  else {
    v.items.forEach((i, n) => {
      if (!i.foodId) erros.push(campoObrigatorio(`items[${n}].foodId`))
      if (!(i.quantity > 0)) erros.push({ field: `items[${n}].quantity`, code: 'INVALID_VALUE', message: 'Informe uma quantidade maior que zero.' })
      if (!Array.isArray(i.scheduleTimes) || i.scheduleTimes.length === 0) erros.push({ field: `items[${n}].scheduleTimes`, code: 'REQUIRED', message: 'Informe ao menos um horário.' })
    })
  }
  if (erros.length) throw invalido(erros)
}

const iso0 = (c: Ctx): string => c.agora.toISOString()
