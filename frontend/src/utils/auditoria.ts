/** Apresentação do campo `changes` do log de auditoria (contratos §5.5): PII vem mascarada como `{ "changed": true }`. */
export type LinhaMudanca = { campo: string; texto: string }

const valor = (v: unknown): string => {
  if (v === null || v === undefined || v === '') return '—'
  if (typeof v === 'boolean') return v ? 'Sim' : 'Não'
  if (typeof v === 'number') return String(v).replace('.', ',')
  if (typeof v === 'string') return v
  return JSON.stringify(v)
}

const PARES: [string, string][] = [['from', 'to'], ['before', 'after'], ['old', 'new'], ['antes', 'depois']]

export function linhasDeMudanca(changes: Record<string, unknown> | null | undefined): LinhaMudanca[] {
  if (!changes) return []
  return Object.entries(changes).map(([campo, v]) => {
    if (Array.isArray(v) && v.length === 2) return { campo, texto: `${valor(v[0])} → ${valor(v[1])}` }
    if (v !== null && typeof v === 'object') {
      const o = v as Record<string, unknown>
      if (o.changed === true) return { campo, texto: 'alterado (valor protegido)' }
      for (const [a, b] of PARES) if (a in o && b in o) return { campo, texto: `${valor(o[a])} → ${valor(o[b])}` }
    }
    return { campo, texto: valor(v) }
  })
}

/** Resumo de uma linha ("peso: 23,1 → 32,1; nome: alterado (valor protegido)"). */
export function resumoMudancas(changes: Record<string, unknown> | null | undefined, max = 3): string {
  const linhas = linhasDeMudanca(changes)
  if (linhas.length === 0) return '—'
  const exibidas = linhas.slice(0, max).map((l) => `${l.campo}: ${l.texto}`)
  return linhas.length > max ? `${exibidas.join('; ')} e mais ${linhas.length - max}` : exibidas.join('; ')
}
