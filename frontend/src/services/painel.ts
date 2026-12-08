/** Painel "Hoje" (contratos §8.2 B1). */
import { apiWeb } from '@/services/api'
import type { DashboardTodayResponse } from '@/types/painel'

export interface ParametrosPainel {
  addressId?: string
  speciesId?: string
}

export function obterPainelHoje(filtros: ParametrosPainel = {}): Promise<DashboardTodayResponse> {
  return apiWeb.obter<DashboardTodayResponse>('/dashboard/today', { addressId: filtros.addressId, speciesId: filtros.speciesId })
}
