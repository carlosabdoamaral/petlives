let contador = 0

/** Id único e estável por instância, para `aria-labelledby`/`aria-describedby`/`for`. Nunca use id fixo em componente reutilizável. */
export function novoId(prefixo = 'pl'): string {
  contador += 1
  return `${prefixo}-${contador}`
}
