/** Modelo do formulário de animal e conversão para os pedidos N3/N4 (contratos §6.4). Puro e testável. */
import type { AnimalCreateRequest, AnimalDetail, BreedKind, Sexo, SituacaoAnimal, TipoIdentificador } from '@/types/animal'
import type { FieldError } from '@/types/api'

export interface FormAnimal {
  name: string
  speciesId: string
  breedKind: BreedKind
  breedId: string
  breedOriginIds: string[]
  sex: Sexo
  birthDate: string
  birthDateEstimated: boolean
  coatColorId: string
  coatPattern: string
  hairType: string
  markingsDescription: string
  tutorId: string
  addressId: string
  motherId: string
  fatherId: string
  motherExternalName: string
  motherExternalRegistry: string
  fatherExternalName: string
  fatherExternalRegistry: string
  status: SituacaoAnimal
}

/** Campos como a API os conhece (chaves do `AnimalPatchRequest`); `null` = vazio. */
export type CamposApi = {
  name: string
  breedKind: BreedKind
  breedId: string | null
  breedOriginIds: string[]
  sex: Sexo
  birthDate: string | null
  birthDateEstimated: boolean
  coatColorId: string | null
  coatPattern: string | null
  hairType: string | null
  markingsDescription: string | null
  tutorId: string | null
  addressId: string
  motherId: string | null
  fatherId: string | null
  motherExternal: { name: string; registry?: string } | null
  fatherExternal: { name: string; registry?: string } | null
  status: SituacaoAnimal
}

export type ChaveCampoApi = keyof CamposApi

export const ROTULO_CAMPO_ANIMAL: Record<ChaveCampoApi, string> = {
  name: 'Nome',
  breedKind: 'Tipo de raça',
  breedId: 'Raça',
  breedOriginIds: 'Raças do cruzamento',
  sex: 'Sexo',
  birthDate: 'Nascimento',
  birthDateEstimated: 'Nascimento estimado',
  coatColorId: 'Cor da pelagem',
  coatPattern: 'Padrão da pelagem',
  hairType: 'Tipo de pelo',
  markingsDescription: 'Resenha',
  tutorId: 'Tutor',
  addressId: 'Local',
  motherId: 'Mãe',
  fatherId: 'Pai',
  motherExternal: 'Mãe (externa)',
  fatherExternal: 'Pai (externo)',
  status: 'Situação',
}

export function formVazio(): FormAnimal {
  return {
    name: '',
    speciesId: '',
    breedKind: 'DEFINED',
    breedId: '',
    breedOriginIds: [],
    sex: 'UNKNOWN',
    birthDate: '',
    birthDateEstimated: false,
    coatColorId: '',
    coatPattern: '',
    hairType: '',
    markingsDescription: '',
    tutorId: '',
    addressId: '',
    motherId: '',
    fatherId: '',
    motherExternalName: '',
    motherExternalRegistry: '',
    fatherExternalName: '',
    fatherExternalRegistry: '',
    status: 'ACTIVE',
  }
}

export function formDeAnimal(a: AnimalDetail): FormAnimal {
  return {
    name: a.name,
    speciesId: a.species.id,
    breedKind: a.breedKind,
    breedId: a.breed?.id ?? '',
    breedOriginIds: a.breedOrigins.map((b) => b.id),
    sex: a.sex,
    birthDate: a.birthDate ?? '',
    birthDateEstimated: a.birthDateEstimated,
    coatColorId: '',
    coatPattern: a.coat.pattern ?? '',
    hairType: a.coat.hairType ?? '',
    markingsDescription: a.coat.markingsDescription ?? '',
    tutorId: a.tutor?.id ?? '',
    addressId: a.address.id,
    motherId: a.mother?.id ?? '',
    fatherId: a.father?.id ?? '',
    motherExternalName: a.motherExternal?.name ?? '',
    motherExternalRegistry: a.motherExternal?.registry ?? '',
    fatherExternalName: a.fatherExternal?.name ?? '',
    fatherExternalRegistry: a.fatherExternal?.registry ?? '',
    status: a.status,
  }
}

const vazioParaNulo = (s: string): string | null => (s.trim() === '' ? null : s.trim())

function externo(nome: string, registro: string): { name: string; registry?: string } | null {
  const n = nome.trim()
  if (!n) return null
  const r = registro.trim()
  return r ? { name: n, registry: r } : { name: n }
}

