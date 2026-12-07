/**
 * Configuração de tela de cada catálogo (telas.md §3.14 + contratos §5.3): colunas da lista, campos do formulário e
 * mapeamento valores ↔ requisição. Dados e funções puras; sem Vue.
 */
import type { CampoCrud, ColunaCrud, OpcaoUi, SecaoCrud } from '@/types/ui'
import type { FieldError } from '@/types/api'
import type { DoseVacina, ItemCatalogo, Quantity } from '@/types/admin'
import {
  OPCOES_GRUPO_ETARIO,
  OPCOES_PORTE,
  OPCOES_SEVERIDADE,
  OPCOES_TIPO_REGRA,
  OPCOES_QUANTIDADE,
  OPCOES_UNIDADE_ALIMENTO,
  OPCOES_VIA_TEMPERATURA,
  ROTULO_GRUPO_ETARIO,
  ROTULO_PORTE,
  ROTULO_QUANTIDADE,
  UNIDADE_DA_QUANTIDADE,
} from './rotulosAdmin'
import { formatarNumero } from '@/utils/formatacao'

/** Contexto de nomes para as listas (espécies por id). */
export type ContextoCatalogo = { especies: OpcaoUi[] }

export type Valores = Record<string, unknown>

/** Campo do formulário com metadados de conversão. */
export type CampoCatalogo = CampoCrud & {
  /** Só na criação (identidade do item); na edição fica somente leitura. */
  soCriar?: boolean
  /** Vazio vira `null` na requisição (campo opcional). */
  anulavel?: boolean
  /** Texto "10, 100" ↔ lista de números. */
  listaNumeros?: boolean
}

export type DefCatalogo = {
  chave: string
  colunas: (c: ContextoCatalogo) => ColunaCrud[]
  campos: (c: ContextoCatalogo) => CampoCatalogo[]
  /** Campos comparados no histórico de versões. */
  camposDiff: { chave: string; rotulo: string }[]
  /** Campo de busca por texto no catálogo lido do pacote (VET). */
  camposBusca: string[]
}

const nomeDe = (opcoes: OpcaoUi[], id: unknown): string => opcoes.find((o) => o.valor === id)?.rotulo ?? '—'
const faixa = (min: unknown, max: unknown, un = ''): string => {
  const a = typeof min === 'number' ? formatarNumero(min) : null
  const b = typeof max === 'number' ? formatarNumero(max) : null
  const u = un ? ` ${un}` : ''
  if (a !== null && b !== null) return `${a} a ${b}${u}`
  if (a !== null) return `a partir de ${a}${u}`
  if (b !== null) return `até ${b}${u}`
  return '—'
}

const codigo: CampoCatalogo = { chave: 'code', rotulo: 'Código', tipo: 'texto', obrigatorio: true, soCriar: true, apoio: 'Identificador estável, único no catálogo. Não muda depois de criado.' }
const campoEspecie = (c: ContextoCatalogo, extra: Partial<CampoCatalogo> = {}): CampoCatalogo => ({ chave: 'speciesId', rotulo: 'Espécie', tipo: 'select', opcoes: c.especies, ...extra })

