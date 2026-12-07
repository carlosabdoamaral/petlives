/** Contador de FC/FR por toque (telas.md §3.9, REV-01): projeção do valor por minuto. */

export type JanelaContagem = 15 | 30 | 60

/** Abaixo disso a projeção amplifica demais o erro de 1 toque: "Usar valor" fica bloqueado (REV-01). */
export const SEGUNDOS_MINIMOS_CONTAGEM = 10

export const JANELAS_CONTAGEM: readonly JanelaContagem[] = [15, 30, 60]

/** Espécies de grande porte, cuja FR é baixa (8 a 16 mpm): janela padrão de 60 s (REV-01). */
const ESPECIES_JANELA_FR_LONGA = new Set(['EQUINE', 'BOVINE', 'OVINE', 'CAPRINE', 'SWINE'])

/** Janela padrão: FC 15 s; FR 30 s em pets e 60 s em equino, bovino, ovino, caprino e suíno (REV-01). */
export function janelaPadrao(modo: 'FC' | 'FR', speciesCode?: string | null): JanelaContagem {
  if (modo === 'FC') return 15
  return speciesCode && ESPECIES_JANELA_FR_LONGA.has(speciesCode) ? 60 : 30
}

export interface ProjecaoContagem {
  /** Segundos efetivamente contados: o tempo decorrido (1 casa) enquanto a janela não fechou; a janela inteira depois. */
  segundos: number
  /** Multiplicador (60 / segundos efetivos). */
  fator: number
  /** Valor por minuto projetado. */
  valor: number
  /** Janela ainda não completou: o valor é uma projeção do tempo decorrido. */
  parcial: boolean
  /** Há tempo suficiente (≥ 10 s) para usar o valor. */
  utilizavel: boolean
  /** "6 × 60 ÷ 7 s = 51 bpm (parcial)". */
  texto: string
}

/**
 * Projeta toques contados em `decorridoMs` para o minuto: toques × 60 ÷ segundos efetivamente contados.
 * Com a janela incompleta usa o tempo decorrido (nunca a janela). `unidade`: "mpm" (FR) ou "bpm" (FC).
 */
export function projetarContagem(toques: number, decorridoMs: number, janelaSeg: JanelaContagem, unidade: 'mpm' | 'bpm'): ProjecaoContagem {
  const parcial = decorridoMs < janelaSeg * 1000
  const segundos = parcial ? Math.round(Math.max(decorridoMs, 0) / 100) / 10 : janelaSeg
  const utilizavel = segundos >= SEGUNDOS_MINIMOS_CONTAGEM
  const fator = segundos > 0 ? 60 / segundos : 0
  const valor = segundos > 0 ? Math.round((toques * 60) / segundos) : 0
  const sufixo = parcial ? ' (parcial)' : ''
  const textoSeg = String(segundos).replace('.', ',')
  const texto = segundos > 0 ? `${toques} × 60 ÷ ${textoSeg} s = ${valor} ${unidade}${sufixo}` : ''
  return { segundos, fator, valor, parcial, utilizavel, texto }
}

/** "00:09" a partir de milissegundos (trunca para segundos inteiros). */
export function formatarCronometro(ms: number): string {
  const s = Math.max(0, Math.floor(ms / 1000))
  const mm = String(Math.floor(s / 60)).padStart(2, '0')
  const ss = String(s % 60).padStart(2, '0')
  return `${mm}:${ss}`
}