/** `coatColorId` não vem no `AnimalDetail` (só `coat.color`); `corAtual` carrega o id resolvido pelo catálogo. */
export function camposApi(f: FormAnimal): CamposApi {
  const cruzamento = f.breedKind === 'CROSSBREED'
  return {
    name: f.name.trim(),
    breedKind: f.breedKind,
    breedId: f.breedKind === 'DEFINED' ? vazioParaNulo(f.breedId) : null,
    breedOriginIds: cruzamento ? [...f.breedOriginIds].sort() : [],
    sex: f.sex,
    birthDate: vazioParaNulo(f.birthDate),
    birthDateEstimated: f.birthDate ? f.birthDateEstimated : false,
    coatColorId: vazioParaNulo(f.coatColorId),
    coatPattern: vazioParaNulo(f.coatPattern),
    hairType: vazioParaNulo(f.hairType),
    markingsDescription: vazioParaNulo(f.markingsDescription),
    tutorId: vazioParaNulo(f.tutorId),
    addressId: f.addressId,
    motherId: vazioParaNulo(f.motherId),
    fatherId: vazioParaNulo(f.fatherId),
    motherExternal: f.motherId ? null : externo(f.motherExternalName, f.motherExternalRegistry),
    fatherExternal: f.fatherId ? null : externo(f.fatherExternalName, f.fatherExternalRegistry),
    status: f.status,
  }
}

/** Campos que mudaram (para o PATCH). Valores iguais por conteúdo não entram. */
export function diffAnimal(original: CamposApi, atual: CamposApi): Partial<CamposApi> {
  const saida: Record<string, unknown> = {}
  for (const k of Object.keys(atual) as ChaveCampoApi[]) {
    if (JSON.stringify(original[k]) !== JSON.stringify(atual[k])) saida[k] = atual[k]
  }
  return saida as Partial<CamposApi>
}

export interface IdentificadorForm {
  type: TipoIdentificador
  value: string
  appliedAt: string
}

/** Corpo do N3. Tutor força `tutorId` no servidor, então não é enviado por ele. */
export function corpoCriacao(f: FormAnimal, identificadores: IdentificadorForm[], opcoes: { id?: string; enviarTutor: boolean }): AnimalCreateRequest {
  const c = camposApi(f)
  const corpo: AnimalCreateRequest = {
    ...(opcoes.id ? { id: opcoes.id } : {}),
    name: c.name,
    speciesId: f.speciesId,
    breedKind: c.breedKind,
    sex: c.sex,
    addressId: c.addressId,
  }
  if (c.breedId) corpo.breedId = c.breedId
  if (c.breedOriginIds.length) corpo.breedOriginIds = c.breedOriginIds
  if (c.birthDate) {
    corpo.birthDate = c.birthDate
    corpo.birthDateEstimated = c.birthDateEstimated
  }
  if (c.coatColorId) corpo.coatColorId = c.coatColorId
  if (c.coatPattern) corpo.coatPattern = c.coatPattern
  if (c.hairType) corpo.hairType = c.hairType
  if (c.markingsDescription) corpo.markingsDescription = c.markingsDescription
  if (opcoes.enviarTutor && c.tutorId) corpo.tutorId = c.tutorId
  if (c.motherId) corpo.motherId = c.motherId
  if (c.fatherId) corpo.fatherId = c.fatherId
  if (c.motherExternal) corpo.motherExternal = c.motherExternal
  if (c.fatherExternal) corpo.fatherExternal = c.fatherExternal
  const ids = identificadores.filter((i) => i.value.trim() !== '').map((i) => ({ type: i.type, value: i.value.trim(), ...(i.appliedAt ? { appliedAt: i.appliedAt } : {}) }))
  if (ids.length) corpo.identifiers = ids
  return corpo
}

// ---------------------------------------------------------------- datas e identificadores

const p2 = (n: number): string => String(n).padStart(2, '0')

/** Data de nascimento estimada a partir de idade aproximada (anos e meses) em relação a `hoje` (AAAA-MM-DD). */
export function dataPorIdade(anos: number, meses: number, hoje: string): string {
  const [a, m, d] = hoje.split('-').map(Number)
  const total = a * 12 + (m - 1) - (Math.max(anos, 0) * 12 + Math.max(meses, 0))
  const ano = Math.floor(total / 12)
  const mes = (total % 12) + 1
  const ultimo = new Date(Date.UTC(ano, mes, 0)).getUTCDate()
  return `${ano}-${p2(mes)}-${p2(Math.min(d, ultimo))}`
}

