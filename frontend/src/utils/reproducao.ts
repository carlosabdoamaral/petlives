/** Reprodução (contratos §7.5): textos do status derivado e formulário de evento. Puro. */
import type { ReproductiveEventCorrectionRequest, ReproductiveEventCreateRequest, ReproductiveEventDto, ReproductiveStatus, TipoEventoReprodutivo } from '@/types/reproducao'
import { formatarData } from './formatacao'
import { deInputLocal, paraInputLocal } from './afericao'

export interface TextoStatus {
  titulo: string
  apoio: string
}

/** "Gestante · dia 51 de 65" com "Parto previsto 14/10/2026" (estado calculado pela API a partir dos eventos). */
export function textoStatusReprodutivo(s: ReproductiveStatus): TextoStatus {
  const desde = s.since ? `desde ${formatarData(s.since)}` : ''
  switch (s.status) {
    case 'PREGNANT': {
      const dia = s.gestationDay !== null && s.gestationLengthDays !== null ? ` · dia ${s.gestationDay} de ${s.gestationLengthDays}` : ''
      return { titulo: `Gestante${dia}`, apoio: s.expectedBirthDate ? `Parto previsto ${formatarData(s.expectedBirthDate)}` : desde }
    }
    case 'BRED':
      return { titulo: 'Coberta ou inseminada, aguardando diagnóstico', apoio: s.expectedBirthDate ? `Parto previsto ${formatarData(s.expectedBirthDate)} se confirmada` : desde }
    case 'POSTPARTUM':
      return { titulo: 'Pós-parto', apoio: desde }
    case 'LACTATING':
      return { titulo: 'Lactante', apoio: desde }
    case 'EMPTY':
      return { titulo: 'Vazia', apoio: desde }
    default:
      return { titulo: 'Sem status reprodutivo', apoio: 'Para machos a ficha mostra os eventos em que o animal foi o reprodutor.' }
  }
}

/** Tipos que a API só aceita para fêmeas (`invalid-sex-for-event`). */
export const TIPOS_DE_FEMEA: TipoEventoReprodutivo[] = ['HEAT', 'NATURAL_MATING', 'ARTIFICIAL_INSEMINATION', 'PREGNANCY_DIAGNOSIS', 'BIRTH', 'ABORTION', 'WEANING']

export interface FilhoteForm {
  nome: string
  sexo: 'MALE' | 'FEMALE' | 'UNKNOWN'
}

export interface FormEvento {
  type: TipoEventoReprodutivo
  eventAtLocal: string
  sireModo: 'interno' | 'externo'
  sireId: string
  sireNomeExterno: string
  sireRegistroExterno: string
  semen: string
  tecnico: string
  metodo: '' | 'PALPATION' | 'ULTRASOUND' | 'OTHER'
  resultado: '' | 'POSITIVE' | 'NEGATIVE'
  idadeGestacional: string
  tipoParto: '' | 'EUTOCIC' | 'DYSTOCIC' | 'CESAREAN'
  vivos: string
  natimortos: string
  filhotes: FilhoteForm[]
  nota: string
}

export const formEventoVazio = (eventAtLocal: string): FormEvento => ({
  type: 'HEAT',
  eventAtLocal,
  sireModo: 'interno',
  sireId: '',
  sireNomeExterno: '',
  sireRegistroExterno: '',
  semen: '',
  tecnico: '',
  metodo: '',
  resultado: '',
  idadeGestacional: '',
  tipoParto: '',
  vivos: '',
  natimortos: '',
  filhotes: [],
  nota: '',
})

const inteiro = (t: string): number | null => (/^\d+$/.test(t.trim()) ? Number(t.trim()) : null)

/** Erros por campo antes de enviar (a API valida de novo). Vazio = pronto. */
export function errosDoEvento(f: FormEvento): Record<string, string> {
  const e: Record<string, string> = {}
  if (!deInputLocal(f.eventAtLocal)) e.data = 'Informe a data e a hora do evento.'
  if (f.type === 'PREGNANCY_DIAGNOSIS') {
    if (!f.metodo) e.metodo = 'Escolha o método do diagnóstico.'
    if (!f.resultado) e.resultado = 'Informe o resultado.'
  }
  if (f.type === 'BIRTH') {
    const vivos = inteiro(f.vivos)
    const mortos = inteiro(f.natimortos)
    if (vivos === null) e.vivos = 'Informe o número de nascidos vivos (0 ou mais).'
    if (mortos === null) e.natimortos = 'Informe o número de natimortos (0 ou mais).'
    if (vivos !== null && f.filhotes.filter((x) => x.nome.trim() !== '').length > vivos) e.filhotes = 'Há mais filhotes para cadastrar do que nascidos vivos.'
  }
  if ((f.type === 'NATURAL_MATING' || f.type === 'ARTIFICIAL_INSEMINATION') && f.sireModo === 'externo' && f.sireNomeExterno.trim() === '') e.reprodutor = 'Informe o nome do reprodutor externo.'
  return e
}

