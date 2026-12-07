/** Acesso seguro ao localStorage: pode não existir ou lançar erro (aba privada, prévia). */
export function ler<T>(chave: string, validar: (v: unknown) => v is T): T | null {
  try {
    const bruto = localStorage.getItem(chave)
    if (!bruto) return null
    const valor: unknown = JSON.parse(bruto)
    return validar(valor) ? valor : null
  } catch {
    return null
  }
}

export function gravar(chave: string, valor: unknown): void {
  try {
    localStorage.setItem(chave, JSON.stringify(valor))
  } catch {
    /* sem armazenamento: segue só em memória */
  }
}

export function remover(chave: string): void {
  try {
    localStorage.removeItem(chave)
  } catch {
    /* idem */
  }
}

/** Objeto simples (não nulo, não array): ponto de partida para validar cada campo lido. */
export const ehObjeto = (v: unknown): v is Record<string, unknown> => typeof v === 'object' && v !== null && !Array.isArray(v)
