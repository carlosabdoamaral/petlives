/** Relatórios e exportação CSV (contratos §8.4 G1, G2). Não importa stores nem views. */
import { apiWeb } from './api'
import type { AnimalParaRelatorio, ParametrosExportacao, ParametrosRelatorio, ReportSummaryResponse } from '@/types/relatorios'

export const relatorios = {
  /** N1 com `q` (nome do animal): alimenta o seletor de animal do relatório. */
  async buscarAnimais(q: string): Promise<AnimalParaRelatorio[]> {
    const p = await apiWeb.listar<AnimalParaRelatorio>('/animals', { limit: 20, q: q.trim() || undefined })
    return p.items
  },
  /** G1: resumo do período (máx. 366 dias). */
  resumo: (p: ParametrosRelatorio) => apiWeb.obter<ReportSummaryResponse>('/reports/summary', { ...p }),
  /** G2: CSV (`;`, decimal com vírgula, sem dados de tutor). ADMIN e VET; Observador recebe 403. Grava `EXPORT` na auditoria. */
  exportarCsv: (p: ParametrosExportacao) =>
    apiWeb.obter<Blob>('/exports/clinical-records', { format: 'csv', ...p }, { resposta: 'blob', cabecalhos: { Accept: 'text/csv' } }),
}
