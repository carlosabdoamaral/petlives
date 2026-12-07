import { describe, expect, it } from 'vitest'
import { ProblemaApi } from '@/services/api'
import { projetarContagem, formatarCronometro } from '@/utils/contagem'
import {
  extrairLimiteRigido,
  extrairUuid,
  faixaPadraoDoNivel,
  faixasDoNivel,
  formatarValorAfericao,
  nivelDaFaixa,
  nomeDoAutor,
  percentualDaFaixa,
  sinaisPadraoDaFaixa,
  textoForaDaFaixa,
  textoReferencia,
  textoSugestao,
  unidadeExibicao,
} from '@/utils/afericao'
import type { ReferenciaHidratacao } from '@/types/catalogo'

describe('contador de FC/FR: projeção', () => {
  it('janela de 15 s multiplica por 4 e marca parcial enquanto a janela não fechou', () => {
    const p = projetarContagem(6, 9000, 15, 'rpm')
    expect(p.fator).toBe(4)
    expect(p.valor).toBe(24)
    expect(p.parcial).toBe(true)
    expect(p.texto).toBe('6 × 4 = 24 rpm (parcial)')
  })

  it('janela de 30 s multiplica por 2; janela completa não é parcial', () => {
    const p = projetarContagem(40, 30_000, 30, 'bpm')
    expect(p.fator).toBe(2)
    expect(p.valor).toBe(80)
    expect(p.parcial).toBe(false)
    expect(p.texto).toBe('40 × 2 = 80 bpm')
  })

  it('cronômetro formata mm:ss', () => {
    expect(formatarCronometro(9_400)).toBe('00:09')
    expect(formatarCronometro(61_000)).toBe('01:01')
    expect(formatarCronometro(-5)).toBe('00:00')
  })
})

const hidratacao = (id: string, min: number, max: number, rule: ReferenciaHidratacao['rule']): ReferenciaHidratacao => ({ id, code: `H-${id}`, minPercent: min, maxPercent: max, signs: 's', rule })
const FAIXAS: ReferenciaHidratacao[] = [
  hidratacao('1', 0, 5, { mucousMembranes: 'MOIST', skinTurgor: 'NORMAL', crtMaxSeconds: 2, enophthalmos: false }),
  hidratacao('2', 5, 6, { mucousMembranes: 'TACKY', skinTurgor: 'NORMAL' }),
  hidratacao('3', 6, 8, { skinTurgor: 'DECREASED', crtMinSeconds: 2, crtMaxSeconds: 3 }),
  hidratacao('4', 8, 10, { skinTurgor: 'MARKEDLY_DECREASED', enophthalmos: true, mucousMembranes: 'DRY' }),
  hidratacao('5', 10, 12, { skinTurgor: 'MARKEDLY_DECREASED', enophthalmos: true, crtMinSeconds: 3.01 }),
  hidratacao('6', 12, 15, null),
]

describe('hidratação: 4 níveis sobre as 6 faixas da API', () => {
  it('agrupa as faixas por nível', () => {
    expect(FAIXAS.map(nivelDaFaixa)).toEqual(['NORMAL', 'MILD', 'MILD', 'MODERATE', 'SEVERE', 'SEVERE'])
    expect(faixasDoNivel(FAIXAS, 'MILD').map((f) => f.id)).toEqual(['2', '3'])
  })

  it('choque (sem regra) nunca é a faixa padrão do nível', () => {
    expect(faixaPadraoDoNivel(FAIXAS, 'SEVERE')?.id).toBe('5')
    expect(faixaPadraoDoNivel(FAIXAS, 'NORMAL')?.id).toBe('1')
  })

  it('percentual confirmado é o ponto médio da faixa e os sinais obrigatórios vêm da regra', () => {
    expect(percentualDaFaixa(FAIXAS[3])).toBe(9)
    expect(percentualDaFaixa(FAIXAS[1])).toBe(5.5)
    expect(sinaisPadraoDaFaixa(FAIXAS[3].rule)).toEqual({ skinTurgor: 'MARKEDLY_DECREASED', mucousMembranes: 'DRY', enophthalmos: true })
    // Sem regra: valores neutros preenchidos (a API exige os três campos)
    expect(sinaisPadraoDaFaixa(null)).toEqual({ skinTurgor: 'NORMAL', mucousMembranes: 'MOIST', enophthalmos: false })
  })
})

