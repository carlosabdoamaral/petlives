/** Criação e edição de animais no banco simulado (N3, N4, N7). */
import type { AnimalCreateRequest, AnimalPatchRequest } from '@/types/animal'
import type { SourceDevice } from '@/types/api'
import type { AnimalRec, Banco } from './banco'
import { racaLinha, especieLinha } from './refs'
import { ProblemaDemo, dataPura, iso } from './util'

export interface OpcoesAnimal {
  userId: string | null
  agora: Date
  novoId: () => string
  validado: boolean
  origem?: SourceDevice
}

const erro422 = (slug: string, titulo: string, field: string, code: string, message: string): ProblemaDemo =>
  new ProblemaDemo(422, slug, titulo, message, [{ field, code, message }])

/** Regras de genealogia e de identificadores (subconjunto do servidor). */
function validarAnimal(b: Banco, req: Partial<AnimalCreateRequest>, atualId: string | null, especieId: string): void {
  if (req.breedId) {
    const r = racaLinha(b, req.breedId)
    if (!r || r.speciesId !== especieId) throw erro422('breed-species-mismatch', 'Raça incompatível', 'breedId', 'SPECIES_MISMATCH', 'A raça não pertence à espécie do animal.')
  }
  const confere = (id: string | undefined, sexo: 'FEMALE' | 'MALE', campo: string): void => {
    if (!id) return
    if (id === atualId) throw erro422('genealogy-invalid', 'Genealogia inválida', campo, 'SELF_ANCESTOR', 'Um animal não pode ser ancestral de si mesmo.')
    const p = b.animals.find((a) => a.id === id)
    if (!p) return
    if (p.speciesId !== especieId) throw erro422('genealogy-invalid', 'Genealogia inválida', campo, 'SPECIES_MISMATCH', 'O genitor deve ser da mesma espécie.')
    if (p.sex !== 'UNKNOWN' && p.sex !== sexo) throw erro422('genealogy-invalid', 'Genealogia inválida', campo, sexo === 'FEMALE' ? 'MOTHER_NOT_FEMALE' : 'FATHER_NOT_MALE', sexo === 'FEMALE' ? 'A mãe deve ser fêmea.' : 'O pai deve ser macho.')
    if (req.birthDate && p.birthDate && dataPura(req.birthDate) <= dataPura(p.birthDate)) throw erro422('genealogy-invalid', 'Genealogia inválida', 'birthDate', 'BIRTH_BEFORE_PARENT', 'O animal não pode ter nascido antes do genitor.')
  }
  confere(req.motherId, 'FEMALE', 'motherId')
  confere(req.fatherId, 'MALE', 'fatherId')
}

function validarIdentificadores(b: Banco, ids: { type: string; value: string }[], atualId: string | null): void {
  ids.forEach((i, n) => {
    if (i.type === 'MICROCHIP' || i.type === 'SISBOV') {
      if (!/^\d{15}$/.test(i.value)) throw new ProblemaDemo(400, 'validation-error', 'Dados inválidos', 'Microchip e SISBOV têm 15 dígitos.', [{ field: `identifiers[${n}].value`, code: 'INVALID_FORMAT', message: 'Informe 15 dígitos.' }])
      const usado = b.animals.some((a) => a.id !== atualId && a.identifiers.some((x) => x.type === i.type && x.value === i.value && x.status === 'ACTIVE'))
      if (usado) throw new ProblemaDemo(409, 'identifier-already-used', 'Identificador em uso', 'Já existe um animal com este identificador.', [{ field: `identifiers[${n}].value`, code: 'UNIQUE', message: 'Identificador já usado.' }])
    }
  })
}

