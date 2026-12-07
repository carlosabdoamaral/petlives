import type { ItemCatalogo } from '@/types/admin'

/**
 * Catálogos clínicos versionados (ADR-015, contratos §5.3 K4): alterar um valor cria uma nova linha com
 * `ruleVersion + 1` e retira a anterior; nada é apagado.
 */
export type VersaoCatalogo = {
  item: ItemCatalogo
  versao: number
  /** Versão em uso (ativa e não retirada). */
  vigente: boolean
  retiredAt: string | null
}

export type DiferencaCampo = { chave: string; rotulo: string; antes: string; depois: string }

/** "v3" (ou "v1" quando o servidor não informa). */
export function rotuloVersao(item: Pick<ItemCatalogo, 'ruleVersion'>): string {
  return `v${item.ruleVersion ?? 1}`
}

/** A linha é a versão em uso? */
export function ehVigente(item: Pick<ItemCatalogo, 'active' | 'retiredAt'>): boolean {
  return item.active !== false && !item.retiredAt
}

/** Histórico de um `code`: mais recente primeiro. */
export function montarHistoricoVersoes(itens: ItemCatalogo[]): VersaoCatalogo[] {
  return [...itens]
    .sort((a, b) => (b.ruleVersion ?? 1) - (a.ruleVersion ?? 1))
    .map((item) => ({ item, versao: item.ruleVersion ?? 1, vigente: ehVigente(item), retiredAt: item.retiredAt ?? null }))
}

const texto = (v: unknown): string => {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'boolean') return v ? 'Sim' : 'Não'
  if (Array.isArray(v)) return v.map(texto).join(', ')
  if (typeof v === 'object') return JSON.stringify(v)
  if (typeof v === 'number') return String(v).replace('.', ',')
  return String(v)
}

/** O que mudou entre duas versões, nos campos informados (ex.: "Máximo: 39,2 → 39,5"). */
export function diferencasEntreVersoes(anterior: ItemCatalogo, atual: ItemCatalogo, campos: { chave: string; rotulo: string }[]): DiferencaCampo[] {
  const saida: DiferencaCampo[] = []
  for (const c of campos) {
    const a = anterior[c.chave]
    const b = atual[c.chave]
    if (JSON.stringify(a ?? null) !== JSON.stringify(b ?? null)) saida.push({ chave: c.chave, rotulo: c.rotulo, antes: texto(a), depois: texto(b) })
  }
  return saida
}
