/** Baixa um conteúdo gerado no navegador (CSV ou JSON). O arquivo nunca passa por serviço externo. */
export function baixarBlob(nomeArquivo: string, blob: Blob): void {
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = nomeArquivo
  a.rel = 'noopener'
  a.style.display = 'none'
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(url), 1000)
}

/** Baixa um objeto como JSON formatado (exportação de dados do titular, LGPD). */
export function baixarJson(nomeArquivo: string, dados: unknown): void {
  baixarBlob(nomeArquivo, new Blob([JSON.stringify(dados, null, 2)], { type: 'application/json;charset=utf-8' }))
}

/** Nome de arquivo seguro: minúsculas, sem acentos nem espaços. */
export function nomeArquivoSeguro(partes: (string | number)[], extensao: string): string {
  const base = partes
    .map((p) => String(p).normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, ''))
    .filter(Boolean)
    .join('-')
  return `${base || 'arquivo'}.${extensao}`
}