export const DEFS_CATALOGO: Record<string, DefCatalogo> = {
  species: {
    chave: 'species',
    colunas: () => [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'code', rotulo: 'Código' },
      { chave: 'scientificName', rotulo: 'Nome científico' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    campos: () => [
      codigo,
      { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
      { chave: 'namePlural', rotulo: 'Nome no plural', tipo: 'texto', anulavel: true },
      { chave: 'scientificName', rotulo: 'Nome científico', tipo: 'texto', anulavel: true },
      { chave: 'bcsScaleCode', rotulo: 'Código da escala de condição corporal', tipo: 'texto', anulavel: true, apoio: 'Ex.: DOG_1_9 (catálogo de escalas, somente leitura).' },
      { chave: 'neonateMaxDays', rotulo: 'Neonato até (dias)', tipo: 'numero', anulavel: true },
      { chave: 'youngMaxDays', rotulo: 'Jovem até (dias)', tipo: 'numero', anulavel: true },
      { chave: 'usesSizeClass', rotulo: 'Usa porte nas faixas de referência', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'vaccineAlertLeadDays', rotulo: 'Antecedência do aviso de vacina (dias)', tipo: 'numero', anulavel: true },
      { chave: 'bpAlertsEnabled', rotulo: 'Alertas de pressão arterial', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'displayOrder', rotulo: 'Ordem de exibição', tipo: 'numero', obrigatorio: true },
    ],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }],
    camposBusca: ['name', 'code', 'scientificName'],
  },
  breeds: {
    chave: 'breeds',
    colunas: (c) => [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'speciesId', rotulo: 'Espécie', formatar: (v) => nomeDe(c.especies, v) },
      { chave: 'adultWeightMinKg', rotulo: 'Peso adulto', formatar: (_v, l) => faixa(l.adultWeightMinKg, l.adultWeightMaxKg, 'kg') },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    campos: (c) => [
      codigo,
      campoEspecie(c, { obrigatorio: true, soCriar: true }),
      { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
      { chave: 'brachycephalic', rotulo: 'Braquicefálica', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'adultWeightMinKg', rotulo: 'Peso adulto mínimo (kg)', tipo: 'numero', anulavel: true },
      { chave: 'adultWeightMaxKg', rotulo: 'Peso adulto máximo (kg)', tipo: 'numero', anulavel: true },
    ],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }],
    camposBusca: ['name', 'code'],
  },
  'coat-colors': {
    chave: 'coat-colors',
    colunas: (c) => [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'speciesId', rotulo: 'Espécie', formatar: (v) => nomeDe(c.especies, v) },
    ],
    campos: (c) => [codigo, campoEspecie(c, { obrigatorio: true, soCriar: true }), { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true }],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }],
    camposBusca: ['name', 'code'],
  },
  vaccines: {
    chave: 'vaccines',
    colunas: (c) => [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'speciesId', rotulo: 'Espécie', formatar: (v) => nomeDe(c.especies, v) },
      { chave: 'doses', rotulo: 'Doses', formatar: (v) => (Array.isArray(v) ? String(v.length) : '—') },
      { chave: 'boosterIntervalDays', rotulo: 'Reforço', formatar: (v) => (typeof v === 'number' ? `a cada ${formatarNumero(v)} dias` : '—') },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    campos: (c) => [
      codigo,
      { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
      campoEspecie(c, { obrigatorio: true, soCriar: true }),
      { chave: 'core', rotulo: 'Vacina essencial', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'generatesSchedule', rotulo: 'Gera agenda de doses', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'boosterIntervalDays', rotulo: 'Intervalo do reforço (dias)', tipo: 'numero', anulavel: true },
      { chave: 'withdrawalNote', rotulo: 'Observação de carência', tipo: 'area', linhas: 2, anulavel: true },
      { chave: 'notes', rotulo: 'Observações', tipo: 'area', linhas: 3, anulavel: true },
    ],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }, { chave: 'boosterIntervalDays', rotulo: 'Intervalo do reforço (dias)' }, { chave: 'doses', rotulo: 'Doses' }],
    camposBusca: ['name', 'code'],
  },
  foods: {
    chave: 'foods',
    colunas: (c) => [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'category', rotulo: 'Categoria' },
      { chave: 'defaultUnit', rotulo: 'Unidade' },
      { chave: 'speciesId', rotulo: 'Espécie', formatar: (v) => (v ? nomeDe(c.especies, v) : 'Todas') },
    ],
    campos: (c) => [
      codigo,
      { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
      { chave: 'category', rotulo: 'Categoria', tipo: 'texto', anulavel: true, apoio: 'Ex.: ração seca, ração úmida, terapêutica, natural.' },
      { chave: 'defaultUnit', rotulo: 'Unidade padrão', tipo: 'select', opcoes: OPCOES_UNIDADE_ALIMENTO, obrigatorio: true },
      campoEspecie(c, { anulavel: true, apoio: 'Deixe em branco para todas as espécies.' }),
    ],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }],
    camposBusca: ['name', 'code', 'category'],
  },
  'reference-ranges': {
    chave: 'reference-ranges',
    colunas: (c) => [
      { chave: 'quantity', rotulo: 'Parâmetro', titulo: true, formatar: (v) => ROTULO_QUANTIDADE[v as Quantity] ?? String(v ?? '—') },
      {
        chave: 'speciesId',
        rotulo: 'Espécie, idade e porte',
        formatar: (_v, l) =>
          [nomeDe(c.especies, l.speciesId), ROTULO_GRUPO_ETARIO[l.ageGroup as keyof typeof ROTULO_GRUPO_ETARIO] ?? '', l.sizeClass ? ROTULO_PORTE[String(l.sizeClass)] : '']
            .filter(Boolean)
            .join(' · '),
      },
      { chave: 'minValue', rotulo: 'Faixa', formatar: (_v, l) => faixa(l.minValue, l.maxValue, String(l.unit ?? '')) },
      { chave: 'versao', rotulo: 'Versão' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    campos: (c) => [
      codigo,
      campoEspecie(c, { obrigatorio: true, soCriar: true }),
      { chave: 'quantity', rotulo: 'Parâmetro', tipo: 'select', opcoes: OPCOES_QUANTIDADE, obrigatorio: true, soCriar: true },
      { chave: 'ageGroup', rotulo: 'Faixa etária', tipo: 'select', opcoes: OPCOES_GRUPO_ETARIO, obrigatorio: true, soCriar: true },
      { chave: 'sizeClass', rotulo: 'Porte', tipo: 'select', opcoes: OPCOES_PORTE, anulavel: true, soCriar: true, apoio: 'Só para espécies que usam porte.' },
      { chave: 'temperatureRoute', rotulo: 'Via de aferição da temperatura', tipo: 'select', opcoes: OPCOES_VIA_TEMPERATURA, anulavel: true, soCriar: true },
      { chave: 'minValue', rotulo: 'Mínimo', tipo: 'numero', anulavel: true },
      { chave: 'maxValue', rotulo: 'Máximo', tipo: 'numero', anulavel: true },
      { chave: 'unit', rotulo: 'Unidade', tipo: 'texto', obrigatorio: true, apoio: 'Unidade do Sistema Internacional da grandeza (°C, bpm, mpm, mmHg, s, kg).' },
      { chave: 'source', rotulo: 'Fonte bibliográfica', tipo: 'area', linhas: 3, anulavel: true },
    ],
    camposDiff: [{ chave: 'minValue', rotulo: 'Mínimo' }, { chave: 'maxValue', rotulo: 'Máximo' }, { chave: 'unit', rotulo: 'Unidade' }, { chave: 'source', rotulo: 'Fonte' }],
    camposBusca: ['code'],
  },
  'hard-limits': {
    chave: 'hard-limits',
    colunas: (c) => [
      { chave: 'quantity', rotulo: 'Parâmetro', titulo: true, formatar: (v) => ROTULO_QUANTIDADE[v as Quantity] ?? String(v ?? '—') },
      { chave: 'speciesId', rotulo: 'Espécie', formatar: (v) => (v ? nomeDe(c.especies, v) : 'Todas') },
      { chave: 'minValue', rotulo: 'Aceito de/até', formatar: (_v, l) => faixa(l.minValue, l.maxValue, String(l.unit ?? '')) },
      { chave: 'versao', rotulo: 'Versão' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    campos: (c) => [
      codigo,
      campoEspecie(c, { anulavel: true, soCriar: true, apoio: 'Deixe em branco para valer para todas as espécies.' }),
      { chave: 'quantity', rotulo: 'Parâmetro', tipo: 'select', opcoes: OPCOES_QUANTIDADE, obrigatorio: true, soCriar: true },
      { chave: 'minValue', rotulo: 'Mínimo físico', tipo: 'numero', anulavel: true },
      { chave: 'minExclusive', rotulo: 'Mínimo exclusivo (valor deve ser maior que o mínimo)', tipo: 'sim-nao', obrigatorio: true },
      { chave: 'maxValue', rotulo: 'Máximo físico', tipo: 'numero', anulavel: true },
      { chave: 'unit', rotulo: 'Unidade', tipo: 'texto', obrigatorio: true },
      { chave: 'suggestionDivisors', rotulo: 'Divisores para sugerir correção', tipo: 'texto', listaNumeros: true, apoio: 'Ex.: 10 sugere 39,8 para 398. Separe por vírgula.' },
    ],
    camposDiff: [{ chave: 'minValue', rotulo: 'Mínimo' }, { chave: 'maxValue', rotulo: 'Máximo' }, { chave: 'minExclusive', rotulo: 'Mínimo exclusivo' }, { chave: 'unit', rotulo: 'Unidade' }, { chave: 'suggestionDivisors', rotulo: 'Divisores' }],
    camposBusca: ['code'],
  },
  'alert-rules': {
    chave: 'alert-rules',
    colunas: () => [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'name', rotulo: 'Descrição' },
      { chave: 'severity', rotulo: 'Severidade' },
      { chave: 'versao', rotulo: 'Versão' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
    // Os campos simples; `params` tem editor próprio (RegraAlertaFormView) ou JSON na sugestão.
    campos: (c) => [
      codigo,
      { chave: 'name', rotulo: 'Nome', tipo: 'texto', obrigatorio: true },
      { chave: 'type', rotulo: 'Tipo da regra', tipo: 'select', opcoes: OPCOES_TIPO_REGRA, obrigatorio: true },
      { chave: 'severity', rotulo: 'Severidade', tipo: 'select', opcoes: OPCOES_SEVERIDADE, obrigatorio: true },
      campoEspecie(c, { anulavel: true, apoio: 'Deixe em branco para valer para todas as espécies.' }),
      { chave: 'quantity', rotulo: 'Parâmetro', tipo: 'select', opcoes: OPCOES_QUANTIDADE, anulavel: true },
      { chave: 'description', rotulo: 'Descrição exibida no alerta', tipo: 'area', linhas: 3, obrigatorio: true, apoio: 'Texto de apoio, sem diagnóstico. A conduta é do veterinário.' },
    ],
    camposDiff: [{ chave: 'name', rotulo: 'Nome' }, { chave: 'severity', rotulo: 'Severidade' }, { chave: 'params', rotulo: 'Parâmetros' }, { chave: 'description', rotulo: 'Descrição' }],
    camposBusca: ['code', 'name', 'description'],
  },
}

// ---------------------------------------------------------------- catálogos somente leitura (pacote W3)

export type DefLeitura = { colunas: ColunaCrud[]; chaveLinha: string }
const sim = (v: unknown): string => (v === true ? 'Sim' : v === false ? 'Não' : '—')
const val = (v: unknown): string => (v === null || v === undefined || v === '' ? '—' : typeof v === 'object' ? JSON.stringify(v) : String(v))

export const DEFS_LEITURA: Record<string, DefLeitura> = {
  bcsScales: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'code', rotulo: 'Código' },
      { chave: 'aptitude', rotulo: 'Aptidão', formatar: val },
      { chave: 'minScore', rotulo: 'Escala', formatar: (_v, l) => faixa(l.minScore, l.maxScore) },
      { chave: 'idealMin', rotulo: 'Ideal', formatar: (_v, l) => faixa(l.idealMin, l.idealMax) },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  gestationReferences: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'meanDays', rotulo: 'Duração média (dias)', formatar: val },
      { chave: 'minDays', rotulo: 'Faixa (dias)', formatar: (_v, l) => faixa(l.minDays, l.maxDays) },
      { chave: 'alertDaysBefore', rotulo: 'Aviso antes (dias)', formatar: val },
      { chave: 'overdueAfterDays', rotulo: 'Atraso após (dias)', formatar: val },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  bodyMeasurementTypes: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'name', rotulo: 'Nome', titulo: true },
      { chave: 'code', rotulo: 'Código' },
      { chave: 'unit', rotulo: 'Unidade' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  weightFormulas: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'expression', rotulo: 'Expressão', formatar: val },
      { chave: 'unit', rotulo: 'Unidade' },
      { chave: 'applicability', rotulo: 'Aplicabilidade', formatar: val },
      { chave: 'expectedErrorPercent', rotulo: 'Erro esperado (%)', formatar: val },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  breedPredispositions: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'condition', rotulo: 'Condição', formatar: val },
      { chave: 'relatedQuantity', rotulo: 'Grandeza', formatar: (v) => ROTULO_QUANTIDADE[v as Quantity] ?? val(v) },
      { chave: 'alertRuleCode', rotulo: 'Regra de alerta', formatar: val },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  anamnesisTemplates: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'sections', rotulo: 'Seções', formatar: (v) => (Array.isArray(v) ? String(v.length) : '—') },
      { chave: 'versao', rotulo: 'Versão' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  environmentChecklistItems: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'label', rotulo: 'Item', titulo: true },
      { chave: 'groupLabel', rotulo: 'Grupo' },
      { chave: 'critical', rotulo: 'Crítico', formatar: sim },
      { chave: 'displayOrder', rotulo: 'Ordem', formatar: val },
    ],
  },
  clinicalSettings: {
    chaveLinha: 'code',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'value', rotulo: 'Valor', formatar: val },
      { chave: 'versao', rotulo: 'Versão' },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  dismissReasons: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'label', rotulo: 'Motivo', titulo: true },
      { chave: 'code', rotulo: 'Código' },
      { chave: 'requiresNote', rotulo: 'Exige observação', formatar: sim },
      { chave: 'displayOrder', rotulo: 'Ordem', formatar: val },
    ],
  },
  hydrationReferences: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'code', rotulo: 'Código', titulo: true },
      { chave: 'minPercent', rotulo: 'Desidratação (%)', formatar: (_v, l) => faixa(l.minPercent, l.maxPercent) },
      { chave: 'signs', rotulo: 'Sinais', formatar: val },
      { chave: 'validado', rotulo: 'Validação' },
    ],
  },
  completenessFields: {
    chaveLinha: 'id',
    colunas: [
      { chave: 'label', rotulo: 'Campo', titulo: true },
      { chave: 'entity', rotulo: 'Entidade' },
      { chave: 'fieldPath', rotulo: 'Caminho' },
      { chave: 'weight', rotulo: 'Peso', formatar: val },
    ],
  },
}

