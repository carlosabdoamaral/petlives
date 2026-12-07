import type { AddressRef, Perfil } from './api'

/** §3 `UserMe` (resposta de `GET {p}/me` e parte do login). */
export interface UserMe {
  id: string
  name: string
  email: string
  profile: Perfil
  tutorId: string | null
  /** ADMIN: []. */
  companies: { id: string; name: string }[]
  /** ADMIN: []. */
  addresses: AddressRef[]
  effectiveScope: { global: boolean; companyIds: string[]; addressIds: string[] }
  /** Selo "Sincronização 3" (ADMIN/VET; demais 0). */
  counters: { openSyncConflicts: number }
  /** "Veterinária · Unisul" (pt-BR, perfil + 1ª empresa). */
  displaySubtitle: string
}

/** §4 A1/A2. */
export interface LoginRequest {
  email: string
  password: string
  deviceId?: string
}

export interface TokenResponse {
  accessToken: string
  accessTokenExpiresAt: string
  refreshToken: string
  refreshTokenExpiresAt: string
  user: UserMe
}

export interface PerfilInfo {
  codigo: Perfil
  rotulo: string
  /** Texto curto do selo no cartão do usuário. */
  selo: string
}

export const PERFIS: Record<Perfil, PerfilInfo> = {
  ADMIN: { codigo: 'ADMIN', rotulo: 'Administrador', selo: 'Administrador' },
  VET: { codigo: 'VET', rotulo: 'Veterinário', selo: 'Veterinário' },
  OBSERVER: { codigo: 'OBSERVER', rotulo: 'Observador', selo: 'Somente leitura' },
  TUTOR: { codigo: 'TUTOR', rotulo: 'Tutor', selo: 'Tutor' },
}

export const PERFIS_VALIDOS: readonly Perfil[] = ['ADMIN', 'VET', 'OBSERVER', 'TUTOR']
export const ehPerfil = (v: unknown): v is Perfil => typeof v === 'string' && (PERFIS_VALIDOS as readonly string[]).includes(v)
