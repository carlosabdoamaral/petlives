import type { TutorCreateRequest, TutorDto, TutorPatchRequest } from '@/types/admin'
import type { FieldError } from '@/types/api'

/** Validação do cadastro de tutor (contratos §6.3: nome 2..150, telefone `^\+?[0-9 ()-]{8,20}$`, e-mail simples). */
export type ValoresTutor = { companyId: string; name: string; phone: string; email: string }

const t = (v: unknown): string => (typeof v === 'string' ? v.trim() : '')
const erro = (field: string, message: string, code = 'INVALID_FORMAT'): FieldError => ({ field, code, message })

export const tutorVazio = (companyId = ''): ValoresTutor => ({ companyId, name: '', phone: '', email: '' })
export const tutorParaValores = (d: TutorDto): ValoresTutor => ({ companyId: d.companyId, name: d.name, phone: d.phone ?? '', email: d.email ?? '' })

export function validarTutor(v: ValoresTutor, criando: boolean): FieldError[] {
  const e: FieldError[] = []
  if (criando && !t(v.companyId)) e.push(erro('companyId', 'Escolha a empresa do tutor.', 'REQUIRED'))
  const nome = t(v.name)
  if (nome.length < 2 || nome.length > 150) e.push(erro('name', 'O nome deve ter de 2 a 150 caracteres.'))
  if (t(v.phone) && !/^\+?[0-9 ()-]{8,20}$/.test(t(v.phone))) e.push(erro('phone', 'Telefone com 8 a 20 dígitos, ex.: (48) 99999-0000.'))
  if (t(v.email) && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(t(v.email))) e.push(erro('email', 'Informe um e-mail válido.'))
  return e
}

export function corpoTutor(v: ValoresTutor): Omit<TutorCreateRequest, 'id'> {
  return { companyId: t(v.companyId), name: t(v.name), ...(t(v.phone) ? { phone: t(v.phone) } : {}), ...(t(v.email) ? { email: t(v.email) } : {}) }
}

/** PATCH: só o que mudou + `baseVersion`. Telefone e e-mail apagados viram `null`. */
export function patchTutor(v: ValoresTutor, original: TutorDto): TutorPatchRequest | null {
  const patch: Record<string, unknown> = {}
  if (t(v.name) !== original.name) patch.name = t(v.name)
  if ((t(v.phone) || null) !== (original.phone ?? null)) patch.phone = t(v.phone) || null
  if ((t(v.email) || null) !== (original.email ?? null)) patch.email = t(v.email) || null
  return Object.keys(patch).length === 0 ? null : ({ baseVersion: original.version, ...patch } as TutorPatchRequest)
}
