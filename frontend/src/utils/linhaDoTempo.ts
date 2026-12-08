/** Textos da linha do tempo da ficha (contratos §7.3, telas.md §3.8). Puro. */
import type { AuthorRef, SourceDevice } from '@/types/api'
import type { MeasurementType, TimelineItem, TimelineKind, TimelineMeasurement, VersionSnapshot } from '@/types/clinico'
import type { ReproductiveEventDto, TipoEventoReprodutivo } from '@/types/reproducao'
import { ROTULO_DISPOSITIVO, formatarValorAfericao, nomeDoAutor, unidadeExibicao } from './afericao'
import { formatarData, formatarDataHoraCurta, formatarNumero } from './formatacao'

export const ROTULO_EVENTO_REPRODUTIVO: Record<TipoEventoReprodutivo, string> = {
  HEAT: 'Cio',
  NATURAL_MATING: 'Cobertura natural',
  ARTIFICIAL_INSEMINATION: 'Inseminação artificial',
  PREGNANCY_DIAGNOSIS: 'Diagnóstico de gestação',
  BIRTH: 'Parto',
  ABORTION: 'Aborto',
  WEANING: 'Desmame',
}

export const ROTULO_STATUS_EXECUCAO: Record<string, string> = {
  DONE: 'feita',
  PARTIAL: 'parcial',
  NOT_DONE: 'não feita',
  PENDING: 'pendente',
  LATE: 'atrasada',
}

/** Ordem de exibição das aferições dentro de um atendimento. */
const ORDEM_TIPOS: MeasurementType[] = ['TEMPERATURE', 'HEART_RATE', 'RESPIRATORY_RATE', 'WEIGHT', 'BCS', 'BLOOD_PRESSURE', 'CRT', 'HYDRATION', 'BODY_MEASUREMENT']

export function ordenarAfericoes<T extends { type: MeasurementType }>(lista: T[]): T[] {
  return [...lista].sort((a, b) => ORDEM_TIPOS.indexOf(a.type) - ORDEM_TIPOS.indexOf(b.type))
}

export function tituloDoItem(item: TimelineItem): string {
  switch (item.kind) {
    case 'ENCOUNTER':
      return item.encounter && item.encounter.measurements.length === 0 && item.encounter.anamnesis ? 'Anamnese do atendimento' : 'Aferições do atendimento'
    case 'VACCINATION':
      return item.vaccination ? `Vacina ${item.vaccination.vaccine.name} · ${item.vaccination.doseLabel}` : 'Vacinação'
    case 'REPRODUCTIVE_EVENT':
      return item.reproductiveEvent ? ROTULO_EVENTO_REPRODUTIVO[item.reproductiveEvent.type] ?? 'Evento reprodutivo' : 'Evento reprodutivo'
    case 'FEEDING_EXECUTION':
      return 'Plano alimentar executado'
    case 'FEEDING_PLAN_VERSION':
      return item.feedingPlanVersion ? `Plano alimentar · versão ${item.feedingPlanVersion.versionNumber}` : 'Plano alimentar'
    case 'COAT_CHANGE':
      return 'Mudança de pelagem'
  }
}

/** "2 vivo(s), 0 natimorto(s) · reprodutor Zeus": resumo de um evento reprodutivo (linha do tempo e aba Reprodução). */
export function detalheEventoReprodutivo(e: ReproductiveEventDto): string {
  const partes: string[] = []
  if (e.type === 'BIRTH' && e.offspringTotal !== null) partes.push(`${e.offspringAlive ?? 0} vivo(s), ${e.offspringStillborn ?? 0} natimorto(s)`)
  if (e.type === 'PREGNANCY_DIAGNOSIS' && e.diagnosisResult) partes.push(e.diagnosisResult === 'POSITIVE' ? 'gestação confirmada' : 'sem gestação')
  if (e.expectedBirthDate) partes.push(`parto previsto em ${formatarData(e.expectedBirthDate)}`)
  if (e.sire) partes.push(`reprodutor ${e.sire.name}`)
  else if (e.sireExternal) partes.push(`reprodutor ${e.sireExternal.name} (externo)`)
  if (e.note) partes.push(e.note)
  return partes.join(' · ')
}

