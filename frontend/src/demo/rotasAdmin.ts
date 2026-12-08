/** Rotas administrativas (`/admin/v1`) e as do portal ligadas a catálogos (W3, W4): usuários, empresas, endereços, catálogos, auditoria, LGPD e exportação. */
import type { AddressDto, AuditLogEntryDto, CatalogSuggestionDto, CompanyDto, DataExportRunDto, UserDto } from '@/types/admin'
import type { FieldError, Perfil } from '@/types/api'
import type { CatalogoEditavel } from './catalogo'
import type { Banco, UsuarioRec } from './banco'
import {
  type Ctx,
  aud,
  contem,
  criado,
  exigir,
  idDe,
  rota,
  semConteudo,
  termoDe,
} from './contexto'
import { autorRef, enderecoRef, type Linha } from './refs'
import { dadosPessoais } from './rotasPainel'
import { leituraCatalogo } from './rotasWeb'
import { ProblemaDemo, campoObrigatorio, dataLocal, idDet, idNovo, invalido, iso, naoEncontrado, paginar } from './util'

const A = (metodo: string, caminho: string, h: (c: Ctx) => unknown) =>
  rota('admin', metodo, caminho, (c) => {
    exigir(c.u, 'ADMIN')
    return h(c)
  })
const W = (metodo: string, caminho: string, h: (c: Ctx) => unknown) => rota('web', metodo, caminho, h)

const EMAIL = /^[^\s@]+@[^\s@]+\.[^\s@]+$/
const PERFIS: Perfil[] = ['ADMIN', 'VET', 'OBSERVER', 'TUTOR']

// ---------------------------------------------------------------- usuários

function dtoUsuario(b: Banco, u: UsuarioRec): UserDto {
  return {
    id: u.id,
    name: u.name,
    email: u.email,
    profile: u.profile,
    status: u.status,
    tutorId: u.tutorId,
    companies: u.companyIds.map((id) => b.companies.find((x) => x.id === id)).filter((x): x is CompanyDto => !!x).map((x) => ({ id: x.id, name: x.tradeName ?? x.legalName })),
    addresses: u.addressIds.filter((id) => b.addresses.some((x) => x.id === id)).map((id) => enderecoRef(b, id)),
    lockedUntil: null,
    lastLoginAt: u.lastLoginAt,
    version: u.version,
  }
}

const usuarioOuErro = (b: Banco, id: string): UsuarioRec => b.users.find((x) => x.id === id) ?? ((): never => { throw naoEncontrado() })()

function emailLivre(b: Banco, email: string, ignorar: string | null): void {
  if (b.users.some((x) => x.id !== ignorar && x.email.toLowerCase() === email.toLowerCase())) {
    throw new ProblemaDemo(409, 'email-already-used', 'E-mail já cadastrado', 'Já existe um usuário com este e-mail.', [{ field: 'email', code: 'UNIQUE', message: 'E-mail já cadastrado.' }])
  }
}

function validarVinculos(b: Banco, companyIds: unknown, addressIds: unknown): void {
  const erros: FieldError[] = []
  if (!Array.isArray(companyIds)) erros.push(campoObrigatorio('companyIds'))
  else if (companyIds.some((id) => !b.companies.some((x) => x.id === id))) erros.push({ field: 'companyIds', code: 'NOT_FOUND', message: 'Empresa não encontrada.' })
  if (!Array.isArray(addressIds)) erros.push(campoObrigatorio('addressIds'))
  else if (addressIds.some((id) => !b.addresses.some((x) => x.id === id))) erros.push({ field: 'addressIds', code: 'NOT_FOUND', message: 'Endereço não encontrado.' })
  if (erros.length) throw invalido(erros)
}

// ---------------------------------------------------------------- catálogos

const CATALOGOS: Record<string, { chave: keyof CatalogoEditavel; entidade: string; versionado: boolean }> = {
  species: { chave: 'species', entidade: 'species', versionado: false },
  breeds: { chave: 'breeds', entidade: 'breed', versionado: false },
  'coat-colors': { chave: 'coatColors', entidade: 'coat_color', versionado: false },
  vaccines: { chave: 'vaccines', entidade: 'vaccine', versionado: false },
  foods: { chave: 'foods', entidade: 'food', versionado: false },
  'reference-ranges': { chave: 'referenceRanges', entidade: 'reference_range', versionado: true },
  'hard-limits': { chave: 'hardLimits', entidade: 'hard_limit', versionado: true },
  'alert-rules': { chave: 'alertRules', entidade: 'alert_rule', versionado: true },
}
const PROTEGIDOS = ['id', 'version', 'ruleVersion', 'retiredAt', 'validated', 'validatedBy', 'validatedAt', 'active']