// ---------------------------------------------------------------- formulário ↔ requisição

export function secoesDoFormulario(campos: CampoCatalogo[], editando: boolean): SecaoCrud[] {
  const lista: CampoCrud[] = campos.map((c) => (editando && c.soCriar ? { ...c, somenteLeitura: true, obrigatorio: false } : c))
  return [{ campos: lista }]
}

const vazio = (v: unknown): boolean => v === null || v === undefined || v === ''

/** Valores iniciais do formulário a partir do item (ou vazios na criação). */
export function valoresIniciais(campos: CampoCatalogo[], item: ItemCatalogo | null): Valores {
  const v: Valores = {}
  for (const c of campos) {
    const bruto = item?.[c.chave]
    if (c.listaNumeros) v[c.chave] = Array.isArray(bruto) ? bruto.join(', ') : item ? '' : '10'
    else if (c.tipo === 'sim-nao') v[c.chave] = typeof bruto === 'boolean' ? bruto : item ? null : null
    else v[c.chave] = bruto === undefined || bruto === null ? '' : bruto
  }
  return v
}

function normalizar(c: CampoCatalogo, bruto: unknown): { valor: unknown; erro?: string } {
  if (c.listaNumeros) {
    const partes = String(bruto ?? '').split(/[;,\s]+/).filter(Boolean)
    const nums = partes.map((p) => Number(p.replace(',', '.')))
    if (nums.some((n) => !Number.isFinite(n) || n <= 0)) return { valor: null, erro: 'Informe números maiores que zero separados por vírgula.' }
    return { valor: nums }
  }
  if (c.tipo === 'numero') {
    if (vazio(bruto)) return { valor: null }
    if (typeof bruto !== 'number') return { valor: null, erro: 'Informe um número válido.' }
    return { valor: bruto }
  }
  if (c.tipo === 'sim-nao') return { valor: typeof bruto === 'boolean' ? bruto : null }
  const t = typeof bruto === 'string' ? bruto.trim() : bruto
  return { valor: vazio(t) ? null : t }
}

