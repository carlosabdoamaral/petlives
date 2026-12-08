/**
 * Versões de registros clínicos (append-only): uma correção aponta para a versão anterior por `previousVersionId`.
 * As listagens por aba (V2, Q2, F5) podem trazer a original junto da correção; aqui ela vira "versão original,
 * preservada" sob a vigente, em vez de uma linha comum (sem ação de corrigir).
 */
export interface Versionado {
  id: string
  previousVersionId: string | null
}

export interface ItemComVersoes<T extends Versionado> {
  /** Versão vigente (nenhuma outra da lista a substitui). */
  vigente: T
  /** Versões anteriores presentes na lista, da mais recente para a mais antiga. */
  originais: T[]
}

/** Separa as versões vigentes das substituídas, mantendo a ordem da lista. */
export function agruparVersoes<T extends Versionado>(itens: T[]): ItemComVersoes<T>[] {
  const porId = new Map(itens.map((i) => [i.id, i]))
  const substituidas = new Set(itens.map((i) => i.previousVersionId).filter((id): id is string => id !== null && porId.has(id)))
  return itens
    .filter((i) => !substituidas.has(i.id))
    .map((vigente) => {
      const originais: T[] = []
      let anterior = vigente.previousVersionId ? porId.get(vigente.previousVersionId) : undefined
      const vistos = new Set<string>([vigente.id])
      while (anterior && !vistos.has(anterior.id)) {
        originais.push(anterior)
        vistos.add(anterior.id)
        anterior = anterior.previousVersionId ? porId.get(anterior.previousVersionId) : undefined
      }
      return { vigente, originais }
    })
}
