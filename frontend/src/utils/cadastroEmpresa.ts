import type { AddressCreateRequest, AddressDto, AddressPatchRequest, CompanyCreateRequest, CompanyDto, CompanyPatchRequest, TipoDocumento, TipoEndereco } from '@/types/admin'
import type { FieldError } from '@/types/api'

/** Validação e conversão de empresas e endereços (contratos §5.2). O servidor revalida tudo. */

export type ValoresEmpresa = {
  legalName: string
  tradeName: string
  documentType: string
  documentNumber: string
  contactEmail: string
  contactPhone: string
}

export type ValoresEndereco = {
  name: string
  type: string
  postalCode: string
  street: string
  number: string
  complement: string
  district: string
  city: string
  state: string
  country: string
  latitude: number | string | null
  longitude: number | string | null
}

const texto = (v: unknown): string => (typeof v === 'string' ? v.trim() : '')
const ouNulo = (v: unknown): string | null => texto(v) || null
const erro = (field: string, message: string, code = 'INVALID_FORMAT'): FieldError => ({ field, code, message })

export function empresaVazia(): ValoresEmpresa {
  return { legalName: '', tradeName: '', documentType: '', documentNumber: '', contactEmail: '', contactPhone: '' }
}
export function empresaParaValores(c: CompanyDto): ValoresEmpresa {
  return { legalName: c.legalName, tradeName: c.tradeName ?? '', documentType: c.documentType ?? '', documentNumber: c.documentNumber ?? '', contactEmail: c.contactEmail ?? '', contactPhone: c.contactPhone ?? '' }
}

export function validarEmpresa(v: ValoresEmpresa): FieldError[] {
  const e: FieldError[] = []
  if (!texto(v.legalName)) e.push(erro('legalName', 'Informe a razão social ou o nome.', 'REQUIRED'))
  if (texto(v.documentNumber) && !texto(v.documentType)) e.push(erro('documentType', 'Escolha o tipo do documento.', 'REQUIRED'))
  if (texto(v.documentType) && !texto(v.documentNumber)) e.push(erro('documentNumber', 'Informe o número do documento.', 'REQUIRED'))
  if (texto(v.contactEmail) && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(texto(v.contactEmail))) e.push(erro('contactEmail', 'Informe um e-mail válido.'))
  return e
}

export function corpoEmpresa(v: ValoresEmpresa): CompanyCreateRequest {
  return {
    legalName: texto(v.legalName),
    tradeName: ouNulo(v.tradeName),
    documentType: (ouNulo(v.documentType) as TipoDocumento | null),
    documentNumber: ouNulo(v.documentNumber),
    contactEmail: ouNulo(v.contactEmail),
    contactPhone: ouNulo(v.contactPhone),
    status: 'ACTIVE',
  }
}

/** PATCH da empresa: só o que mudou + `baseVersion` (LWW por campo, ADR-009). Vazio se nada mudou. */
export function patchEmpresa(v: ValoresEmpresa, original: CompanyDto): CompanyPatchRequest | null {
  const novo = corpoEmpresa(v)
  const patch: Record<string, unknown> = {}
  for (const k of ['legalName', 'tradeName', 'documentType', 'documentNumber', 'contactEmail', 'contactPhone'] as const) {
    if ((novo[k] ?? null) !== (original[k] ?? null)) patch[k] = novo[k]
  }
  return Object.keys(patch).length === 0 ? null : ({ baseVersion: original.version, ...patch } as CompanyPatchRequest)
}

// ---------------------------------------------------------------- endereços

export function enderecoVazio(): ValoresEndereco {
  return { name: '', type: 'FARM', postalCode: '', street: '', number: '', complement: '', district: '', city: '', state: '', country: 'BR', latitude: null, longitude: null }
}
export function enderecoParaValores(a: AddressDto): ValoresEndereco {
  return {
    name: a.name, type: a.type, postalCode: a.postalCode ?? '', street: a.street ?? '', number: a.number ?? '', complement: a.complement ?? '', district: a.district ?? '',
    city: a.city, state: a.state, country: a.country, latitude: a.latitude, longitude: a.longitude,
  }
}

