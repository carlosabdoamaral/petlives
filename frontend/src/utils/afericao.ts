/** Funções puras de aferições: rótulos pt-BR, referência, limite rígido e hidratação (contratos §7.1, VET-25). */
import type { AuthorRef, FieldError, SourceDevice } from '@/types/api'
import type { MeasurementDto, MeasurementType, ReferenceStatus } from '@/types/clinico'
import type { ReferenciaHidratacao, RegraHidratacao } from '@/types/catalogo'
import { formatarNumero } from './formatacao'

export const ROTULO_TIPO: Record<MeasurementType, string> = {
  TEMPERATURE: 'Temperatura',
  HEART_RATE: 'FC',
  RESPIRATORY_RATE: 'FR',
  BLOOD_PRESSURE: 'Pressão arterial',
  CRT: 'TPC',
  WEIGHT: 'Peso',
  BCS: 'ECC',
  HYDRATION: 'Hidratação',
  BODY_MEASUREMENT: 'Medida corporal',
}

/** Nomes por extenso (linhas de aferição do atendimento). */
export const NOME_TIPO: Record<MeasurementType, string> = {
  TEMPERATURE: 'Temperatura',
  HEART_RATE: 'Frequência cardíaca',
  RESPIRATORY_RATE: 'Frequência respiratória',
  BLOOD_PRESSURE: 'Pressão arterial',
  CRT: 'TPC',
  WEIGHT: 'Peso',
  BCS: 'Condição corporal',
  HYDRATION: 'Hidratação',
  BODY_MEASUREMENT: 'Medida corporal',
}

/** Unidade SI da API para o texto exibido ("degC" vira "°C"; FR fica "mpm", T-02). */
export function unidadeExibicao(unidade: string): string {
  switch (unidade) {
    case 'degC':
      return '°C'
    case 'mpm':
      return 'mpm'
    case 'percent':
      return '%'
    case 'score':
      return ''
    default:
      return unidade
  }
}

/** Texto de unidade vindo do semente/erro ("°C", "degC", "mmHg") normalizado para exibição. */
export const normalizarUnidade = unidadeExibicao

const UNIDADE_COM_ESPACO = (u: string): string => (u === '' || u === '%' ? u : ` ${u}`)

/** "39,8 °C", "32,4 kg", "24 mpm", "5 / 9" (ECC com a escala), "10 %". */
export function formatarValorAfericao(m: Pick<MeasurementDto, 'type' | 'numericValue' | 'unit' | 'details'>): string {
  if (m.numericValue === null || m.numericValue === undefined) return '—'
  const u = unidadeExibicao(m.unit)
  if (m.type === 'BCS') {
    const max = typeof m.details?.scaleMax === 'number' ? m.details.scaleMax : null
    return max ? `${formatarNumero(m.numericValue)} / ${max}` : formatarNumero(m.numericValue)
  }
  const casas = m.type === 'HEART_RATE' || m.type === 'RESPIRATORY_RATE' || m.type === 'BLOOD_PRESSURE' ? 0 : undefined
  return `${formatarNumero(m.numericValue, casas)}${UNIDADE_COM_ESPACO(u)}`
}

/** "ref. 60 a 140 bpm", "ref. até 2 s", "ref. a partir de 4". Sem limites: string vazia. */
export function textoReferencia(ref: { min: number | null; max: number | null; unit: string } | null | undefined, prefixo = 'ref.'): string {
  if (!ref || (ref.min === null && ref.max === null)) return ''
  const u = unidadeExibicao(ref.unit)
  const sufixo = UNIDADE_COM_ESPACO(u)
  if (ref.min !== null && ref.max !== null) return `${prefixo} ${formatarNumero(ref.min)} a ${formatarNumero(ref.max)}${sufixo}`
  if (ref.max !== null) return `${prefixo} até ${formatarNumero(ref.max)}${sufixo}`
  return `${prefixo} a partir de ${formatarNumero(ref.min)}${sufixo}`
}

