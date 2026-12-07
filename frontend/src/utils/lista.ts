import type { Page } from '@/types/api'

/**
 * Listagens por animal (V2, F2) não têm o formato de resposta explícito no contrato; o §1.2 diz que toda listagem
 * é `Page<T>`. Aceita as duas formas (Page ou array) para não quebrar se o backend devolver array puro.
 */
export function comoLista<T>(resposta: Page<T> | T[] | null | undefined): T[] {
  if (!resposta) return []
  return Array.isArray(resposta) ? resposta : (resposta.items ?? [])
}
