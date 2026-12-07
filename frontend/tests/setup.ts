// Ambiente de testes: usa o storage do jsdom (Node 25+ expõe um localStorage global próprio que o encobre)
// e limpa o armazenamento entre testes.
import { afterEach } from 'vitest'

declare const jsdom: { window: Window } | undefined

if (typeof jsdom !== 'undefined') {
  for (const nome of ['localStorage', 'sessionStorage'] as const) {
    Object.defineProperty(globalThis, nome, { configurable: true, value: jsdom.window[nome] })
  }
}

// jsdom não implementa scrollTo (o router chama a cada navegação).
window.scrollTo = (() => undefined) as typeof window.scrollTo

afterEach(() => localStorage.clear())
