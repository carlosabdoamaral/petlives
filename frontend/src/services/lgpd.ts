/** LGPD e exportação para dados (contratos §5.6 P1, P2, X1 a X3 e §8.5 P3). Não importa stores nem views. */
import { apiAdmin, apiWeb, type PaginadorCursor } from './api'
import { paginadorDe } from './paginacao'
import type { ParametrosLista } from '@/types/api'
import type { AnonymizeRequest, AnonymizeResponse, DataExportRunDto, PersonalDataExport, StatusExportacao } from '@/types/admin'

export const lgpd = {
  /** P1 (ADMIN): dados pessoais do tutor + animais + registros clínicos. Grava `EXPORT` na auditoria. */
  exportarDadosDoTutor: (tutorId: string) => apiAdmin.obter<PersonalDataExport>(`/tutors/${encodeURIComponent(tutorId)}/personal-data`),
  /** P2 (ADMIN): irreversível. 422 `tutor-already-anonymized`. */
  anonimizar: (tutorId: string, corpo: AnonymizeRequest) => apiAdmin.criar<AnonymizeResponse>(`/tutors/${encodeURIComponent(tutorId)}/anonymize`, corpo),
  /** P3 (TUTOR): os próprios dados. Grava `EXPORT` na auditoria. */
  exportarMeusDados: () => apiWeb.obter<PersonalDataExport>('/me/personal-data'),
}

export const exportacoesParaDados = {
  /** X1: 202; 409 `export-already-running`. */
  disparar: () => apiAdmin.criar<DataExportRunDto>('/data-export-runs'),
  /** X2. */
  paginador(filtros: () => { status?: StatusExportacao; from?: string; to?: string }): PaginadorCursor<DataExportRunDto> {
    return paginadorDe<DataExportRunDto>(apiAdmin, '/data-export-runs', () => filtros() as ParametrosLista)
  },
  /** X3. */
  obter: (id: string) => apiAdmin.obter<DataExportRunDto>(`/data-export-runs/${encodeURIComponent(id)}`),
}