function catalogoDe(nome: string): (typeof CATALOGOS)[string] {
  const c = CATALOGOS[nome]
  if (!c) throw naoEncontrado()
  return c
}
const linhas = (b: Banco, nome: string): Linha[] => b.catalogo[catalogoDe(nome).chave] as Linha[]
function linhaOuErro(b: Banco, nome: string, id: string): Linha {
  const l = linhas(b, nome).find((x) => x.id === id)
  if (!l) throw naoEncontrado()
  return l
}

function criarLinha(c: Ctx, nome: string, corpo: Record<string, any>): Linha {
  const cat = catalogoDe(nome)
  const code = typeof corpo.code === 'string' ? corpo.code.trim() : ''
  if (!code) throw invalido([campoObrigatorio('code')])
  const lista = linhas(c.b, nome)
  if (lista.some((x) => x.code === code && x.active !== false)) {
    throw new ProblemaDemo(409, 'code-already-used', 'Código em uso', 'Já existe um item ativo com este código.', [{ field: 'code', code: 'UNIQUE', message: 'Código já usado.' }])
  }
  const base: Record<string, any> = { ...corpo }
  for (const p of PROTEGIDOS) delete base[p]
  if (Array.isArray(base.doses)) base.doses = base.doses.map((d: any) => ({ ...d, id: d.id ?? idNovo() }))
  const nova = {
    ...base,
    id: typeof corpo.id === 'string' && corpo.id ? corpo.id : idNovo(),
    code,
    active: true,
    version: 1,
    ...(cat.versionado ? { ruleVersion: 1 } : {}),
    retiredAt: null,
    validated: false,
    validatedBy: null,
    validatedAt: null,
  } as Linha
  lista.push(nova)
  c.b.versaoCatalogo++
  aud(c, 'CREATE', cat.entidade, nova.id, null, { code })
  return nova
}

/** K4: catálogo versionado cria a próxima versão e retira a anterior; os demais alteram no lugar. */
function editarLinha(c: Ctx, nome: string, id: string, corpo: Record<string, any>): { linha: Linha; novaVersao: boolean } {
  const cat = catalogoDe(nome)
  const antiga = linhaOuErro(c.b, nome, id)
  const patch: Record<string, any> = { ...corpo }
  for (const p of PROTEGIDOS) delete patch[p]
  delete patch.baseVersion
  if (Array.isArray(patch.doses)) patch.doses = patch.doses.map((d: any) => ({ ...d, id: d.id ?? idNovo() }))
  if (cat.versionado) {
    if (antiga.retiredAt) throw new ProblemaDemo(409, 'catalog-row-retired', 'Versão retirada', 'Esta versão já foi retirada. Edite a versão vigente.')
    const nova = {
      ...antiga,
      ...patch,
      id: idNovo(),
      version: 1,
      ruleVersion: Number(antiga.ruleVersion ?? 1) + 1,
      active: true,
      retiredAt: null,
      validated: false,
      validatedBy: null,
      validatedAt: null,
    } as Linha
    antiga.active = false
    antiga.retiredAt = iso(c.agora)
    linhas(c.b, nome).push(nova)
    c.b.versaoCatalogo++
    aud(c, 'UPDATE', cat.entidade, nova.id, null, { code: nova.code, ruleVersion: nova.ruleVersion })
    return { linha: nova, novaVersao: true }
  }
  Object.assign(antiga, patch)
  antiga.version = Number(antiga.version ?? 1) + 1
  c.b.versaoCatalogo++
  aud(c, 'UPDATE', cat.entidade, antiga.id, null, { code: antiga.code })
  return { linha: antiga, novaVersao: false }
}

// ---------------------------------------------------------------- exportação para dados

const sha = (semente: string): string => `${idDet(`${semente}:a`)}${idDet(`${semente}:b`)}`.replace(/-/g, '')

// ---------------------------------------------------------------- rotas