/** Texto de apoio da linha fora da faixa (1B): "Acima da referência (ref. 37,5 a 39,2 °C)". Nulo se dentro da faixa. */
export function textoForaDaFaixa(status: ReferenceStatus, ref: { min: number | null; max: number | null; unit: string } | null | undefined): string | null {
  if (status !== 'ABOVE' && status !== 'BELOW') return null
  const base = status === 'ABOVE' ? 'Acima da referência' : 'Abaixo da referência'
  const r = textoReferencia(ref)
  return r ? `${base} (${r})` : base
}

/** Selo curto da linha do tempo ("Acima da ref."). */
export function seloReferencia(status: ReferenceStatus): { texto: string; sentido: 'up' | 'down' } | null {
  if (status === 'ABOVE') return { texto: 'Acima da ref.', sentido: 'up' }
  if (status === 'BELOW') return { texto: 'Abaixo da ref.', sentido: 'down' }
  return null
}

export interface LimiteRigido {
  campo: string
  mensagem: string
  min: number | null
  max: number | null
  unidade: string
  valorRejeitado: number | null
  sugestao: number | null
}

/** Extrai o primeiro erro `HARD_LIMIT` de um 422 `hard-limit-violation` (padrão 1C). Nulo para qualquer outro erro. */
export function extrairLimiteRigido(e: unknown): LimiteRigido | null {
  // Estrutural (utils não importam services): ProblemaApi tem status, slug, erros, detalhe e titulo.
  if (!e || typeof e !== 'object') return null
  const p = e as { status?: number; slug?: string; erros?: FieldError[]; detalhe?: string | null; titulo?: string }
  if (p.status !== 422) return null
  const erros = Array.isArray(p.erros) ? p.erros : []
  const f: FieldError | undefined = erros.find((x) => x.code === 'HARD_LIMIT') ?? (p.slug === 'hard-limit-violation' ? erros[0] : undefined)
  if (!f && p.slug !== 'hard-limit-violation') return null
  return {
    campo: f?.field ?? 'numericValue',
    mensagem: f?.message || p.detalhe || p.titulo || 'Valor impossível. Verifique a digitação.',
    min: f?.min ?? null,
    max: f?.max ?? null,
    unidade: f?.unit ?? '',
    valorRejeitado: typeof f?.rejectedValue === 'number' ? f.rejectedValue : null,
    sugestao: typeof f?.suggestion === 'number' ? f.suggestion : null,
  }
}

/**
 * "Você quis dizer 39,8 °C? Usar valor". A unidade vem da linha (exibição), não do `FieldError.unit`
 * (a semente usa "°C" e o contrato de exemplo usa "degC").
 */
export function textoSugestao(sugestao: number, unidadeApi: string): string {
  const u = unidadeExibicao(unidadeApi)
  return `Você quis dizer ${formatarNumero(sugestao)}${UNIDADE_COM_ESPACO(u)}? Usar valor`
}

/** Autor para exibição: o backend anonimiza tutor para o Observador (`{ id:null, name:null, profile:"TUTOR" }`). */
export function nomeDoAutor(a: AuthorRef | null | undefined): string {
  if (!a) return 'Sistema'
  if (a.name) return a.profile === 'TUTOR' ? `${a.name} (tutor)` : a.name
  return a.profile === 'TUTOR' ? 'Tutor' : 'Autor não identificado'
}

export const ROTULO_DISPOSITIVO: Record<SourceDevice, string> = {
  APP_ANDROID: 'App Android',
  APP_IOS: 'App iOS',
  WEB_PORTAL: 'Portal web',
  TUTOR_PORTAL: 'Portal do tutor',
  SYSTEM: 'Sistema',
}

export const ROTULO_CONTEXTO: Record<string, string> = {
  REST: 'Em repouso',
  POST_EXERCISE: 'Pós-exercício',
  RESTRAINT_STRESS: 'Contenção ou estresse',
  HOT_ENVIRONMENT: 'Ambiente quente',
  POST_TRANSPORT: 'Pós-transporte',
}

