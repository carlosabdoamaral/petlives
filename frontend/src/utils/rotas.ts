/**
 * Valida o destino `volta` do login: só caminho interno (começa com "/", não com "//" nem "/\"),
 * para evitar redirecionamento aberto. Devolve null quando inválido.
 */
export function voltaSegura(valor: unknown): string | null {
  if (typeof valor !== 'string') return null
  if (!valor.startsWith('/') || valor.startsWith('//') || valor.startsWith('/' + String.fromCharCode(92))) return null
  if (/[\u0000-\u001f]/.test(valor)) return null
  if (valor === '/entrar' || valor.startsWith('/entrar?')) return null
  return valor
}

/** Rota da avaliação ambiental de um endereço (usada pela lista de endereços da empresa e pela página de avaliações). */
export function rotaAvaliacaoAmbiental(companyId: string, addressId: string): string {
  return `/cadastros/empresas/${encodeURIComponent(companyId)}/enderecos/${encodeURIComponent(addressId)}/avaliacao`
}