export type CorpoCatalogo = { corpo: Record<string, unknown>; erros: FieldError[] }

/**
 * Converte os valores do formulário na requisição K3 (criação) ou K4 (edição: só campos alterados + `baseVersion`).
 * Erros locais voltam como `FieldError` (mesmo formato dos erros da API).
 */
export function montarCorpo(campos: CampoCatalogo[], valores: Valores, original: ItemCatalogo | null, extras: Record<string, unknown> = {}): CorpoCatalogo {
  const erros: FieldError[] = []
  const corpo: Record<string, unknown> = {}
  const editando = original !== null
  for (const c of campos) {
    if (editando && c.soCriar) continue
    const { valor, erro } = normalizar(c, valores[c.chave])
    if (erro) {
      erros.push({ field: c.chave, code: 'INVALID_FORMAT', message: erro })
      continue
    }
    const obrigatorio = c.obrigatorio === true && !c.anulavel
    if (obrigatorio && (valor === null || valor === '')) {
      erros.push({ field: c.chave, code: 'REQUIRED', message: 'Campo obrigatório.' })
      continue
    }
    if (editando) {
      const antes = original[c.chave]
      if (JSON.stringify(antes ?? null) === JSON.stringify(valor)) continue
    } else if (valor === null && !c.anulavel) {
      continue
    }
    corpo[c.chave] = valor
  }
  if (editando) corpo.baseVersion = original.version
  Object.assign(corpo, extras)
  return { corpo, erros }
}

