/**
 * Registros clínicos no portal (contratos §7.1 a §7.3 e §8.1 L2 a L6): atendimento, aferições, anamnese,
 * correções, linha do tempo e séries. Os alertas (L2 a L6) vivem em `alertas.ts`. Nome `registroClinico` para não colidir com uma
 * futura lista `atendimentos`.
 */
import { apiWeb, paginadorDe, type PaginadorCursor } from './api'
import type {
  AnamnesisCreateRequest,
  AnamnesisDto,
  EncounterCreateRequest,
  EncounterDto,
  EncounterFinishRequest,
  MeasurementCorrectionRequest,
  MeasurementCreateRequest,
  MeasurementCreatedResponse,
  SeriesResponse,
  TimelineItem,
  TimelineKind,
  TipoSerie,
} from '@/types/clinico'

const enc = encodeURIComponent

/** E2. Envie `id` (UUID v7) para o reenvio ser idempotente. */
export function abrirAtendimento(corpo: EncounterCreateRequest): Promise<EncounterDto> {
  return apiWeb.criar<EncounterDto>('/encounters', corpo)
}

/** E3. */
export function obterAtendimento(id: string): Promise<EncounterDto> {
  return apiWeb.obter<EncounterDto>(`/encounters/${enc(id)}`)
}

/** E4: aplica limite rígido (422) e faixa de referência (nunca bloqueia). */
export function registrarAfericao(encounterId: string, corpo: MeasurementCreateRequest): Promise<MeasurementCreatedResponse> {
  return apiWeb.criar<MeasurementCreatedResponse>(`/encounters/${enc(encounterId)}/measurements`, corpo)
}

/** E5. */
export function registrarAnamnese(encounterId: string, corpo: AnamnesisCreateRequest): Promise<AnamnesisDto> {
  return apiWeb.criar<AnamnesisDto>(`/encounters/${enc(encounterId)}/anamnesis`, corpo)
}

/** E6. */
export function finalizarAtendimento(encounterId: string, corpo: EncounterFinishRequest = {}): Promise<EncounterDto> {
  return apiWeb.criar<EncounterDto>(`/encounters/${enc(encounterId)}/finish`, corpo)
}

/** R1: correção de aferição (nova versão; a original é preservada). Aplica o limite rígido. */
export function corrigirAfericao(measurementId: string, corpo: MeasurementCorrectionRequest): Promise<MeasurementCreatedResponse> {
  return apiWeb.criar<MeasurementCreatedResponse>(`/measurements/${enc(measurementId)}/corrections`, corpo)
}

export interface FiltroLinhaDoTempo {
  kinds?: TimelineKind[]
  from?: string
  to?: string
  limit?: number
}

/** H1: linha do tempo por cursor (padrão 4 itens no portal). */
export function paginadorLinhaDoTempo(animalId: string, filtros: () => FiltroLinhaDoTempo = () => ({})): PaginadorCursor<TimelineItem> {
  return paginadorDe<TimelineItem>(apiWeb, `/animals/${enc(animalId)}/timeline`, () => {
    const f = filtros()
    return { limit: f.limit ?? 4, kinds: f.kinds?.length ? f.kinds.join(',') : undefined, from: f.from, to: f.to }
  })
}

/** H2. */
export function obterSerie(animalId: string, tipo: TipoSerie, intervalo: { from?: string; to?: string } = {}): Promise<SeriesResponse> {
  return apiWeb.obter<SeriesResponse>(`/animals/${enc(animalId)}/series`, { type: tipo, from: intervalo.from, to: intervalo.to })
}
