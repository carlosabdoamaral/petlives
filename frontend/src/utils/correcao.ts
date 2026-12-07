/**
 * Regras de formulário das correções R1 a R6 (contratos §7 introdução e §7.2). Puro.
 * O motivo (`correctionReason`) é obrigatório e tem de 5 a 500 caracteres, sem contar espaços nas pontas.
 */
import { lerDecimal } from './formatacao'

export const MOTIVO_CORRECAO_MIN = 5
export const MOTIVO_CORRECAO_MAX = 500

/** Texto de erro do motivo da correção (vazio quando válido). Única definição usada por todas as telas. */
export function erroMotivoCorrecao(motivo: string): string {
  const m = motivo.trim()
  if (m.length < MOTIVO_CORRECAO_MIN) return `Explique o motivo da correção (mínimo ${MOTIVO_CORRECAO_MIN} caracteres).`
  if (m.length > MOTIVO_CORRECAO_MAX) return `O motivo passa de ${MOTIVO_CORRECAO_MAX} caracteres.`
  return ''
}

export const motivoCorrecaoValido = (motivo: string): boolean => erroMotivoCorrecao(motivo) === ''

export interface ResultadoCorrecao {
  /** Valor novo lido (null se vazio ou inválido). */
  valor: number | null
  erroValor: string
  erroMotivo: string
  /** Só habilita "Salvar correção" com valor novo diferente do atual e motivo válido. */
  valido: boolean
}

/** R1 (aferição numérica): o valor novo precisa existir e mudar. */
export function validarValorCorrecao(textoValor: string, valorAtual: number | null): { valor: number | null; erro: string } {
  const valor = lerDecimal(textoValor)
  let erro = ''
  if (textoValor.trim() !== '' && valor === null) erro = 'Digite um número, por exemplo 32,4.'
  else if (valor !== null && valorAtual !== null && valor === valorAtual) erro = 'O valor novo precisa ser diferente do atual.'
  return { valor, erro }
}

/**
 * R1: valor novo diferente do atual + motivo de 5 a 500 caracteres. O erro do motivo só aparece depois que o usuário
 * começa a escrever (motivo vazio não mostra erro; o botão fica desabilitado).
 */
export function validarCorrecao(textoValor: string, valorAtual: number | null, motivo: string): ResultadoCorrecao {
  const { valor, erro: erroValor } = validarValorCorrecao(textoValor, valorAtual)
  const m = motivo.trim()
  const erroMotivo = m.length > 0 ? erroMotivoCorrecao(motivo) : ''
  return { valor, erroValor, erroMotivo, valido: valor !== null && erroValor === '' && motivoCorrecaoValido(motivo) }
}
