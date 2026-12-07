/** Referências comuns (AuthorRef, AnimalRef, AddressRef...) montadas a partir do banco. */
import type { AddressRef, AnimalRef, AuthorRef, Authorship, SourceDevice, TutorRef } from '@/types/api'
import type { AnimalRec, Banco, UsuarioRec } from './banco'
import { iso } from './util'

export type Linha = Record<string, any> & { id: string; code: string }

export const especieLinha = (b: Banco, id: string): Linha | undefined => b.catalogo.species.find((s) => s.id === id) as Linha | undefined
export const racaLinha = (b: Banco, id: string | null): Linha | undefined => (id ? (b.catalogo.breeds.find((s) => s.id === id) as Linha | undefined) : undefined)
export const usuarioPorId = (b: Banco, id: string | null | undefined): UsuarioRec | undefined => (id ? b.users.find((u) => u.id === id) : undefined)
export const animalPorId = (b: Banco, id: string): AnimalRec | undefined => b.animals.find((a) => a.id === id)

export function autorRef(b: Banco, userId: string | null | undefined): AuthorRef {
  const u = usuarioPorId(b, userId)
  return u ? { id: u.id, name: u.name, profile: u.profile } : { id: null, name: null, profile: null }
}

export function animalRef(b: Banco, a: AnimalRec): AnimalRef {
  const e = especieLinha(b, a.speciesId)
  return { id: a.id, name: a.name, speciesCode: e?.code ?? '', speciesName: e?.name ?? '' }
}

export function enderecoRef(b: Banco, addressId: string): AddressRef {
  const e = b.addresses.find((x) => x.id === addressId)
  return { id: addressId, name: e?.name ?? 'Endereço', companyId: e?.companyId ?? b.companies[0]?.id ?? '' }
}

export function tutorRef(b: Banco, tutorId: string | null): TutorRef | null {
  const t = tutorId ? b.tutors.find((x) => x.id === tutorId) : undefined
  return t ? { id: t.id, name: t.name, phone: t.phone, email: t.email } : null
}

export function autoria(b: Banco, userId: string | null, eventAt: string | Date, opcoes: { recordedAt?: string | Date; origem?: SourceDevice } = {}): Authorship {
  const rec = opcoes.recordedAt ? iso(new Date(opcoes.recordedAt)) : iso(new Date(eventAt))
  return {
    author: autorRef(b, userId),
    eventAt: iso(new Date(eventAt)),
    recordedAt: rec,
    receivedAt: rec,
    sourceDevice: opcoes.origem ?? 'WEB_PORTAL',
    recordedOffline: false,
  }
}
