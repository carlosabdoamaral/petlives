import type { AnonymizeRequest } from '@/types/admin'

/** Motivos oferecidos na anonimização (telas.md §3.19). O servidor recebe o texto em `reason`. */
export const MOTIVOS_ANONIMIZACAO = [
  { valor: 'TITULAR', rotulo: 'Pedido do titular' },
  { valor: 'FINALIDADE', rotulo: 'Fim da finalidade' },
  { valor: 'OUTRO', rotulo: 'Outro motivo' },
] as const
export type MotivoAnonimizacao = (typeof MOTIVOS_ANONIMIZACAO)[number]['valor']

const normalizar = (s: string): string => s.normalize('NFC').replace(/\s+/g, ' ').trim().toLocaleLowerCase('pt-BR')

/** O nome digitado confere com o do tutor (ignora caixa, espaços repetidos e nas pontas)? Nome vazio nunca confere. */
export function confirmacaoNomeValida(nomeDoTutor: string, digitado: string): boolean {
  const alvo = normalizar(nomeDoTutor)
  return alvo.length > 0 && normalizar(digitado) === alvo
}

/** Monta o corpo do P2. `OUTRO` exige o detalhe; os demais aceitam observação opcional. Devolve null se faltar. */
export function montarPedidoAnonimizacao(motivo: MotivoAnonimizacao | '', detalhe: string): AnonymizeRequest | null {
  const m = MOTIVOS_ANONIMIZACAO.find((x) => x.valor === motivo)
  if (!m) return null
  const extra = detalhe.trim()
  if (m.valor === 'OUTRO' && extra.length === 0) return null
  return { confirmation: 'ANONIMIZAR', reason: extra ? `${m.rotulo}: ${extra}` : m.rotulo }
}
