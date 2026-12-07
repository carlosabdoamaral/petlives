/**
 * Tutores (contratos §6.3), só leitura e busca. T1/T2 são de ADMIN e VET: nunca chame com sessão de Tutor
 * ou Observador (403). O cadastro de tutores é de outra tela.
 */
import { apiWeb } from './api'
import type { Page } from '@/types/api'
import type { TutorDto } from '@/types/animal'

/** T1: busca por nome, telefone ou e-mail. */
export function buscarTutores(q: string, companyId?: string): Promise<Page<TutorDto>> {
  return apiWeb.listar<TutorDto>('/tutors', { limit: 10, q, companyId })
}

/** T2. */
export function obterTutor(id: string): Promise<TutorDto> {
  return apiWeb.obter<TutorDto>(`/tutors/${encodeURIComponent(id)}`)
}