export const rotasAdmin = [
  // ----- usuários (U1 a U6)
  A('GET', '/users', (c) => {
    const t = termoDe(c.q)
    const perfil = c.q.texto('profile')
    const status = c.q.texto('status')
    const empresa = c.q.texto('companyId')
    let lista = c.b.users.filter((u) => (!perfil || u.profile === perfil) && (!status || u.status === status) && (!empresa || u.companyIds.includes(empresa)))
    if (t) lista = lista.filter((u) => contem(u.name, t) || contem(u.email, t))
    lista = (c.q.texto('sort') ?? 'name') === '-createdAt' ? [...lista].reverse() : [...lista].sort((x, y) => x.name.localeCompare(y.name, 'pt-BR'))
    const pg = paginar(lista, c.q)
    return { ...pg, items: pg.items.map((u) => dtoUsuario(c.b, u)) }
  }),
  A('GET', '/users/:id', (c) => dtoUsuario(c.b, usuarioOuErro(c.b, c.p[0]))),
  A('POST', '/users', (c) => {
    const k = c.corpo
    const erros: FieldError[] = []
    if (!k.name || String(k.name).trim().length < 2) erros.push({ field: 'name', code: 'REQUIRED', message: 'Informe o nome.' })
    if (!k.email || !EMAIL.test(k.email)) erros.push({ field: 'email', code: 'INVALID_FORMAT', message: 'E-mail inválido.' })
    if (!PERFIS.includes(k.profile)) erros.push({ field: 'profile', code: 'INVALID_VALUE', message: 'Perfil inválido.' })
    if (k.profile === 'TUTOR' && k.tutorId && !c.b.tutors.some((t) => t.id === k.tutorId)) erros.push({ field: 'tutorId', code: 'NOT_FOUND', message: 'Tutor não encontrado.' })
    if (erros.length) throw invalido(erros)
    validarVinculos(c.b, k.companyIds ?? [], k.addressIds ?? [])
    emailLivre(c.b, k.email, null)
    const u: UsuarioRec = {
      id: idDe(k),
      name: String(k.name).trim(),
      email: String(k.email).trim().toLowerCase(),
      profile: k.profile,
      status: 'ACTIVE',
      tutorId: k.profile === 'TUTOR' ? (k.tutorId ?? null) : null,
      companyIds: k.profile === 'ADMIN' ? [] : (k.companyIds ?? []),
      addressIds: k.profile === 'ADMIN' ? [] : (k.addressIds ?? []),
      lastLoginAt: null,
      version: 1,
    }
    c.b.users.push(u)
    aud(c, 'CREATE', 'app_user', u.id, null, { email: u.email, perfil: u.profile })
    return criado(dtoUsuario(c.b, u))
  }),
  A('PATCH', '/users/:id', (c) => {
    const u = usuarioOuErro(c.b, c.p[0])
    const k = c.corpo
    if (k.email !== undefined) {
      if (!EMAIL.test(k.email)) throw invalido([{ field: 'email', code: 'INVALID_FORMAT', message: 'E-mail inválido.' }])
      emailLivre(c.b, k.email, u.id)
      u.email = k.email.trim().toLowerCase()
    }
    if (k.name !== undefined && String(k.name).trim().length >= 2) u.name = String(k.name).trim()
    if (k.status !== undefined && ['ACTIVE', 'INACTIVE'].includes(k.status)) {
      if (u.id === c.u.id && k.status === 'INACTIVE') throw new ProblemaDemo(422, 'cannot-delete-self', 'Operação inválida', 'Você não pode inativar o próprio usuário.')
      u.status = k.status
    }
    if (k.tutorId !== undefined) u.tutorId = k.tutorId || null
    u.version++
    aud(c, 'UPDATE', 'app_user', u.id, null, { campos: Object.keys(k).filter((x) => x !== 'baseVersion') })
    return dtoUsuario(c.b, u)
  }),
  A('DELETE', '/users/:id', (c) => {
    const u = usuarioOuErro(c.b, c.p[0])
    if (u.id === c.u.id) throw new ProblemaDemo(422, 'cannot-delete-self', 'Operação inválida', 'Você não pode inativar o próprio usuário.')
    u.status = 'INACTIVE'
    u.version++
    aud(c, 'DELETE', 'app_user', u.id)
    return semConteudo()
  }),
  A('PUT', '/users/:id/links', (c) => {
    const u = usuarioOuErro(c.b, c.p[0])
    validarVinculos(c.b, c.corpo.companyIds, c.corpo.addressIds)
    if (u.profile !== 'ADMIN') {
      u.companyIds = c.corpo.companyIds
      u.addressIds = c.corpo.addressIds
    }
    u.version++
    aud(c, 'UPDATE', 'app_user', u.id, null, { vinculos: true })
    return dtoUsuario(c.b, u)
  }),

  // ----- empresas (C1 a C5)
  A('GET', '/companies', (c) => {
    const t = termoDe(c.q)
    const status = c.q.texto('status')
    const lista = c.b.companies
      .filter((x) => !status || x.status === status)
      .filter((x) => !t || contem(x.legalName, t) || contem(x.tradeName, t) || contem(x.documentNumber, t))
      .sort((x, y) => x.legalName.localeCompare(y.legalName, 'pt-BR'))
    return paginar(lista, c.q)
  }),
  A('GET', '/companies/:id', (c) => {
    const x = c.b.companies.find((e) => e.id === c.p[0])
    if (!x) throw naoEncontrado()
    return { ...x, addresses: c.b.addresses.filter((a) => a.companyId === x.id) }
  }),
  A('POST', '/companies', (c) => {
    const k = c.corpo
    if (!k.legalName || !String(k.legalName).trim()) throw invalido([campoObrigatorio('legalName')])
    if (k.contactEmail && !EMAIL.test(k.contactEmail)) throw invalido([{ field: 'contactEmail', code: 'INVALID_FORMAT', message: 'E-mail inválido.' }])
    const x: CompanyDto = {
      id: idDe(k),
      legalName: String(k.legalName).trim(),
      tradeName: k.tradeName || null,
      documentType: k.documentType || null,
      documentNumber: k.documentNumber || null,
      contactEmail: k.contactEmail || null,
      contactPhone: k.contactPhone || null,
      status: 'ACTIVE',
      version: 1,
    }
    c.b.companies.push(x)
    aud(c, 'CREATE', 'company', x.id, null, { legalName: x.legalName })
    return criado(x)
  }),
  A('PATCH', '/companies/:id', (c) => {
    const x = c.b.companies.find((e) => e.id === c.p[0])
    if (!x) throw naoEncontrado()
    for (const campo of ['legalName', 'tradeName', 'documentType', 'documentNumber', 'contactEmail', 'contactPhone', 'status'] as const) {
      if (c.corpo[campo] !== undefined) (x as any)[campo] = c.corpo[campo] === '' ? null : c.corpo[campo]
    }
    x.version++
    aud(c, 'UPDATE', 'company', x.id, null, { campos: Object.keys(c.corpo).filter((k) => k !== 'baseVersion') })
    return x
  }),
  A('DELETE', '/companies/:id', (c) => {
    const x = c.b.companies.find((e) => e.id === c.p[0])
    if (!x) throw naoEncontrado()
    if (c.b.addresses.some((a) => a.companyId === x.id && a.status === 'ACTIVE')) throw new ProblemaDemo(422, 'company-has-active-addresses', 'Empresa com endereços ativos', 'Inative os endereços da empresa antes de inativá-la.')
    x.status = 'INACTIVE'
    x.version++
    aud(c, 'DELETE', 'company', x.id)
    return semConteudo()
  }),

  // ----- endereços (D1 a D5)
  A('GET', '/addresses', (c) => {
    const t = termoDe(c.q)
    const empresa = c.q.texto('companyId')
    const tipo = c.q.texto('type')
    const status = c.q.texto('status')
    const lista = c.b.addresses
      .filter((x) => (!empresa || x.companyId === empresa) && (!tipo || x.type === tipo) && (!status || x.status === status))
      .filter((x) => !t || contem(x.name, t) || contem(x.city, t) || contem(x.street, t))
      .sort((x, y) => x.name.localeCompare(y.name, 'pt-BR'))
    return paginar(lista, c.q)
  }),
  A('GET', '/addresses/:id', (c) => c.b.addresses.find((e) => e.id === c.p[0]) ?? ((): never => { throw naoEncontrado() })()),
  A('POST', '/addresses', (c) => {
    const k = c.corpo
    const erros: FieldError[] = ['companyId', 'name', 'city', 'state'].filter((f) => !k[f] || !String(k[f]).trim()).map(campoObrigatorio)
    if (erros.length) throw invalido(erros)
    if (!c.b.companies.some((x) => x.id === k.companyId)) throw invalido([{ field: 'companyId', code: 'NOT_FOUND', message: 'Empresa não encontrada.' }])
    const x: AddressDto = {
      id: idDe(k),
      companyId: k.companyId,
      name: String(k.name).trim(),
      type: k.type ?? 'OTHER',
      street: k.street || null,
      number: k.number || null,
      complement: k.complement || null,
      district: k.district || null,
      city: String(k.city).trim(),
      state: String(k.state).trim(),
      country: k.country || 'Brasil',
      postalCode: k.postalCode || null,
      latitude: typeof k.latitude === 'number' ? k.latitude : null,
      longitude: typeof k.longitude === 'number' ? k.longitude : null,
      status: 'ACTIVE',
      version: 1,
    }
    c.b.addresses.push(x)
    aud(c, 'CREATE', 'address', x.id, x.id, { name: x.name })
    return criado(x)
  }),
  A('PATCH', '/addresses/:id', (c) => {
    const x = c.b.addresses.find((e) => e.id === c.p[0])
    if (!x) throw naoEncontrado()
    for (const campo of ['name', 'type', 'street', 'number', 'complement', 'district', 'city', 'state', 'country', 'postalCode', 'latitude', 'longitude', 'status'] as const) {
      if (c.corpo[campo] !== undefined) (x as any)[campo] = c.corpo[campo] === '' ? null : c.corpo[campo]
    }
    x.version++
    aud(c, 'UPDATE', 'address', x.id, x.id, { campos: Object.keys(c.corpo).filter((k) => k !== 'baseVersion') })
    return x
  }),
  A('DELETE', '/addresses/:id', (c) => {
    const x = c.b.addresses.find((e) => e.id === c.p[0])
    if (!x) throw naoEncontrado()
    if (c.b.animals.some((a) => a.addressId === x.id && a.status === 'ACTIVE')) throw new ProblemaDemo(422, 'address-has-active-animals', 'Endereço com animais ativos', 'Transfira ou inative os animais deste endereço antes de inativá-lo.')
    x.status = 'INACTIVE'
    x.version++
    aud(c, 'DELETE', 'address', x.id, x.id)
    return semConteudo()
  }),

  // ----- catálogos (K1 a K6)
  A('GET', '/catalogs/:nome', (c) => {
    const t = termoDe(c.q)
    const especie = c.q.texto('speciesId')
    const ativo = c.q.logico('active')
    const validado = c.q.logico('validated')
    const retiradas = c.q.logico('includeRetired') === true
    const lista = linhas(c.b, c.p[0])
      .filter((x) => (ativo === undefined ? retiradas || !x.retiredAt : (x.active !== false) === ativo))
      .filter((x) => !especie || x.speciesId === especie)
      .filter((x) => validado === undefined || !!x.validated === validado)
      .filter((x) => !t || contem(x.code, t) || contem(x.name, t) || contem(x.description, t))
      .sort((x, y) => x.code.localeCompare(y.code) || Number(y.ruleVersion ?? 0) - Number(x.ruleVersion ?? 0))
    return paginar(lista, c.q)
  }),
  A('GET', '/catalogs/:nome/:id', (c) => linhaOuErro(c.b, c.p[0], c.p[1])),
  A('POST', '/catalogs/:nome', (c) => criado(criarLinha(c, c.p[0], c.corpo))),
  A('PATCH', '/catalogs/:nome/:id', (c) => {
    const r = editarLinha(c, c.p[0], c.p[1], c.corpo)
    return r.novaVersao ? criado(r.linha) : r.linha
  }),
  A('DELETE', '/catalogs/:nome/:id', (c) => {
    const l = linhaOuErro(c.b, c.p[0], c.p[1])
    l.active = false
    l.retiredAt = iso(c.agora)
    c.b.versaoCatalogo++
    aud(c, 'DELETE', catalogoDe(c.p[0]).entidade, l.id, null, { code: l.code })
    return semConteudo()
  }),
  A('POST', '/catalogs/:nome/:id/validate', (c) => {
    const l = linhaOuErro(c.b, c.p[0], c.p[1])
    l.validated = true
    l.validatedBy = autorRef(c.b, c.u.id)
    l.validatedAt = iso(c.agora)
    c.b.versaoCatalogo++
    aud(c, 'VALIDATE', catalogoDe(c.p[0]).entidade, l.id, null, { code: l.code })
    return l
  }),

  // ----- sugestões (K7, K8)
  A('GET', '/catalog-suggestions', (c) => {
    const status = c.q.texto('status') ?? 'PENDING'
    const catalogo = c.q.texto('catalog')
    const lista = c.b.suggestions.filter((s) => s.status === status && (!catalogo || s.catalog === catalogo)).sort((x, y) => y.createdAt.localeCompare(x.createdAt))
    return paginar(lista, c.q)
  }),
  A('POST', '/catalog-suggestions/:id/review', (c) => {
    const s = c.b.suggestions.find((x) => x.id === c.p[0])
    if (!s) throw naoEncontrado()
    if (s.status !== 'PENDING') throw new ProblemaDemo(422, 'suggestion-already-reviewed', 'Sugestão já revisada', 'Esta sugestão já foi revisada.')
    const decisao = c.corpo.decision
    if (decisao !== 'ACCEPT' && decisao !== 'REJECT') throw invalido([{ field: 'decision', code: 'INVALID_VALUE', message: 'Decisão inválida.' }])
    const nota = typeof c.corpo.reviewNote === 'string' ? c.corpo.reviewNote.trim() : ''
    if (decisao === 'REJECT' && !nota) throw invalido([{ field: 'reviewNote', code: 'REQUIRED', message: 'Informe o motivo da rejeição.' }])
    if (decisao === 'ACCEPT') {
      if (s.targetId) editarLinha(c, s.catalog, s.targetId, s.payload)
      else criarLinha(c, s.catalog, s.payload)
    }
    s.status = decisao === 'ACCEPT' ? 'ACCEPTED' : 'REJECTED'
    s.reviewedBy = autorRef(c.b, c.u.id)
    s.reviewedAt = iso(c.agora)
    s.reviewNote = nota || null
    aud(c, 'STATE_CHANGE', 'catalog_suggestion', s.id, null, { decisao })
    return s
  }),

  // ----- auditoria (L1)
  A('GET', '/audit-log', (c) => {
    const entidade = c.q.texto('entity')
    const entidadeId = c.q.texto('entityId')
    const ator = c.q.texto('actorUserId')
    const acao = c.q.texto('action')
    const endereco = c.q.texto('addressId')
    const de = c.q.texto('from')
    const ate = c.q.texto('to')
    const lista: AuditLogEntryDto[] = c.b.audit.filter(
      (e) =>
        (!entidade || e.entity === entidade) &&
        (!entidadeId || e.entityId === entidadeId) &&
        (!ator || e.actor?.id === ator) &&
        (!acao || e.action === acao) &&
        (!endereco || e.addressId === endereco) &&
        (!de || Date.parse(e.occurredAt) >= Date.parse(de)) &&
        (!ate || Date.parse(e.occurredAt) <= Date.parse(ate)),
    )
    return paginar(lista, c.q, 50)
  }),

  // ----- LGPD (P1, P2)
  A('GET', '/tutors/:id/personal-data', (c) => {
    aud(c, 'EXPORT', 'tutor', c.p[0])
    return dadosPessoais(c.b, c.p[0], c.agora)
  }),
  A('POST', '/tutors/:id/anonymize', (c) => {
    const t = c.b.tutors.find((x) => x.id === c.p[0])
    if (!t) throw naoEncontrado()
    if (c.corpo.confirmation !== 'ANONIMIZAR') throw invalido([{ field: 'confirmation', code: 'INVALID_VALUE', message: 'Digite ANONIMIZAR para confirmar.' }])
    if (!c.corpo.reason || String(c.corpo.reason).trim().length < 5) throw invalido([{ field: 'reason', code: 'REQUIRED', message: 'Informe o motivo (mínimo de 5 caracteres).' }])
    if (t.anonymized) throw new ProblemaDemo(422, 'tutor-anonymized', 'Tutor anonimizado', 'Este tutor já foi anonimizado.')
    t.name = 'Tutor anonimizado'
    t.phone = null
    t.email = null
    t.anonymized = true
    t.version++
    const usuario = c.b.users.find((u) => u.tutorId === t.id)
    if (usuario) {
      usuario.status = 'INACTIVE'
      usuario.name = 'Usuário anonimizado'
      usuario.version++
    }
    aud(c, 'ANONYMIZE', 'tutor', t.id, null, { motivo: String(c.corpo.reason).trim() })
    return { tutorId: t.id, anonymizedAt: iso(c.agora), userDeactivated: !!usuario }
  }),

  // ----- exportação para dados (X1 a X3)
  A('POST', '/data-export-runs', (c) => {
    const b = c.b
    const contagens: Record<string, number> = {
      animals: b.animals.length,
      encounters: b.encounters.length,
      measurements: b.measurements.length,
      vaccinations: b.vaccinations.length,
      reproductive_events: b.reproEvents.length,
      feeding_executions: b.executions.length,
      alerts: b.alerts.length,
    }
    const total = Object.values(contagens).reduce((s, v) => s + v, 0)
    const anterior = [...b.exportRuns].sort((x, y) => y.startedAt.localeCompare(x.startedAt))[0]
    const de = anterior?.toServerSeq ?? 0
    const dia = dataLocal(c.agora).replace(/-/g, '')
    const id = idNovo()
    const run: DataExportRunDto = {
      id,
      trigger: 'MANUAL',
      triggeredBy: autorRef(b, c.u.id),
      status: 'SUCCEEDED',
      fromServerSeq: de,
      toServerSeq: de + total,
      startedAt: iso(c.agora),
      finishedAt: iso(new Date(c.agora.getTime() + 2_000)),
      rowCounts: contagens,
      files: Object.entries(contagens).map(([entity, rows]) => ({ entity, path: `exports/${dia}/${entity}.csv`, rows, sha256: sha(`${id}:${entity}`) })),
      errorMessage: null,
    }
    b.exportRuns.unshift(run)
    aud(c, 'CREATE', 'data_export_run', run.id)
    return criado(run)
  }),
  A('GET', '/data-export-runs', (c) => {
    const status = c.q.texto('status')
    const de = c.q.texto('from')
    const ate = c.q.texto('to')
    const lista = c.b.exportRuns
      .filter((r) => (!status || r.status === status) && (!de || Date.parse(r.startedAt) >= Date.parse(de)) && (!ate || Date.parse(r.startedAt) <= Date.parse(ate)))
      .sort((x, y) => y.startedAt.localeCompare(x.startedAt))
    return paginar(lista, c.q)
  }),
  A('GET', '/data-export-runs/:id', (c) => c.b.exportRuns.find((r) => r.id === c.p[0]) ?? ((): never => { throw naoEncontrado() })()),

  // ----- portal: pacote de catálogos e sugestões (W3, W4)
  W('GET', '/catalogs', (c) => {
    const versao = c.q.numero('version')
    if (versao !== undefined && versao === c.b.versaoCatalogo) return { version: c.b.versaoCatalogo, upToDate: true }
    const ativas = (k: keyof CatalogoEditavel): Linha[] => (c.b.catalogo[k] as Linha[]).filter((x) => x.active !== false)
    return {
      version: c.b.versaoCatalogo,
      upToDate: false,
      species: ativas('species'),
      breeds: ativas('breeds'),
      coatColors: ativas('coatColors'),
      vaccines: ativas('vaccines'),
      foods: ativas('foods'),
      referenceRanges: ativas('referenceRanges'),
      hardLimits: ativas('hardLimits'),
      alertRules: ativas('alertRules'),
      ...leituraCatalogo(),
    }
  }),
  W('POST', '/catalog-suggestions', (c) => {
    exigir(c.u, 'VET')
    const k = c.corpo
    const erros: FieldError[] = []
    if (!CATALOGOS[k.catalog]) erros.push({ field: 'catalog', code: 'INVALID_VALUE', message: 'Catálogo inválido.' })
    if (!k.payload || typeof k.payload !== 'object') erros.push(campoObrigatorio('payload'))
    if (!k.justification || !String(k.justification).trim()) erros.push(campoObrigatorio('justification'))
    if (erros.length) throw invalido(erros)
    const s: CatalogSuggestionDto = {
      id: idNovo(),
      catalog: k.catalog,
      targetId: k.targetId ?? null,
      payload: k.payload,
      justification: String(k.justification).trim(),
      status: 'PENDING',
      suggestedBy: autorRef(c.b, c.u.id),
      createdAt: iso(c.agora),
      reviewedBy: null,
      reviewedAt: null,
      reviewNote: null,
    }
    c.b.suggestions.unshift(s)
    aud(c, 'CREATE', 'catalog_suggestion', s.id, null, { catalogo: s.catalog })
    return criado(s)
  }),
]
