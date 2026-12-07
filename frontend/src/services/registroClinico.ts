/**
 * Registros clínicos no portal (contratos §7.1 a §7.3 e §8.1 L2 a L6): atendimento, aferições, anamnese,
 * correções, linha do tempo, séries e alertas do animal. Nome `registroClinico` para não colidir com uma
 * futura lista `atendimentos`.
 */
import { apiWeb, paginadorDe, type PaginadorCursor } from './api'
import type { Page } from '@/types/api'
import type {
  AlertDto,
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

/** L2 filtrado pelo animal: alertas em andamento (`tab=ACTIVE`). Admin, Vet e Observador. */
export function listarAlertasAtivosDoAnimal(animalId: string): Promise<Page<AlertDto>> {
  return apiWeb.listar<AlertDto>('/alerts', { animalId, tab: 'ACTIVE', limit: 50 })
}

/** L4. */
export function reconhecerAlerta(id: string, baseVersion?: number): Promise<AlertDto> {
  return apiWeb.criar<AlertDto>(`/alerts/${enc(id)}/acknowledge`, baseVersion === undefined ? undefined : { baseVersion })
}

/** L5. */
export function resolverAlerta(id: string, nota?: string): Promise<AlertDto> {
  return apiWeb.criar<AlertDto>(`/alerts/${enc(id)}/resolve`, nota ? { note: nota } : {})
}

/** L6. */
export function descartarAlerta(id: string, motivo: { reasonCode: string; note?: string }): Promise<AlertDto> {
  return apiWeb.criar<AlertDto>(`/alerts/${enc(id)}/dismiss`, motivo)
}
