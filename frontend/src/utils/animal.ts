/** Textos de apresentação do animal (ficha, lista, formulário). Puro. */
import type { AnimalDetail, AnimalIdentifierDto, AnimalSummary, BreedKind, Sexo, SituacaoAnimal, TipoIdentificador } from '@/types/animal'
import { formatarData, formatarIdade, formatarIdadeCurta } from './formatacao'

export const ROTULO_SEXO: Record<Sexo, string> = { MALE: 'Macho', FEMALE: 'Fêmea', UNKNOWN: 'Sexo indefinido' }

export const ROTULO_SITUACAO: Record<SituacaoAnimal, string> = { ACTIVE: 'Ativo', INACTIVE: 'Inativo', DECEASED: 'Óbito' }

export const ROTULO_IDENTIFICADOR: Record<TipoIdentificador, string> = {
  MICROCHIP: 'Microchip',
  EAR_TAG: 'Brinco',
  TATTOO: 'Tatuagem',
  PEDIGREE_REGISTRY: 'Registro de associação',
  SISBOV: 'SISBOV',
  NAME: 'Nome registrado',
  OTHER: 'Outro',
}

export const ROTULO_TIPO_RACA: Record<BreedKind, string> = { DEFINED: 'Raça definida', UNDEFINED: 'SRD (sem raça definida)', CROSSBREED: 'Cruzamento' }

/** "Golden retriever", "SRD (sem raça definida)" ou "Cruzamento: Labrador e Poodle". */
export function textoRaca(a: Pick<AnimalSummary, 'breed' | 'breedKind'> & { breedOrigins?: { name: string }[] }): string {
  if (a.breedKind === 'UNDEFINED') return ROTULO_TIPO_RACA.UNDEFINED
  if (a.breedKind === 'CROSSBREED') {
    const origens = (a.breedOrigins ?? []).map((o) => o.name)
    return origens.length ? `Cruzamento: ${origens.join(' e ')}` : 'Cruzamento'
  }
  return a.breed?.name ?? 'Raça não informada'
}

/** "Cão · Golden retriever · 4 anos e 6 meses · Macho" (idade estimada vem com "~"). */
export function linhaDoAnimal(a: AnimalDetail): string {
  const idade = a.ageMonths === null ? '' : a.birthDateEstimated ? `${formatarIdadeCurta(a.ageMonths, true)} (estimada)` : formatarIdade(a.ageMonths)
  return [a.species.name, textoRaca(a), idade, ROTULO_SEXO[a.sex]].filter(Boolean).join(' · ')
}

export function textoNascimento(a: Pick<AnimalSummary, 'birthDate' | 'birthDateEstimated'>): string {
  if (!a.birthDate) return 'Não informado'
  return a.birthDateEstimated ? `${formatarData(a.birthDate)} (estimada)` : formatarData(a.birthDate)
}

/** "Dourada; mancha branca no peito" (cor, padrão, pelo e resenha que existirem). */
export function textoPelagem(c: AnimalDetail['coat'] | null | undefined): string {
  if (!c) return 'Não informada'
  const partes = [c.color?.label, c.pattern, c.hairType, c.markingsDescription].filter((p): p is string => !!p && p.trim() !== '')
  return partes.length ? partes.join('; ') : 'Não informada'
}

/** Identificadores ativos primeiro: "Microchip 985112004771233". */
export function textosIdentificacao(ids: AnimalIdentifierDto[]): string[] {
  const ativos = ids.filter((i) => i.status === 'ACTIVE')
  return ativos.map((i) => `${ROTULO_IDENTIFICADOR[i.type]} ${i.value}`)
}

/** Selo da lista: a maior severidade com alerta aberto e quantos há nela ("2 críticos"). Nulo sem alertas. */
export function resumoAlertas(a: Pick<AnimalSummary, 'activeAlerts'>): { severidade: 'CRITICAL' | 'WARNING' | 'INFO'; texto: string } | null {
  const { critical, warning, info } = a.activeAlerts
  if (critical > 0) return { severidade: 'CRITICAL', texto: `${critical} ${critical === 1 ? 'crítico' : 'críticos'}` }
  if (warning > 0) return { severidade: 'WARNING', texto: `${warning} atenção` }
  if (info > 0) return { severidade: 'INFO', texto: `${info} ${info === 1 ? 'informativo' : 'informativos'}` }
  return null
}

/** Mensagem curta do contrato quando o tutor está oculto (Observador): nada de dados pessoais no cliente. */
export function tutorVisivel(a: Pick<AnimalSummary, 'tutorRedacted'>): boolean {
  return !a.tutorRedacted
}
