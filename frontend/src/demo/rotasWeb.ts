/** Rotas do portal (`/web/v1`): cadastros, animais, atendimentos e correções clínicas. */
import type { AnimalCreateRequest, AnimalDetail, AnimalIdentifierDto, AnimalSummary, GenealogyNode, GenealogyResponse } from '@/types/animal'
import type { AnamnesisDto, CoatHistoryDto, EncounterDto, MeasurementCreateRequest, TimelineKind, TipoSerie } from '@/types/clinico'
import type { AuditLogEntryDto, CompanyRef, TutorDto } from '@/types/admin'
import type { FieldError } from '@/types/api'
import type { AnimalRec } from './banco'
import { aplicarPatchAnimal, criarAnimalRec } from './animais'
import { abrirAtendimentoRec, gravarAfericao } from './clinico'
import { criarCatalogoLeitura } from './catalogo'
import {
  type Ctx,
  aud,
  animalDoEscopo,
  animalParaEscrita,
  contem,
  criado,
  emEscopo,
  empresasVisiveis,
  enderecosVisiveis,
  exigir,
  exigirMotivo,
  idDe,
  origemDe,
  rota,
  semConteudo,
  termoDe,
  usuarioMe,
} from './contexto'
import { animalVisivel, detalheAnimal, dtoAtendimento, eventosReprodutivos, linhaDoTempo, resumoAnimal, serieDoAnimal, statusReprodutivo } from './derivados'
import { animalRef, autoria, racaLinha } from './refs'
import { ProblemaDemo, campoObrigatorio, idNovo, invalido, iso, naoEncontrado, paginar, proibido } from './util'

let leitura: ReturnType<typeof criarCatalogoLeitura> | null = null
/** Catálogos de leitura da semente (calculados uma vez). */
export const leituraCatalogo = (): ReturnType<typeof criarCatalogoLeitura> => (leitura ??= criarCatalogoLeitura())

const W = (metodo: string, caminho: string, h: (c: Ctx) => unknown) => rota('web', metodo, caminho, h)

// ---------------------------------------------------------------- apresentação por perfil

/** O tutor não recebe alertas nem faixas de referência (CLAUDE.md, área do tutor). */
function resumoPara(c: Ctx, a: AnimalRec): AnimalSummary {
  const r = resumoAnimal(c.b, a, c.u)
  return c.u.profile === 'TUTOR' ? { ...r, activeAlerts: { critical: 0, warning: 0, info: 0 } } : r
}
function detalhePara(c: Ctx, a: AnimalRec): AnimalDetail {
  const d = detalheAnimal(c.b, a, c.u)
  return c.u.profile === 'TUTOR' ? { ...d, activeAlerts: { critical: 0, warning: 0, info: 0 }, openConflicts: [] } : d
}
function atendimentoPara(c: Ctx, e: Parameters<typeof dtoAtendimento>[1]): EncounterDto {
  const d = dtoAtendimento(c.b, e)
  return c.u.profile === 'TUTOR' ? { ...d, alerts: [], references: [], measurements: d.measurements.map((m) => ({ ...m, reference: null, referenceStatus: 'NO_REFERENCE' as const })) } : d
}

// ---------------------------------------------------------------- tutores

const FONE = /^\+?[0-9 ()-]{8,20}$/
const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function validarTutor(corpo: any, criar: boolean): void {
  const erros: FieldError[] = []
  if (criar || corpo.name !== undefined) {
    const n = typeof corpo.name === 'string' ? corpo.name.trim() : ''
    if (!n) erros.push(campoObrigatorio('name'))
    else if (n.length < 2 || n.length > 150) erros.push({ field: 'name', code: 'INVALID_LENGTH', message: 'O nome deve ter de 2 a 150 caracteres.' })
  }
  if (corpo.phone && !FONE.test(corpo.phone)) erros.push({ field: 'phone', code: 'INVALID_FORMAT', message: 'Telefone inválido.' })
  if (corpo.email && !EMAIL.test(corpo.email)) erros.push({ field: 'email', code: 'INVALID_FORMAT', message: 'E-mail inválido.' })
  if (criar && !corpo.companyId) erros.push(campoObrigatorio('companyId'))
  if (erros.length) throw invalido(erros)
}