/** Corpo de Q1. `id` fixo permite reenviar sem duplicar. Só envia o que o tipo usa. */
export function corpoDoEvento(f: FormEvento, animalId: string, id?: string): ReproductiveEventCreateRequest {
  const corpo: ReproductiveEventCreateRequest = { ...(id ? { id } : {}), animalId, type: f.type, eventAt: deInputLocal(f.eventAtLocal) as string }
  if (f.nota.trim()) corpo.note = f.nota.trim()
  if (f.type === 'NATURAL_MATING' || f.type === 'ARTIFICIAL_INSEMINATION') {
    if (f.sireModo === 'interno' && f.sireId) corpo.sireAnimalId = f.sireId
    if (f.sireModo === 'externo' && f.sireNomeExterno.trim()) corpo.sireExternal = { name: f.sireNomeExterno.trim(), ...(f.sireRegistroExterno.trim() ? { registry: f.sireRegistroExterno.trim() } : {}) }
    if (f.type === 'ARTIFICIAL_INSEMINATION') {
      if (f.semen.trim()) corpo.semenCode = f.semen.trim()
      if (f.tecnico.trim()) corpo.technicianName = f.tecnico.trim()
    }
  }
  if (f.type === 'PREGNANCY_DIAGNOSIS') {
    if (f.metodo) corpo.diagnosisMethod = f.metodo
    if (f.resultado) corpo.diagnosisResult = f.resultado
    const idade = inteiro(f.idadeGestacional)
    if (idade !== null) corpo.gestationalAgeDays = idade
  }
  if (f.type === 'BIRTH') {
    const vivos = inteiro(f.vivos) ?? 0
    const mortos = inteiro(f.natimortos) ?? 0
    corpo.offspringAlive = vivos
    corpo.offspringStillborn = mortos
    corpo.offspringTotal = vivos + mortos
    if (f.tipoParto) corpo.birthType = f.tipoParto
    const filhotes = f.filhotes.filter((x) => x.nome.trim() !== '').map((x) => ({ name: x.nome.trim(), sex: x.sexo }))
    if (filhotes.length) corpo.offspring = filhotes
  }
  return corpo
}

const texto = (v: number | null): string => (v === null ? '' : String(v))

/** Formulário preenchido com o evento vigente (base da correção R4). Sem filhotes: a correção não cria animais. */
export function formDeEvento(e: ReproductiveEventDto): FormEvento {
  return {
    ...formEventoVazio(paraInputLocal(new Date(e.authorship.eventAt))),
    type: e.type,
    sireModo: e.sireExternal ? 'externo' : 'interno',
    sireId: e.sire?.id ?? '',
    sireNomeExterno: e.sireExternal?.name ?? '',
    sireRegistroExterno: e.sireExternal?.registry ?? '',
    semen: e.semenCode ?? '',
    tecnico: e.technicianName ?? '',
    metodo: (e.diagnosisMethod ?? '') as FormEvento['metodo'],
    resultado: (e.diagnosisResult ?? '') as FormEvento['resultado'],
    idadeGestacional: texto(e.gestationalAgeDays),
    tipoParto: (e.birthType ?? '') as FormEvento['tipoParto'],
    vivos: texto(e.offspringAlive),
    natimortos: texto(e.offspringStillborn),
    nota: e.note ?? '',
  }
}

/**
 * Corpo de R4 (sem `correctionReason`, que vem do modal): o da criação, sem `offspring`, e com a hora exata do evento
 * quando o campo de data não foi alterado.
 */
export function corpoCorrecaoEvento(f: FormEvento, e: ReproductiveEventDto, id?: string): Omit<ReproductiveEventCorrectionRequest, 'correctionReason'> {
  const { offspring: _filhotes, ...corpo } = corpoDoEvento({ ...f, filhotes: [] }, e.animal.id, id)
  if (f.eventAtLocal === paraInputLocal(new Date(e.authorship.eventAt))) corpo.eventAt = e.authorship.eventAt
  return corpo
}