describe('referência e fora da faixa (não bloqueia)', () => {
  it('formata a referência e o texto da linha âmbar', () => {
    const ref = { min: 37.5, max: 39.2, unit: 'degC' }
    expect(textoReferencia(ref)).toBe('ref. 37,5 a 39,2 °C')
    expect(textoReferencia({ min: null, max: 2, unit: 's' })).toBe('ref. até 2 s')
    expect(textoForaDaFaixa('ABOVE', ref)).toBe('Acima da referência (ref. 37,5 a 39,2 °C)')
    expect(textoForaDaFaixa('BELOW', ref)).toBe('Abaixo da referência (ref. 37,5 a 39,2 °C)')
    expect(textoForaDaFaixa('WITHIN', ref)).toBeNull()
    expect(textoForaDaFaixa('NOT_COMPARABLE', ref)).toBeNull()
  })

  it('formata valores com unidade de exibição', () => {
    expect(unidadeExibicao('degC')).toBe('°C')
    expect(unidadeExibicao('mpm')).toBe('rpm')
    expect(formatarValorAfericao({ type: 'TEMPERATURE', numericValue: 39.8, unit: 'degC', details: {} })).toBe('39,8 °C')
    expect(formatarValorAfericao({ type: 'BCS', numericValue: 5, unit: 'score', details: { scaleMax: 9 } })).toBe('5 / 9')
    expect(formatarValorAfericao({ type: 'HEART_RATE', numericValue: 96, unit: 'bpm', details: {} })).toBe('96 bpm')
  })
})

describe('limite rígido (1C)', () => {
  const problema = new ProblemaApi({
    status: 422,
    tipo: 'urn:petlives:problem:hard-limit-violation',
    titulo: 'Valor impossível',
    detalhe: 'Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.',
    erros: [{ field: 'numericValue', code: 'HARD_LIMIT', message: 'Valor impossível para cães (aceito de 30 a 45 °C). Verifique a digitação.', rejectedValue: 398, min: 30, max: 45, unit: 'degC', suggestion: 39.8 }],
  })

  it('extrai mensagem, intervalo e sugestão do 422', () => {
    const l = extrairLimiteRigido(problema)
    expect(l).toMatchObject({ campo: 'numericValue', min: 30, max: 45, valorRejeitado: 398, sugestao: 39.8 })
    expect(l?.mensagem).toContain('aceito de 30 a 45 °C')
  })

  it('o texto da sugestão usa a unidade da linha, não a do FieldError', () => {
    expect(textoSugestao(39.8, 'degC')).toBe('Você quis dizer 39,8 °C? Usar valor')
    expect(textoSugestao(39.8, '°C')).toBe('Você quis dizer 39,8 °C? Usar valor')
  })

  it('outros erros não são limite rígido', () => {
    expect(extrairLimiteRigido(new ProblemaApi({ status: 400, erros: [] }))).toBeNull()
    expect(extrairLimiteRigido(new Error('x'))).toBeNull()
    expect(extrairLimiteRigido(new ProblemaApi({ status: 422, tipo: 'urn:petlives:problem:encounter-empty' }))).toBeNull()
  })

  it('sem sugestão, o limite vem com sugestao nula', () => {
    const p = new ProblemaApi({ status: 422, tipo: 'urn:petlives:problem:hard-limit-violation', erros: [{ field: 'numericValue', code: 'HARD_LIMIT', message: 'm', min: 1, max: 2, suggestion: null }] })
    expect(extrairLimiteRigido(p)?.sugestao).toBeNull()
  })
})

describe('autoria e utilidades', () => {
  it('autor tutor anonimizado para o Observador aparece como "Tutor"', () => {
    expect(nomeDoAutor({ id: null, name: null, profile: 'TUTOR' })).toBe('Tutor')
    expect(nomeDoAutor({ id: '1', name: 'Rafael Menegazzo', profile: 'TUTOR' })).toBe('Rafael Menegazzo (tutor)')
    expect(nomeDoAutor({ id: '2', name: 'Dra. Helena', profile: 'VET' })).toBe('Dra. Helena')
  })

  it('extrai o UUID do detalhe do 409 encounter-already-open', () => {
    expect(extrairUuid('Já existe o atendimento 0192f3a4-1b2c-7d3e-8f90-a1b2c3d4e5f6 aberto.')).toBe('0192f3a4-1b2c-7d3e-8f90-a1b2c3d4e5f6')
    expect(extrairUuid('sem id')).toBeNull()
  })
})