const numeroOuNulo = (v: number | string | null): number | null | 'invalido' => {
  if (v === null || v === '') return null
  return typeof v === 'number' && Number.isFinite(v) ? v : 'invalido'
}

/** CEP, coordenadas e campos obrigatórios (contratos §5.2: CEP `^\d{5}-?\d{3}$` quando país BR; lat −90..90; long −180..180). */
export function validarEndereco(v: ValoresEndereco): FieldError[] {
  const e: FieldError[] = []
  if (!texto(v.name)) e.push(erro('name', 'Informe um apelido para o endereço.', 'REQUIRED'))
  if (!texto(v.type)) e.push(erro('type', 'Escolha o tipo.', 'REQUIRED'))
  if (!texto(v.city)) e.push(erro('city', 'Informe a cidade.', 'REQUIRED'))
  if (!texto(v.state)) e.push(erro('state', 'Escolha a UF.', 'REQUIRED'))
  if (!texto(v.country)) e.push(erro('country', 'Informe o país.', 'REQUIRED'))
  if (texto(v.country).toUpperCase() === 'BR' && texto(v.postalCode) && !/^\d{5}-?\d{3}$/.test(texto(v.postalCode))) e.push(erro('postalCode', 'CEP no formato 00000-000.'))
  const lat = numeroOuNulo(v.latitude)
  const lon = numeroOuNulo(v.longitude)
  if (lat === 'invalido' || (lat !== null && (lat < -90 || lat > 90))) e.push(erro('latitude', 'Latitude entre −90 e 90.'))
  if (lon === 'invalido' || (lon !== null && (lon < -180 || lon > 180))) e.push(erro('longitude', 'Longitude entre −180 e 180.'))
  if ((lat === null) !== (lon === null) && lat !== 'invalido' && lon !== 'invalido') e.push(erro(lat === null ? 'latitude' : 'longitude', 'Informe latitude e longitude juntas.', 'REQUIRED'))
  return e
}

export function corpoEndereco(v: ValoresEndereco, companyId: string): AddressCreateRequest {
  const lat = numeroOuNulo(v.latitude)
  const lon = numeroOuNulo(v.longitude)
  return {
    companyId,
    name: texto(v.name),
    type: texto(v.type) as TipoEndereco,
    street: ouNulo(v.street),
    number: ouNulo(v.number),
    complement: ouNulo(v.complement),
    district: ouNulo(v.district),
    city: texto(v.city),
    state: texto(v.state).toUpperCase(),
    country: texto(v.country).toUpperCase(),
    postalCode: ouNulo(v.postalCode),
    latitude: lat === 'invalido' ? null : lat,
    longitude: lon === 'invalido' ? null : lon,
    status: 'ACTIVE',
  }
}

export function patchEndereco(v: ValoresEndereco, original: AddressDto): AddressPatchRequest | null {
  const novo = corpoEndereco(v, original.companyId)
  const patch: Record<string, unknown> = {}
  for (const k of ['name', 'type', 'street', 'number', 'complement', 'district', 'city', 'state', 'country', 'postalCode', 'latitude', 'longitude'] as const) {
    if ((novo[k] ?? null) !== (original[k] ?? null)) patch[k] = novo[k]
  }
  return Object.keys(patch).length === 0 ? null : ({ baseVersion: original.version, ...patch } as AddressPatchRequest)
}

/** "Rua A, 123 · Centro · Tubarão/SC" */
export function resumoEndereco(a: Pick<AddressDto, 'street' | 'number' | 'district' | 'city' | 'state'>): string {
  const rua = [a.street, a.number].filter(Boolean).join(', ')
  return [rua, a.district, `${a.city}/${a.state}`].filter(Boolean).join(' · ')
}