function tutorDoEscopo(c: Ctx, id: string): TutorDto {
  exigir(c.u, 'ADMIN', 'VET')
  const t = c.b.tutors.find((x) => x.id === id)
  if (!t || !empresasVisiveis(c.b, c.u).includes(t.companyId)) throw naoEncontrado()
  return t
}

// ---------------------------------------------------------------- animais (auxiliares)

function podeEditarAnimal(c: Ctx, a: AnimalRec): void {
  const { u } = c
  if (u.profile === 'ADMIN') return
  if (u.profile === 'VET' && u.addressIds.includes(a.addressId)) return
  if (u.profile === 'TUTOR' && a.tutorId === u.tutorId) return
  throw proibido()
}

const TIPOS_IDENTIFICADOR = ['MICROCHIP', 'EAR_TAG', 'TATTOO', 'PEDIGREE_REGISTRY', 'SISBOV', 'NAME', 'OTHER']

function validarIdentificador(c: Ctx, tipo: unknown, valor: unknown, atualId: string | null, identificadorId: string | null): void {
  const erros: FieldError[] = []
  if (!TIPOS_IDENTIFICADOR.includes(String(tipo))) erros.push({ field: 'type', code: 'INVALID_VALUE', message: 'Tipo de identificador inválido.' })
  const v = typeof valor === 'string' ? valor.trim() : ''
  if (!v) erros.push(campoObrigatorio('value'))
  else if ((tipo === 'MICROCHIP' || tipo === 'SISBOV') && !/^\d{15}$/.test(v)) erros.push({ field: 'value', code: 'INVALID_FORMAT', message: 'Informe 15 dígitos.' })
  if (erros.length) throw invalido(erros)
  if (tipo === 'MICROCHIP' || tipo === 'SISBOV') {
    const usado = c.b.animals.some((a) => a.identifiers.some((i) => i.type === tipo && i.value === v && i.status === 'ACTIVE' && i.id !== identificadorId && !(a.id === atualId && i.id === identificadorId)))
    if (usado) throw new ProblemaDemo(409, 'identifier-already-used', 'Identificador em uso', 'Já existe um animal com este identificador.', [{ field: 'value', code: 'UNIQUE', message: 'Identificador já usado.' }])
  }
}

function noGenealogia(c: Ctx, id: string | null, externo: { name: string; registry: string | null } | null, nivel: number, maximo: number): GenealogyNode | null {
  if (id) {
    const a = c.b.animals.find((x) => x.id === id)
    if (!a) return null
    const visivel = animalVisivel(c.b, c.u, a)
    const ref = animalRef(c.b, a)
    return {
      animal: visivel ? { ...ref, sex: a.sex, birthDate: a.birthDate, breedName: racaLinha(c.b, a.breedId)?.name ?? null } : { ...ref, sex: 'UNKNOWN', birthDate: null, breedName: null },
      external: null,
      inScope: visivel,
      mother: nivel < maximo && visivel ? noGenealogia(c, a.motherId, a.motherExternal, nivel + 1, maximo) : null,
      father: nivel < maximo && visivel ? noGenealogia(c, a.fatherId, a.fatherExternal, nivel + 1, maximo) : null,
    }
  }
  return externo ? { animal: null, external: externo, inScope: true, mother: null, father: null } : null
}

// ---------------------------------------------------------------- rotas