/** Unidade sugerida quando o parâmetro muda e a unidade está vazia. */
export function unidadeSugerida(quantity: unknown): string {
  return UNIDADE_DA_QUANTIDADE[quantity as Quantity] ?? ''
}

// ---------------------------------------------------------------- doses de vacina

export function dosesIniciais(item: ItemCatalogo | null): DoseVacina[] {
  const doses = item?.doses
  return Array.isArray(doses) ? (doses as DoseVacina[]).map((d) => ({ ...d })) : []
}

/** Doses prontas para a requisição (o PATCH substitui o conjunto inteiro). Gera `code` quando falta. */
export function dosesParaRequisicao(doses: DoseVacina[], codigoVacina: string): DoseVacina[] {
  return doses.map((d, i) => ({
    ...(d.id ? { id: d.id } : {}),
    code: d.code?.trim() || `${codigoVacina}-D${i + 1}`,
    doseNumber: i + 1,
    label: d.label.trim(),
    ageWeeks: d.ageWeeks ?? null,
    intervalDaysFromPrevious: d.intervalDaysFromPrevious ?? null,
  }))
}

/** Chave da lista do pacote `CatalogBundle` (contratos §9.1) para cada catálogo editável. */
export const CHAVE_PACOTE: Record<string, string> = {
  species: 'species',
  breeds: 'breeds',
  'coat-colors': 'coatColors',
  vaccines: 'vaccines',
  foods: 'foods',
  'reference-ranges': 'referenceRanges',
  'hard-limits': 'hardLimits',
  'alert-rules': 'alertRules',
}

export function validarDoses(doses: DoseVacina[]): string {
  if (doses.some((d) => !d.label.trim())) return 'Dê um nome a cada dose (ex.: "1ª dose").'
  return ''
}
