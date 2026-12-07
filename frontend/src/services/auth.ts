/** Autenticação (contratos §4, ADR-017). Rotas do portal em `/api/web/v1`. Não importa stores. */
import { PREFIXO_WEB, requisitar } from './api'
import type { LoginRequest, TokenResponse, UserMe } from '@/types/usuario'

const P = PREFIXO_WEB

/** A1. Mensagem única para credencial inválida (401 `invalid-credentials`); 423 `account-locked` traz `lockedUntil` nas extensões. */
export function login(dados: LoginRequest): Promise<TokenResponse> {
  return requisitar<TokenResponse>(`${P}/auth/login`, { metodo: 'POST', corpo: dados, autenticada: false })
}

/** A2: rotação do refresh token. Nunca dispara renovação automática (evita laço). */
export function renovarTokens(refreshToken: string): Promise<TokenResponse> {
  return requisitar<TokenResponse>(`${P}/auth/refresh`, { metodo: 'POST', corpo: { refreshToken }, autenticada: false })
}

/** A3: revoga a família do refresh token (204). */
export function logout(refreshToken: string): Promise<void> {
  return requisitar<void>(`${P}/auth/logout`, { metodo: 'POST', corpo: { refreshToken } })
}

/** A4: sempre 202, não revela se o e-mail existe. */
export function esqueciSenha(email: string): Promise<void> {
  return requisitar<void>(`${P}/auth/forgot-password`, { metodo: 'POST', corpo: { email }, autenticada: false })
}

/** A5: 204; 410 `reset-token-expired`; 400 `validation-error` com `errors[]`. */
export function redefinirSenha(token: string, newPassword: string): Promise<void> {
  return requisitar<void>(`${P}/auth/reset-password`, { metodo: 'POST', corpo: { token, newPassword }, autenticada: false })
}

/** A6. */
export function buscarMe(): Promise<UserMe> {
  return requisitar<UserMe>(`${P}/me`)
}

/** Política de senha (A5): mínimo 10 caracteres, letras e números. Usada para checklist na tela de redefinição. */
export function avaliarSenha(senha: string): { minimo: boolean; letras: boolean; numeros: boolean; valida: boolean } {
  const minimo = senha.length >= 10
  const letras = /[A-Za-zÀ-ÿ]/.test(senha)
  const numeros = /\d/.test(senha)
  return { minimo, letras, numeros, valida: minimo && letras && numeros }
}