export const rotasWeb = [
  // ----- eu
  W('GET', '/me', (c) => usuarioMe(c.b, c.u)),

  // ----- empresas e endereços (W1, W2)
  W('GET', '/companies', (c) => {
    const ids = empresasVisiveis(c.b, c.u)
    const t = termoDe(c.q)
    const lista = c.b.companies
      .filter((x) => ids.includes(x.id) && (c.u.profile === 'ADMIN' || x.status === 'ACTIVE'))
      .filter((x) => !t || contem(x.legalName, t) || contem(x.tradeName, t))
      .map<CompanyRef>((x) => ({ id: x.id, legalName: x.legalName, tradeName: x.tradeName }))
    return paginar(lista, c.q)
  }),
  W('GET', '/addresses', (c) => {
    const ids = enderecosVisiveis(c.b, c.u)
    const t = termoDe(c.q)
    const empresa = c.q.texto('companyId')
    const lista = c.b.addresses
      .filter((x) => ids.includes(x.id) && (c.u.profile === 'ADMIN' || x.status === 'ACTIVE'))
      .filter((x) => !empresa || x.companyId === empresa)
      .filter((x) => !t || contem(x.name, t) || contem(x.city, t))
    return paginar(lista, c.q)
  }),

  // ----- tutores (T1 a T5)
  W('GET', '/tutors', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const ids = empresasVisiveis(c.b, c.u)
    const t = termoDe(c.q)
    const empresa = c.q.texto('companyId')
    const lista = c.b.tutors
      .filter((x) => ids.includes(x.companyId) && (!empresa || x.companyId === empresa))
      .filter((x) => !t || contem(x.name, t) || contem(x.phone, t) || contem(x.email, t))
      .sort((x, y) => x.name.localeCompare(y.name, 'pt-BR'))
    return paginar(lista, c.q)
  }),
  W('GET', '/tutors/:id', (c) => tutorDoEscopo(c, c.p[0])),
  W('POST', '/tutors', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    validarTutor(c.corpo, true)
    if (!empresasVisiveis(c.b, c.u).includes(c.corpo.companyId)) throw proibido('Empresa fora do seu escopo.')
    const t: TutorDto = {
      id: idDe(c.corpo),
      companyId: c.corpo.companyId,
      name: c.corpo.name.trim(),
      phone: c.corpo.phone || null,
      email: c.corpo.email || null,
      animalCount: 0,
      anonymized: false,
      version: 1,
    }
    c.b.tutors.push(t)
    aud(c, 'CREATE', 'tutor', t.id, null, { name: t.name })
    return criado(t)
  }),
  W('PATCH', '/tutors/:id', (c) => {
    const t = tutorDoEscopo(c, c.p[0])
    if (t.anonymized) throw new ProblemaDemo(422, 'tutor-anonymized', 'Tutor anonimizado', 'Um tutor anonimizado não pode ser editado.')
    validarTutor(c.corpo, false)
    const mud: Record<string, unknown> = {}
    for (const campo of ['name', 'phone', 'email'] as const) {
      if (c.corpo[campo] !== undefined) {
        const novo = typeof c.corpo[campo] === 'string' ? c.corpo[campo].trim() || null : c.corpo[campo]
        if (campo === 'name' && !novo) continue
        mud[campo] = { de: t[campo], para: novo }
        ;(t as any)[campo] = novo
      }
    }
    t.version++
    aud(c, 'UPDATE', 'tutor', t.id, null, mud)
    return t
  }),
  W('DELETE', '/tutors/:id', (c) => {
    const t = tutorDoEscopo(c, c.p[0])
    if (c.b.animals.some((a) => a.tutorId === t.id && a.status !== 'DECEASED')) throw new ProblemaDemo(422, 'tutor-has-animals', 'Tutor com animais', 'Transfira ou inative os animais do tutor antes de excluí-lo.')
    c.b.tutors.splice(c.b.tutors.indexOf(t), 1)
    aud(c, 'DELETE', 'tutor', t.id)
    return semConteudo()
  }),

  // ----- histórico de cadastro (N11)
  W('GET', '/history/:entidade/:id', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const [entidade, id] = c.p
    if (!['company', 'address', 'tutor', 'animal'].includes(entidade)) throw naoEncontrado()
    const itens: AuditLogEntryDto[] = c.b.audit.filter((e) => e.entity === entidade && e.entityId === id)
    return paginar(itens, c.q, 50)
  }),

  // ----- animais (N1 a N10)
  W('GET', '/animals', (c) => {
    const { b, u, q } = c
    const t = termoDe(q)
    const endereco = q.texto('addressId')
    const especie = q.texto('speciesId')
    const status = q.texto('status')
    const tutor = q.texto('tutorId')
    const validado = q.logico('validated')
    let lista = b.animals.filter((a) => animalVisivel(b, u, a))
    if (endereco) lista = lista.filter((a) => a.addressId === endereco)
    if (especie) lista = lista.filter((a) => a.speciesId === especie)
    if (status) lista = lista.filter((a) => a.status === status)
    if (tutor && u.profile !== 'OBSERVER') lista = lista.filter((a) => a.tutorId === tutor)
    if (validado !== undefined) lista = lista.filter((a) => a.validated === validado)
    if (t) {
      lista = lista.filter(
        (a) =>
          contem(a.name, t) ||
          a.identifiers.some((i) => contem(i.value, t)) ||
          (u.profile !== 'OBSERVER' && contem(b.tutors.find((x) => x.id === a.tutorId)?.name, t)),
      )
    }
    const desc = (q.texto('sort') ?? 'name').startsWith('-')
    lista = [...lista].sort((x, y) => x.name.localeCompare(y.name, 'pt-BR') * (desc ? -1 : 1))
    const pg = paginar(lista, q)
    return { ...pg, items: pg.items.map((a) => resumoPara(c, a)) }
  }),
  W('GET', '/animals/:id', (c) => detalhePara(c, animalDoEscopo(c.b, c.u, c.p[0]))),
  W('POST', '/animals', (c) => {
    exigir(c.u, 'ADMIN', 'VET', 'TUTOR')
    const req = c.corpo as AnimalCreateRequest
    const erros: FieldError[] = []
    if (!req.name || !String(req.name).trim()) erros.push(campoObrigatorio('name'))
    if (!req.speciesId) erros.push(campoObrigatorio('speciesId'))
    if (!req.addressId) erros.push(campoObrigatorio('addressId'))
    if (!req.sex) erros.push(campoObrigatorio('sex'))
    if (!req.breedKind) erros.push(campoObrigatorio('breedKind'))
    if (erros.length) throw invalido(erros)
    if (c.u.profile === 'TUTOR') req.tutorId = c.u.tutorId ?? undefined
    if (!emEscopo(c.b, c.u, req.addressId)) throw proibido('Endereço fora do seu escopo.')
    const a = criarAnimalRec(c.b, req, { userId: c.u.id, agora: c.agora, novoId: idNovo, validado: c.u.profile !== 'TUTOR', origem: origemDe(c.u) })
    aud(c, 'CREATE', 'animal', a.id, a.addressId, { name: a.name })
    return criado(detalhePara(c, a))
  }),
  W('PATCH', '/animals/:id', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    podeEditarAnimal(c, a)
    if (c.u.profile === 'TUTOR') {
      if (a.validated) throw proibido('O cadastro já foi validado pela equipe veterinária.')
      delete c.corpo.tutorId
      delete c.corpo.addressId
    }
    aplicarPatchAnimal(c.b, a, c.corpo, c.agora)
    aud(c, 'UPDATE', 'animal', a.id, a.addressId, { campos: Object.keys(c.corpo).filter((k) => k !== 'baseVersion') })
    return detalhePara(c, a)
  }),
  W('DELETE', '/animals/:id', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    podeEditarAnimal(c, a)
    a.status = 'INACTIVE'
    a.version++
    a.updatedAt = iso(c.agora)
    aud(c, 'DELETE', 'animal', a.id, a.addressId)
    return semConteudo()
  }),
  W('POST', '/animals/:id/validate', (c) => {
    const a = animalParaEscrita(c.b, c.u, c.p[0], 'VET')
    a.validated = true
    a.validatedById = c.u.id
    a.validatedAt = iso(c.agora)
    a.version++
    a.updatedAt = iso(c.agora)
    aud(c, 'VALIDATE', 'animal', a.id, a.addressId)
    return detalhePara(c, a)
  }),
  W('POST', '/animals/:id/identifiers', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    podeEditarAnimal(c, a)
    validarIdentificador(c, c.corpo.type, c.corpo.value, a.id, null)
    const i: AnimalIdentifierDto = { id: idDe(c.corpo), type: c.corpo.type, value: String(c.corpo.value).trim(), appliedAt: c.corpo.appliedAt ?? null, status: 'ACTIVE' }
    a.identifiers.push(i)
    a.version++
    aud(c, 'CREATE', 'animal', a.id, a.addressId, { identificador: i.type })
    return criado(i)
  }),
  W('PATCH', '/animals/:id/identifiers/:identificador', (c) => {
    exigir(c.u, 'ADMIN', 'VET')
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    podeEditarAnimal(c, a)
    const i = a.identifiers.find((x) => x.id === c.p[1])
    if (!i) throw naoEncontrado()
    if (c.corpo.value !== undefined) validarIdentificador(c, i.type, c.corpo.value, a.id, i.id)
    if (c.corpo.value !== undefined) i.value = String(c.corpo.value).trim()
    if (c.corpo.status !== undefined) i.status = c.corpo.status
    if (c.corpo.appliedAt !== undefined) i.appliedAt = c.corpo.appliedAt
    a.version++
    aud(c, 'UPDATE', 'animal', a.id, a.addressId, { identificador: i.type })
    return i
  }),
  W('POST', '/animals/:id/coat-changes', (c) => {
    const a = animalParaEscrita(c.b, c.u, c.p[0], 'VET', 'ADMIN')
    const cor = c.corpo.coatColorId ? c.b.catalogo.coatColors.find((x) => x.id === c.corpo.coatColorId) : undefined
    const h: CoatHistoryDto = {
      id: idDe(c.corpo),
      coatColor: cor ? { code: cor.code, label: String(cor.name) } : null,
      coatPattern: c.corpo.coatPattern ?? null,
      hairType: c.corpo.hairType ?? null,
      markingsDescription: c.corpo.markingsDescription ?? null,
      changedAt: c.corpo.changedAt ?? iso(c.agora),
      note: c.corpo.note ?? null,
      authorship: autoria(c.b, c.u.id, c.corpo.changedAt ?? c.agora, { recordedAt: c.agora, origem: origemDe(c.u) }),
    }
    a.coatChanges.push(h)
    if (c.corpo.coatColorId !== undefined) a.coatColorId = c.corpo.coatColorId || null
    if (c.corpo.coatPattern !== undefined) a.coatPattern = c.corpo.coatPattern || null
    if (c.corpo.hairType !== undefined) a.hairType = c.corpo.hairType || null
    if (c.corpo.markingsDescription !== undefined) a.markingsDescription = c.corpo.markingsDescription || null
    a.version++
    aud(c, 'CREATE', 'animal', a.id, a.addressId, { pelagem: true })
    return criado(h)
  }),
  W('GET', '/animals/:id/genealogy', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const profundidade = Math.min(Math.max(c.q.numero('depth') ?? 3, 1), 5)
    const raiz = noGenealogia(c, a.id, null, 0, profundidade) as GenealogyNode
    const filhos = c.b.animals.filter((x) => (x.motherId === a.id || x.fatherId === a.id) && animalVisivel(c.b, c.u, x)).map((x) => animalRef(c.b, x))
    const r: GenealogyResponse = { root: raiz, depth: profundidade, offspring: filhos }
    return r
  }),
  W('GET', '/animals/:id/timeline', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const tipos = c.q.lista('kinds') as TimelineKind[]
    const de = c.q.texto('from')
    const ate = c.q.texto('to')
    let itens = linhaDoTempo(c.b, a.id)
    if (tipos.length) itens = itens.filter((i) => tipos.includes(i.kind))
    if (de) itens = itens.filter((i) => i.eventAt.slice(0, 10) >= de)
    if (ate) itens = itens.filter((i) => i.eventAt.slice(0, 10) <= ate)
    return paginar(itens, c.q, 4)
  }),
  W('GET', '/animals/:id/series', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const tipo = (c.q.texto('type') ?? 'WEIGHT') as TipoSerie
    if (!['WEIGHT', 'TEMPERATURE', 'BCS'].includes(tipo)) throw invalido([{ field: 'type', code: 'INVALID_VALUE', message: 'Tipo de série inválido.' }])
    const s = serieDoAnimal(c.b, a, tipo, c.q.texto('from'), c.q.texto('to'))
    return c.u.profile === 'TUTOR' ? { ...s, referenceBand: [] } : s
  }),
  W('GET', '/animals/:id/reproduction', (c) => {
    const a = animalDoEscopo(c.b, c.u, c.p[0])
    const status = statusReprodutivo(c.b, a) ?? { status: 'NOT_APPLICABLE' as const, sinceEventId: null, since: null, expectedBirthDate: null, gestationDay: null, gestationLengthDays: null }
    return { status, events: eventosReprodutivos(c.b, a.id) }
  }),

  // ----- atendimentos (E1 a E6)
  W('GET', '/encounters', (c) => {
    const { b, u, q } = c
    exigir(u, 'ADMIN', 'VET', 'OBSERVER')
    const ids = enderecosVisiveis(b, u)
    const endereco = q.texto('addressId')
    const especie = q.texto('speciesId')
    const animal = q.texto('animalId')
    const vet = q.texto('vetId')
    const status = q.texto('status')
    const de = q.texto('from')
    const ate = q.texto('to')
    const comAlerta = q.logico('hasAlerts')
    const abertos = new Set(b.alerts.filter((al) => al.encounterId && (al.state === 'OPEN' || al.state === 'ACKNOWLEDGED')).map((al) => al.encounterId))
    let lista = b.encounters.filter((e) => ids.includes(e.addressId))
    if (endereco) lista = lista.filter((e) => e.addressId === endereco)
    if (especie) lista = lista.filter((e) => b.animals.find((a) => a.id === e.animalId)?.speciesId === especie)
    if (animal) lista = lista.filter((e) => e.animalId === animal)
    if (vet) lista = lista.filter((e) => e.vetId === vet)
    if (status) lista = lista.filter((e) => e.status === status)
    if (de) lista = lista.filter((e) => e.startedAt.slice(0, 10) >= de)
    if (ate) lista = lista.filter((e) => e.startedAt.slice(0, 10) <= ate)
    if (comAlerta) lista = lista.filter((e) => abertos.has(e.id))
    const asc = (q.texto('sort') ?? '-startedAt') === 'startedAt'
    lista = [...lista].sort((x, y) => x.startedAt.localeCompare(y.startedAt) * (asc ? 1 : -1))
    const pg = paginar(lista, q)
    return { ...pg, items: pg.items.map((e) => atendimentoPara(c, e)) }
  }),
  W('POST', '/encounters', (c) => {
    exigir(c.u, 'VET')
    if (!c.corpo.animalId) throw invalido([campoObrigatorio('animalId')])
    if (!c.corpo.startedAt) throw invalido([campoObrigatorio('startedAt')])
    const a = animalParaEscrita(c.b, c.u, c.corpo.animalId, 'VET')
    const id = idDe(c.corpo)
    const existente = c.b.encounters.find((e) => e.id === id)
    if (existente) return atendimentoPara(c, existente)
    const e = abrirAtendimentoRec(c.b, { id, animal: a, vetId: c.u.id, reason: c.corpo.reason ?? null, startedAt: c.corpo.startedAt, origem: origemDe(c.u) })
    aud(c, 'CREATE', 'encounter', e.id, e.addressId)
    return criado(atendimentoPara(c, e))
  }),
  W('GET', '/encounters/:id', (c) => {
    const e = c.b.encounters.find((x) => x.id === c.p[0])
    if (!e) throw naoEncontrado()
    animalDoEscopo(c.b, c.u, e.animalId)
    return atendimentoPara(c, e)
  }),
  W('POST', '/encounters/:id/measurements', (c) => {
    exigir(c.u, 'VET')
    const e = c.b.encounters.find((x) => x.id === c.p[0])
    if (!e) throw naoEncontrado()
    const a = animalParaEscrita(c.b, c.u, e.animalId, 'VET')
    if (e.status !== 'OPEN') throw new ProblemaDemo(409, 'encounter-closed', 'Atendimento encerrado', 'O atendimento já foi encerrado. Registre uma correção.')
    const corpo = c.corpo as MeasurementCreateRequest
    if (!corpo.type) throw invalido([campoObrigatorio('type')])
    if (!corpo.eventAt) corpo.eventAt = iso(c.agora)
    const existente = corpo.id ? c.b.measurements.find((m) => m.id === corpo.id) : undefined
    if (existente) return criado({ measurement: existente, alerts: c.b.alerts.filter((al) => al.measurementId === existente.id) })
    const r = gravarAfericao(c.b, { animal: a, encounterId: e.id, userId: c.u.id, corpo, agora: c.agora, novoId: idNovo, origem: origemDe(c.u) })
    aud(c, 'CREATE', 'measurement', r.medicao.id, e.addressId, { tipo: corpo.type })
    return criado({ measurement: r.medicao, alerts: r.alertas })
  }),
  W('POST', '/encounters/:id/anamnesis', (c) => {
    exigir(c.u, 'VET')
    const e = c.b.encounters.find((x) => x.id === c.p[0])
    if (!e) throw naoEncontrado()
    animalParaEscrita(c.b, c.u, e.animalId, 'VET')
    if (e.status !== 'OPEN') throw new ProblemaDemo(409, 'encounter-closed', 'Atendimento encerrado', 'O atendimento já foi encerrado. Registre uma correção.')
    if (c.b.anamneses.some((x) => x.encounterId === e.id && !x.corrected)) throw new ProblemaDemo(409, 'anamnesis-already-recorded', 'Anamnese já registrada', 'Este atendimento já tem anamnese. Registre uma correção.')
    const modelo = leituraCatalogo().anamnesisTemplates.find((m) => m.id === c.corpo.templateId)
    if (!modelo) throw invalido([{ field: 'templateId', code: 'NOT_FOUND', message: 'Modelo de anamnese não encontrado.' }])
    const evento = c.corpo.eventAt ?? iso(c.agora)
    const dto: AnamnesisDto = {
      id: idDe(c.corpo),
      encounterId: e.id,
      template: { id: modelo.id, code: modelo.code, ruleVersion: Number(modelo.ruleVersion ?? 1) },
      answers: c.corpo.answers ?? {},
      freeText: c.corpo.freeText ?? null,
      authorship: autoria(c.b, c.u.id, evento, { recordedAt: c.agora, origem: origemDe(c.u) }),
      previousVersionId: null,
      correctionReason: null,
      divergentCorrection: false,
      corrected: false,
    }
    c.b.anamneses.push(dto)
    aud(c, 'CREATE', 'anamnesis', dto.id, e.addressId)
    return criado(dto)
  }),
  W('POST', '/encounters/:id/finish', (c) => {
    exigir(c.u, 'VET')
    const e = c.b.encounters.find((x) => x.id === c.p[0])
    if (!e) throw naoEncontrado()
    animalParaEscrita(c.b, c.u, e.animalId, 'VET')
    if (e.status === 'FINISHED') return atendimentoPara(c, e)
    e.status = 'FINISHED'
    e.finishedAt = c.corpo.finishedAt ?? iso(c.agora)
    if (c.corpo.notes) e.notes = c.corpo.notes
    e.version++
    aud(c, 'STATE_CHANGE', 'encounter', e.id, e.addressId, { status: 'FINISHED' })
    return atendimentoPara(c, e)
  }),

  // ----- correções clínicas (R1, R2)
  W('POST', '/measurements/:id/corrections', (c) => {
    exigir(c.u, 'VET')
    const m = c.b.measurements.find((x) => x.id === c.p[0])
    if (!m) throw naoEncontrado()
    const a = animalParaEscrita(c.b, c.u, m.animalId, 'VET')
    const motivo = exigirMotivo(c.corpo)
    if (m.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigido', 'Esta aferição já foi corrigida. Corrija a versão vigente.')
    const corpo = { ...c.corpo, type: m.type, eventAt: c.corpo.eventAt ?? m.authorship.eventAt } as MeasurementCreateRequest
    const r = gravarAfericao(c.b, { animal: a, encounterId: m.encounterId, userId: c.u.id, corpo, agora: c.agora, novoId: idNovo, origem: origemDe(c.u), anterior: m, motivo })
    aud(c, 'CORRECT', 'measurement', r.medicao.id, a.addressId, { motivo })
    return criado({ measurement: r.medicao, alerts: r.alertas })
  }),
  W('POST', '/anamneses/:id/corrections', (c) => {
    exigir(c.u, 'VET')
    const ant = c.b.anamneses.find((x) => x.id === c.p[0])
    if (!ant) throw naoEncontrado()
    const e = c.b.encounters.find((x) => x.id === ant.encounterId)
    if (!e) throw naoEncontrado()
    animalParaEscrita(c.b, c.u, e.animalId, 'VET')
    const motivo = exigirMotivo(c.corpo)
    if (ant.corrected) throw new ProblemaDemo(409, 'already-corrected', 'Já corrigida', 'Esta anamnese já foi corrigida. Corrija a versão vigente.')
    const dto: AnamnesisDto = {
      id: idDe(c.corpo),
      encounterId: e.id,
      template: ant.template,
      answers: c.corpo.answers ?? ant.answers,
      freeText: c.corpo.freeText ?? ant.freeText,
      authorship: autoria(c.b, c.u.id, c.corpo.eventAt ?? ant.authorship.eventAt, { recordedAt: c.agora, origem: origemDe(c.u) }),
      previousVersionId: ant.id,
      correctionReason: motivo,
      divergentCorrection: false,
      corrected: false,
    }
    ant.corrected = true
    c.b.anamneses.push(dto)
    aud(c, 'CORRECT', 'anamnesis', dto.id, e.addressId, { motivo })
    return criado(dto)
  }),
]
