/** Abas da ficha do animal e seu valor na URL (`?aba=`). Puro. */
import type { AbaUi } from '@/types/ui'

export type ChaveAbaFicha = 'historico' | 'vacinas' | 'reproducao' | 'plano-alimentar' | 'genealogia'

export const ABAS_FICHA: (AbaUi & { chave: ChaveAbaFicha })[] = [
  { chave: 'historico', rotulo: 'Histórico' },
  { chave: 'vacinas', rotulo: 'Vacinas' },
  { chave: 'reproducao', rotulo: 'Reprodução' },
  { chave: 'plano-alimentar', rotulo: 'Plano alimentar' },
  { chave: 'genealogia', rotulo: 'Genealogia' },
]

/** Valor da query (string, lista ou ausente) -> aba válida; qualquer outra coisa cai em "historico". */
export function abaDaQuery(valor: unknown): ChaveAbaFicha {
  const v = Array.isArray(valor) ? valor[0] : valor
  return ABAS_FICHA.find((a) => a.chave === v)?.chave ?? 'historico'
}