export function detalheDoItem(item: TimelineItem): string {
  const partes: string[] = []
  if (item.kind === 'VACCINATION' && item.vaccination) {
    const v = item.vaccination
    partes.push(`Lote ${v.lotNumber}`)
    if (v.nextDoseDueDate) partes.push(`próxima dose em ${formatarData(v.nextDoseDueDate)}`)
  } else if (item.kind === 'REPRODUCTIVE_EVENT' && item.reproductiveEvent) {
    partes.push(detalheEventoReprodutivo(item.reproductiveEvent))
  } else if (item.kind === 'FEEDING_EXECUTION' && item.feedingExecution) {
    const f = item.feedingExecution
    const qtd = f.status === 'PARTIAL' && f.actualQuantity !== null ? `${formatarNumero(f.actualQuantity)} de ${formatarNumero(f.plannedQuantity)} ${f.unit}` : `${formatarNumero(f.plannedQuantity)} ${f.unit}`
    partes.push(`${f.foodName}, ${qtd}`)
    partes.push(ROTULO_STATUS_EXECUCAO[f.status] ?? f.status)
    if (f.notDoneReason) partes.push(f.notDoneReason)
  } else if (item.kind === 'FEEDING_PLAN_VERSION' && item.feedingPlanVersion) {
    const p = item.feedingPlanVersion
    partes.push(p.items.map((i) => `${i.food.name} ${formatarNumero(i.quantity)} ${i.unit}`).join('; '))
    if (p.changeReason) partes.push(`motivo: ${p.changeReason}`)
  } else if (item.kind === 'COAT_CHANGE' && item.coatChange) {
    const c = item.coatChange
    partes.push([c.coatColor?.label, c.coatPattern, c.hairType, c.markingsDescription].filter(Boolean).join('; '))
    if (c.note) partes.push(c.note)
  } else if (item.kind === 'ENCOUNTER' && item.encounter) {
    if (item.encounter.reason) partes.push(item.encounter.reason)
    if (item.encounter.anamnesis?.freeText) partes.push(item.encounter.anamnesis.freeText)
  }
  return partes.filter(Boolean).join(' · ')
}

/**
 * Linha de autoria (13 px): "Autor: Dra. Helena · Evento: 30/09 08:52 · Registro: 30/09 09:12 · Dispositivo: App Android, gravado offline".
 * `rotuloAutor` marca a correção ("(correção)").
 */
export function linhaDeAutoria(a: { author: AuthorRef | null; eventAt: string; recordedAt: string; sourceDevice: SourceDevice; recordedOffline?: boolean }, rotuloAutor = ''): string {
  const dispositivo = ROTULO_DISPOSITIVO[a.sourceDevice] ?? a.sourceDevice
  const nome = rotuloAutor ? `${nomeDoAutor(a.author)} (${rotuloAutor})` : nomeDoAutor(a.author)
  return `Autor: ${nome} · Evento: ${formatarDataHoraCurta(a.eventAt)} · Registro: ${formatarDataHoraCurta(a.recordedAt)} · Dispositivo: ${dispositivo}${a.recordedOffline ? ', gravado offline' : ''}`
}

/** Valor de uma versão original preservada ("23,1 kg"); vazio se o snapshot não traz valor numérico. */
export function valorDoSnapshot(s: VersionSnapshot, tipo?: MeasurementType): string {
  const n = s.data.numericValue
  if (typeof n !== 'number') return ''
  const unidade = typeof s.data.unit === 'string' ? s.data.unit : ''
  return formatarValorAfericao({ type: tipo ?? 'WEIGHT', numericValue: n, unit: unidade, details: (s.data.details as Record<string, unknown>) ?? {} }) || `${formatarNumero(n)} ${unidadeExibicao(unidade)}`
}

/** Resumo textual do snapshot de registros sem valor numérico (vacina, execução, evento). */
export function resumoDoSnapshot(s: VersionSnapshot): string {
  const d = s.data
  const partes: string[] = []
  if (typeof d.lotNumber === 'string') partes.push(`Lote ${d.lotNumber}`)
  if (typeof d.nextDoseDueDate === 'string') partes.push(`próxima dose em ${formatarData(d.nextDoseDueDate)}`)
  if (typeof d.status === 'string') partes.push(ROTULO_STATUS_EXECUCAO[d.status] ?? d.status)
  if (typeof d.actualQuantity === 'number') partes.push(`${formatarNumero(d.actualQuantity)} realizado`)
  if (typeof d.type === 'string') partes.push(ROTULO_EVENTO_REPRODUTIVO[d.type as TipoEventoReprodutivo] ?? d.type)
  return partes.join(' · ')
}

/** Aferição vigente é uma correção (tem versão original preservada). */
export const ehCorrecao = (m: TimelineMeasurement): boolean => m.previousVersions.length > 0 || m.previousVersionId !== null

/** Aferições cujo valor a interface permite corrigir pelo modal de valor (pressão arterial tem leituras múltiplas). */
export const podeCorrigirValor = (m: { type: MeasurementType; numericValue: number | null }): boolean => m.type !== 'BLOOD_PRESSURE' && m.numericValue !== null

export const FILTROS_LINHA_DO_TEMPO: { valor: string; rotulo: string; kinds: TimelineKind[] }[] = [
  { valor: 'todos', rotulo: 'Todos', kinds: [] },
  { valor: 'afericoes', rotulo: 'Aferições', kinds: ['ENCOUNTER'] },
  { valor: 'vacinas', rotulo: 'Vacinas', kinds: ['VACCINATION'] },
  { valor: 'reproducao', rotulo: 'Reprodução', kinds: ['REPRODUCTIVE_EVENT'] },
  { valor: 'plano', rotulo: 'Plano', kinds: ['FEEDING_EXECUTION', 'FEEDING_PLAN_VERSION'] },
]
