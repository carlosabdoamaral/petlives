/** Regras de formulário da correção de aferição (contratos §7.2 R1, telas.md §3.10). Puro. */
import { lerDecimal } from './formatacao'

export const MOTIVO_MINIMO = 10

export interface ResultadoCorrecao {
  /** Valor novo lido (null se vazio ou inválido). */
  valor: number | null
  erroValor: string
  erroMotivo: string
  /** Só habilita "Salvar correção" com valor novo diferente do atual e motivo com o mínimo de caracteres. */
  valido: boolean
}

/** O motivo é obrigatório (mínimo 10 caracteres sem contar espaços nas pontas) e o valor novo precisa mudar. */
export function validarCorrecao(textoValor: string, valorAtual: number | null, motivo: string): ResultadoCorrecao {
  const valor = lerDecimal(textoValor)
  const m = motivo.trim()
  let erroValor = ''
  if (textoValor.trim() !== '' && valor === null) erroValor = 'Digite um número, por exemplo 32,4.'
  else if (valor !== null && valorAtual !== null && valor === valorAtual) erroValor = 'O valor novo precisa ser diferente do atual.'
  const erroMotivo = m.length > 0 && m.length < MOTIVO_MINIMO ? `Explique com pelo menos ${MOTIVO_MINIMO} caracteres.` : ''
  return { valor, erroValor, erroMotivo, valido: valor !== null && erroValor === '' && m.length >= MOTIVO_MINIMO }
}