/** Idade aproximada (anos e meses completos) de uma data de nascimento. */
export function idadeDeData(nascimento: string, hoje: string): { anos: number; meses: number } {
  const [a, m, d] = nascimento.split('-').map(Number)
  const [ha, hm, hd] = hoje.split('-').map(Number)
  let total = (ha - a) * 12 + (hm - m)
  if (hd < d) total -= 1
  total = Math.max(total, 0)
  return { anos: Math.floor(total / 12), meses: total % 12 }
}

/** Microchip e SISBOV têm 15 dígitos (contratos §6.4). Devolve a mensagem de erro ou null. */
export function validarIdentificador(tipo: TipoIdentificador, valor: string): string | null {
  const v = valor.trim()
  if (v === '') return null
  if ((tipo === 'MICROCHIP' || tipo === 'SISBOV') && !/^\d{15}$/.test(v)) return 'Informe 15 dígitos, só números.'
  return null
}

/** Mapeia `identifiers[i].value` (409 `identifier-already-used`, 400 `INVALID_FORMAT`) para o índice da linha. */
export function errosPorIdentificador(erros: FieldError[]): Map<number, string> {
  const mapa = new Map<number, string>()
  for (const e of erros) {
    const m = /^identifiers\[(\d+)\]/.exec(e.field)
    if (m && !mapa.has(Number(m[1]))) mapa.set(Number(m[1]), e.message)
  }
  return mapa
}

/** Campos citados em um 409 `field-conflict` que a interface sabe nomear. */
export function camposEmConflito(erros: FieldError[]): ChaveCampoApi[] {
  const vistos = new Set<ChaveCampoApi>()
  for (const e of erros) {
    const base = e.field.replace(/\[.*$/, '').replace(/\..*$/, '') as ChaveCampoApi
    if (base in ROTULO_CAMPO_ANIMAL) vistos.add(base)
  }
  return [...vistos]
}

// ---------------------------------------------------------------- conflito de edição (ADR-009)

export interface ConflitoCampo {
  campo: ChaveCampoApi
  rotulo: string
  /** Valor atual do servidor (`rejectedValue` do erro), só para campos de texto simples; nulo = "alterado por outra pessoa". */
  valorServidor: string | null
  /** O que o usuário digitou, nos mesmos campos simples. */
  seuValor: string | null
}

const CAMPOS_SIMPLES: ChaveCampoApi[] = ['name', 'sex', 'birthDate', 'birthDateEstimated', 'coatPattern', 'hairType', 'markingsDescription', 'status', 'breedKind']
const ROTULO_VALOR: Record<string, string> = {
  MALE: 'Macho',
  FEMALE: 'Fêmea',
  UNKNOWN: 'Indefinido',
  ACTIVE: 'Ativo',
  INACTIVE: 'Inativo',
  DECEASED: 'Óbito',
  DEFINED: 'Raça definida',
  UNDEFINED: 'SRD (sem raça definida)',
  CROSSBREED: 'Cruzamento',
}

function textoSimples(v: unknown): string | null {
  if (v === null || v === undefined || v === '') return '(vazio)'
  if (typeof v === 'boolean') return v ? 'Sim' : 'Não'
  if (typeof v === 'string' || typeof v === 'number') return ROTULO_VALOR[String(v)] ?? String(v)
  return null
}

/** Monta, a partir do 409 `field-conflict`, a lista "campo: seu valor x valor atual" para o usuário decidir. */
export function descreverConflitos(erros: FieldError[], meus: CamposApi): ConflitoCampo[] {
  const lista: ConflitoCampo[] = []
  for (const campo of camposEmConflito(erros)) {
    const erro = erros.find((e) => e.field.replace(/\[.*$/, '').replace(/\..*$/, '') === campo)
    const simples = CAMPOS_SIMPLES.includes(campo)
    lista.push({
      campo,
      rotulo: ROTULO_CAMPO_ANIMAL[campo],
      valorServidor: simples ? textoSimples(erro?.rejectedValue) : null,
      seuValor: simples ? textoSimples(meus[campo]) : null,
    })
  }
  return lista
}
