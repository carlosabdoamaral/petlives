const FOCAVEIS =
  'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])'

/** Elementos que recebem foco por teclado dentro do contêiner, na ordem do documento. */
export function elementosFocaveis(raiz: HTMLElement): HTMLElement[] {
  return Array.from(raiz.querySelectorAll<HTMLElement>(FOCAVEIS)).filter((el) => !el.hasAttribute('hidden') && el.getAttribute('aria-hidden') !== 'true')
}

/** Mantém o Tab dentro do contêiner (foco preso em modais e gavetas). Chame no keydown. */
export function prenderFoco(e: KeyboardEvent, raiz: HTMLElement): void {
  if (e.key !== 'Tab') return
  const lista = elementosFocaveis(raiz)
  if (lista.length === 0) {
    e.preventDefault()
    raiz.focus()
    return
  }
  const primeiro = lista[0]
  const ultimo = lista[lista.length - 1]
  const ativo = document.activeElement
  if (e.shiftKey && (ativo === primeiro || ativo === raiz)) {
    e.preventDefault()
    ultimo.focus()
  } else if (!e.shiftKey && ativo === ultimo) {
    e.preventDefault()
    primeiro.focus()
  }
}