export const ROTULO_PADRAO_RESPIRATORIO: Record<string, string> = {
  NORMAL: 'Normal',
  TACHYPNEA: 'Taquipneia',
  DYSPNEA: 'Dispneia',
  ABDOMINAL: 'Abdominal',
  OPEN_MOUTH: 'Boca aberta',
  PANTING: 'Ofegação',
}

export const ROTULO_VIA_TEMPERATURA: Record<string, string> = {
  RECTAL: 'Retal',
  CLOACAL: 'Cloacal',
  AURICULAR: 'Auricular',
  OTHER: 'Outra',
}

export const ROTULO_METODO_PESO: Record<string, string> = {
  SCALE: 'Balança',
  WEIGHT_TAPE: 'Fita',
  VISUAL_ESTIMATE: 'Estimativa visual',
  FORMULA: 'Fórmula (medidas)',
}

// ---------------------------------------------------------------- hidratação (VET-25, REV-02, REV-03)

/** Níveis da tela (REV-03): agrupamento só do frontend sobre as 6 faixas da API. */
export type NivelHidratacao = 'NORMAL' | 'MILD' | 'MODERATE' | 'SEVERE' | 'SHOCK'

export const ROTULO_NIVEL_HIDRATACAO: Record<NivelHidratacao, string> = {
  NORMAL: 'Sem desidratação detectável',
  MILD: 'Leve',
  MODERATE: 'Moderada',
  SEVERE: 'Grave',
  SHOCK: 'Choque',
}

/** Intervalo de cada nível, para o texto de apoio ("5–6 %"). */
export const INTERVALO_NIVEL_HIDRATACAO: Record<NivelHidratacao, string> = {
  NORMAL: '< 5 %',
  MILD: '5–6 %',
  MODERATE: '6–8 %',
  SEVERE: '8–12 %',
  SHOCK: '> 12 % (só por escolha do veterinário)',
}

/** Nível de uma faixa da API: < 5 normal, 5 a 6 leve, 6 a 8 moderada, 8 a 12 grave, ≥ 12 choque. */
export function nivelDaFaixa(faixa: Pick<ReferenciaHidratacao, 'minPercent'>): NivelHidratacao {
  if (faixa.minPercent < 5) return 'NORMAL'
  if (faixa.minPercent < 6) return 'MILD'
  if (faixa.minPercent < 8) return 'MODERATE'
  if (faixa.minPercent < 12) return 'SEVERE'
  return 'SHOCK'
}

/** Faixas da API (6 na semente) que pertencem ao nível, da menos para a mais grave. */
export function faixasDoNivel(faixas: ReferenciaHidratacao[], nivel: NivelHidratacao): ReferenciaHidratacao[] {
  return faixas.filter((f) => nivelDaFaixa(f) === nivel).sort((a, b) => a.minPercent - b.minPercent)
}

/** Choque (faixa sem regra automática): nunca é sugerido; só entra por escolha explícita do veterinário. */
export const ehFaixaDeChoque = (f: ReferenciaHidratacao): boolean => f.rule === null

/** Faixa inicial ao tocar no nível (escolha explícita do veterinário): a menos grave do nível. */
export function faixaPadraoDoNivel(faixas: ReferenciaHidratacao[], nivel: NivelHidratacao): ReferenciaHidratacao | null {
  return faixasDoNivel(faixas, nivel)[0] ?? null
}

/**
 * Percentual confirmado enviado como `numericValue` (REV-03): a faixa que começa em 0 (< 5 %) grava 0 %;
 * nas demais, o ponto médio (5,5; 7; 9; 11; 13,5), com 1 casa. Sugerido e confirmado usam o mesmo valor.
 */
export function percentualDaFaixa(f: Pick<ReferenciaHidratacao, 'minPercent' | 'maxPercent'>): number {
  if (f.minPercent <= 0) return 0
  return Math.round(((f.minPercent + f.maxPercent) / 2) * 10) / 10
}