export function criarAnimalRec(b: Banco, req: AnimalCreateRequest, o: OpcoesAnimal): AnimalRec {
  if (!b.addresses.some((a) => a.id === req.addressId)) throw new ProblemaDemo(404, 'not-found', 'Não encontrado', 'Endereço não encontrado ou fora do seu escopo.')
  if (!especieLinha(b, req.speciesId)) throw new ProblemaDemo(404, 'not-found', 'Não encontrado', 'Espécie não encontrada.')
  const id = req.id ?? o.novoId()
  const existente = b.animals.find((a) => a.id === id)
  if (existente) {
    if (existente.name === req.name) return existente
    throw new ProblemaDemo(409, 'id-already-used', 'Identificador em uso', 'Este id já foi usado com outro conteúdo.')
  }
  validarAnimal(b, req, id, req.speciesId)
  validarIdentificadores(b, req.identifiers ?? [], id)
  const agora = iso(o.agora)
  const rec: AnimalRec = {
    id,
    name: req.name.trim(),
    speciesId: req.speciesId,
    breedId: req.breedKind === 'DEFINED' ? (req.breedId ?? null) : null,
    breedKind: req.breedKind,
    breedOriginIds: req.breedOriginIds ?? [],
    sex: req.sex,
    birthDate: req.birthDate ?? null,
    birthDateEstimated: !!req.birthDateEstimated,
    addressId: req.addressId,
    tutorId: req.tutorId ?? null,
    status: 'ACTIVE',
    coatColorId: req.coatColorId ?? null,
    coatPattern: req.coatPattern ?? null,
    hairType: req.hairType ?? null,
    markingsDescription: req.markingsDescription ?? null,
    identifiers: (req.identifiers ?? []).map((i) => ({ id: o.novoId(), type: i.type, value: i.value, appliedAt: i.appliedAt ?? null, status: 'ACTIVE' as const })),
    motherId: req.motherId ?? null,
    fatherId: req.fatherId ?? null,
    motherExternal: req.motherExternal ? { name: req.motherExternal.name, registry: req.motherExternal.registry ?? null } : null,
    fatherExternal: req.fatherExternal ? { name: req.fatherExternal.name, registry: req.fatherExternal.registry ?? null } : null,
    coatChanges: [],
    validated: o.validado,
    validatedById: o.validado ? o.userId : null,
    validatedAt: o.validado ? agora : null,
    version: 1,
    createdAt: agora,
    updatedAt: agora,
    createdById: o.userId,
  }
  b.animals.push(rec)
  const t = rec.tutorId ? b.tutors.find((x) => x.id === rec.tutorId) : undefined
  if (t) t.animalCount = b.animals.filter((a) => a.tutorId === t.id && a.status !== 'DECEASED').length
  return rec
}

/** N4: aplica só os campos enviados (a demonstração não simula conflito de edição concorrente). */
export function aplicarPatchAnimal(b: Banco, a: AnimalRec, p: AnimalPatchRequest, agora: Date): void {
  validarAnimal(b, p, a.id, a.speciesId)
  const texto = (v: string | null | undefined): string | null => (v === undefined ? null : v === '' ? null : v)
  if (p.name !== undefined) a.name = p.name.trim()
  if (p.breedKind !== undefined) a.breedKind = p.breedKind
  if (p.breedId !== undefined || p.breedKind !== undefined) a.breedId = a.breedKind === 'DEFINED' ? (p.breedId ?? a.breedId) : null
  if (p.breedOriginIds !== undefined) a.breedOriginIds = p.breedOriginIds
  if (p.sex !== undefined) a.sex = p.sex
  if (p.birthDate !== undefined) a.birthDate = texto(p.birthDate)
  if (p.birthDateEstimated !== undefined) a.birthDateEstimated = p.birthDateEstimated
  if (p.coatColorId !== undefined) a.coatColorId = texto(p.coatColorId)
  if (p.coatPattern !== undefined) a.coatPattern = texto(p.coatPattern)
  if (p.hairType !== undefined) a.hairType = texto(p.hairType)
  if (p.markingsDescription !== undefined) a.markingsDescription = texto(p.markingsDescription)
  if (p.tutorId !== undefined) a.tutorId = texto(p.tutorId)
  if (p.addressId !== undefined && b.addresses.some((x) => x.id === p.addressId)) a.addressId = p.addressId
  if (p.motherId !== undefined) a.motherId = texto(p.motherId)
  if (p.fatherId !== undefined) a.fatherId = texto(p.fatherId)
  if (p.motherExternal !== undefined) a.motherExternal = p.motherExternal ? { name: p.motherExternal.name, registry: p.motherExternal.registry ?? null } : null
  if (p.fatherExternal !== undefined) a.fatherExternal = p.fatherExternal ? { name: p.fatherExternal.name, registry: p.fatherExternal.registry ?? null } : null
  if (p.status !== undefined) a.status = p.status
  a.version++
  a.updatedAt = iso(agora)
  for (const t of b.tutors) t.animalCount = b.animals.filter((x) => x.tutorId === t.id && x.status !== 'DECEASED').length
}
