/** Contador de FC/FR por toque (telas.md §3.9): projeção do valor por minuto. */

export type JanelaContagem = 15 | 30

export interface ProjecaoContagem {
  /** Multiplicador (60 / janela): 15 s = 4, 30 s = 2. */
  fator: number
  /** Valor por minuto projetado. */
  valor: number
  /** Janela ainda não completou: o valor é uma projeção. */
  parcial: boolean
  /** "6 × 4 = 24 rpm (parcial)". */
  texto: string
}

/**
 * Projeta toques contados em `decorridoMs` para o minuto. `unidade`: "rpm" (FR) ou "bpm" (FC).
 * A contagem é parcial enquanto o tempo decorrido for menor que a janela.
 */
export function projetarContagem(toques: number, decorridoMs: number, janelaSeg: JanelaContagem, unidade: 'rpm' | 'bpm'): ProjecaoContagem {
  const fator = 60 / janelaSeg
  const valor = Math.round(toques * fator)
  const parcial = decorridoMs < janelaSeg * 1000
  return { fator, valor, parcial, texto: `${toques} × ${fator} = ${valor} ${unidade}${parcial ? ' (parcial)' : ''}` }
}

/** "00:09" a partir de milissegundos (trunca para segundos inteiros). */
export function formatarCronometro(ms: number): string {
  const s = Math.max(0, Math.floor(ms / 1000))
  const mm = String(Math.floor(s / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${mm}:${ss}`
}