/** Sinais de hidratação. `null` = não avaliado: nunca recebe valor padrão (REV-02). */
export interface SinaisHidratacao {
  skinTurgor: 'NORMAL' | 'DECREASED' | 'MARKEDLY_DECREASED' | null
  mucousMembranes: 'MOIST' | 'TACKY' | 'DRY' | null
  enophthalmos: boolean | null
  /** TPC só se foi medido, em campo próprio e opcional. */
  crtSeconds: number | null
}

export const SINAIS_NAO_AVALIADOS: SinaisHidratacao = { skinTurgor: null, mucousMembranes: null, enophthalmos: null, crtSeconds: null }

/** `details` da aferição: só os sinais que o veterinário marcou. Nunca deriva sinal da faixa escolhida. */
export function detalhesDeSinais(s: SinaisHidratacao): Record<string, string | number | boolean> {
  const d: Record<string, string | number | boolean> = {}
  if (s.skinTurgor !== null) d.skinTurgor = s.skinTurgor
  if (s.mucousMembranes !== null) d.mucousMembranes = s.mucousMembranes
  if (s.enophthalmos !== null) d.enophthalmos = s.enophthalmos
  if (s.crtSeconds !== null) d.crtSeconds = s.crtSeconds
  return d
}

/**
 * Sugere a faixa pelos sinais observados (espelha `HydrationRules.suggest` e REV-03). Todos os critérios da regra
 * precisam estar marcados e coincidir: sinal não avaliado nunca casa. Regra que exige TPC (`crtMinSeconds`) só
 * entra com TPC medido; não há "plano B". Choque nunca é sugerido. Vence a mais grave; sem faixa, nulo.
 */
export function sugerirFaixa(sinais: SinaisHidratacao, faixas: ReferenciaHidratacao[]): ReferenciaHidratacao | null {
  const casa = (r: NonNullable<ReferenciaHidratacao['rule']>): boolean => {
    if (Object.keys(r).length === 0) return false
    if (r.mucousMembranes !== undefined && sinais.mucousMembranes !== r.mucousMembranes) return false
    if (r.skinTurgor !== undefined && sinais.skinTurgor !== r.skinTurgor) return false
    if (r.enophthalmos !== undefined && sinais.enophthalmos !== r.enophthalmos) return false
    if (r.crtMinSeconds !== undefined && sinais.crtSeconds === null) return false
    if (sinais.crtSeconds !== null) {
      if (r.crtMaxSeconds !== undefined && sinais.crtSeconds > r.crtMaxSeconds) return false
      if (r.crtMinSeconds !== undefined && sinais.crtSeconds < r.crtMinSeconds) return false
    }
    return true
  }
  const candidatas = faixas.filter((f) => f.rule !== null && casa(f.rule))
  return candidatas.reduce<ReferenciaHidratacao | null>((a, f) => (a === null || f.minPercent > a.minPercent ? f : a), null)
}

// ---------------------------------------------------------------- data e hora do evento

const d2 = (n: number): string => String(n).padStart(2, '0')

/** Valor para `<input type="datetime-local">` (hora local do navegador) a partir de um instante. */
export function paraInputLocal(d: Date = new Date()): string {
  return `${d.getFullYear()}-${d2(d.getMonth() + 1)}-${d2(d.getDate())}T${d2(d.getHours())}:${d2(d.getMinutes())}`
}

/** Instante ISO (UTC, com Z) do valor de um `datetime-local`. Vazio ou inválido devolve null. */
export function deInputLocal(valor: string): string | null {
  if (!valor) return null
  const d = new Date(valor)
  return Number.isNaN(d.getTime()) ? null : d.toISOString()
}

/** UUID dentro de um texto (ex.: `detail` do 409 `encounter-already-open`). */
export function extrairUuid(texto: string | null | undefined): string | null {
  const m = /[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/i.exec(texto ?? '')
  return m ? m[0] : null
}
