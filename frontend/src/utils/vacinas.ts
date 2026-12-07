/** Vacinação (contratos §7.4): formulário da correção R3. Puro. */
import type { TipoDose, VaccinationCorrectionRequest, VaccinationDto } from '@/types/vacinas'
import { deInputLocal, paraInputLocal } from './afericao'

export interface DoseOpcao {
  id: string
  label: string
}

export interface FormCorrecaoVacina {
  protocoloId: string
  lote: string
  validadeLote: string
  fabricante: string
  aplicadaEm: string
  proximaDose: string
}

/**
 * Valores iniciais a partir da vacinação vigente. `VaccinationDto` não traz `doseProtocolId`, mas a dose da série o
 * exige: a dose é reescolhida no catálogo e vem pré-selecionada quando o rótulo coincide. A próxima dose só entra
 * quando já era um ajuste manual (`nextDoseAdjusted`); caso contrário o servidor recalcula.
 */
export function formCorrecaoVacina(v: VaccinationDto, doses: DoseOpcao[]): FormCorrecaoVacina {
  return {
    protocoloId: v.doseKind === 'SERIES_DOSE' ? (doses.find((d) => d.label === v.doseLabel)?.id ?? '') : '',
    lote: v.lotNumber,
    validadeLote: v.lotExpiryDate ?? '',
    fabricante: v.manufacturer ?? '',
    aplicadaEm: paraInputLocal(new Date(v.authorship.eventAt)),
    proximaDose: v.nextDoseAdjusted && v.nextDoseDueDate ? v.nextDoseDueDate : '',
  }
}

export function errosCorrecaoVacina(f: FormCorrecaoVacina, v: Pick<VaccinationDto, 'doseKind'>): Record<string, string> {
  const e: Record<string, string> = {}
  if (v.doseKind === 'SERIES_DOSE' && !f.protocoloId) e.dose = 'Escolha a dose da série.'
  if (!f.lote.trim()) e.lote = 'Informe o lote.'
  if (!deInputLocal(f.aplicadaEm)) e.data = 'Informe a data e a hora da aplicação.'
  return e
}

/**
 * Corpo de R3 (sem `correctionReason`, que vem do modal). Mantém os campos que o formulário não edita
 * (via, local, carências) e a hora exata da aplicação quando o campo não foi alterado.
 */
export function corpoCorrecaoVacina(f: FormCorrecaoVacina, v: VaccinationDto, id?: string): Omit<VaccinationCorrectionRequest, 'correctionReason'> {
  const mesmaHora = f.aplicadaEm === paraInputLocal(new Date(v.authorship.eventAt))
  const corpo: Omit<VaccinationCorrectionRequest, 'correctionReason'> = {
    animalId: v.animal.id,
    vaccineId: v.vaccine.id,
    doseKind: v.doseKind as TipoDose,
    lotNumber: f.lote.trim(),
    eventAt: mesmaHora ? v.authorship.eventAt : (deInputLocal(f.aplicadaEm) as string),
  }
  if (id) corpo.id = id
  if (v.doseKind === 'SERIES_DOSE') corpo.doseProtocolId = f.protocoloId
  if (f.validadeLote) corpo.lotExpiryDate = f.validadeLote
  if (f.fabricante.trim()) corpo.manufacturer = f.fabricante.trim()
  if (v.route) corpo.route = v.route
  if (v.bodySite) corpo.bodySite = v.bodySite
  if (f.proximaDose) corpo.nextDoseDueDate = f.proximaDose
  if (v.milkWithdrawalDays !== null) corpo.milkWithdrawalDays = v.milkWithdrawalDays
  if (v.meatWithdrawalDays !== null) corpo.meatWithdrawalDays = v.meatWithdrawalDays
  return corpo
}
