import { describe, expect, it } from 'vitest'
import {
  classificarPrazo,
  diasAte,
  diasEntre,
  formatarAtraso,
  formatarData,
  formatarDataExtensa,
  formatarDataHora,
  formatarHora,
  formatarIdade,
  formatarIdadeCurta,
  formatarMedida,
  formatarNumero,
  formatarRelativo,
  hoje,
  idadeEmMeses,
  iniciais,
  lerDecimal,
} from '@/utils/formatacao'

// 30/09/2026 12:00 em São Paulo (UTC-3) = 15:00Z
const AGORA = new Date('2026-09-30T15:00:00Z')

describe('números e medidas (pt-BR)', () => {
  it('vírgula decimal, ponto de milhar e unidade com espaço', () => {
    expect(formatarNumero(32.4)).toBe('32,4')
    expect(formatarNumero(1234.5, 1)).toBe('1.234,5')
    expect(formatarMedida(39.8, '°C')).toBe('39,8 °C')
    expect(formatarMedida(32.4, 'kg', 1)).toBe('32,4 kg')
    expect(formatarMedida(null, 'kg')).toBe('—')
  })
  it('lê decimal digitado com vírgula ou ponto', () => {
    expect(lerDecimal('39,8')).toBe(39.8)
    expect(lerDecimal('39.8')).toBe(39.8)
    expect(lerDecimal('1.234,5')).toBe(1234.5)
    expect(lerDecimal('')).toBeNull()
    expect(lerDecimal('abc')).toBeNull()
  })
})

describe('datas e horas', () => {
  it('data pura não desloca um dia (fuso -03:00)', () => {
    expect(formatarData('2026-09-30')).toBe('30/09/2026')
    expect(formatarData('2026-01-01')).toBe('01/01/2026')
  })
  it('instante ISO é convertido para o fuso de São Paulo', () => {
    expect(formatarData('2026-09-30T01:30:00Z')).toBe('29/09/2026') // 22:30 do dia anterior em SP
    expect(formatarHora('2026-09-30T12:14:00Z')).toBe('09:14')
    expect(formatarDataHora('2026-09-30T12:14:00Z')).toBe('30/09/2026 09:14')
    expect(formatarHora('2026-09-30')).toBe('—')
    expect(formatarData(null)).toBe('—')
  })
  it('data extensa do subtítulo do painel', () => {
    expect(formatarDataExtensa('2026-09-30')).toBe('Quarta-feira, 30 de setembro')
  })
  it('hoje usa o dia de calendário de São Paulo', () => {
    expect(hoje(new Date('2026-10-01T01:00:00Z'))).toBe('2026-09-30')
    expect(hoje(AGORA)).toBe('2026-09-30')
  })
})

describe('prazos relativos', () => {
  it('conta dias de calendário', () => {
    expect(diasEntre('2026-09-30', '2026-10-18')).toBe(18)
    expect(diasAte('2026-10-18', AGORA)).toBe(18)
    expect(diasAte('2026-09-12', AGORA)).toBe(-18)
  })
  it('"em 18 dias", "hoje", "amanhã", "há 3 dias"', () => {
    expect(formatarRelativo('2026-10-18', AGORA)).toBe('em 18 dias')
    expect(formatarRelativo('2026-09-30', AGORA)).toBe('hoje')
    expect(formatarRelativo('2026-10-01', AGORA)).toBe('amanhã')
    expect(formatarRelativo('2026-09-27', AGORA)).toBe('há 3 dias')
  })
  it('"Atrasada 18 d" e a severidade do status', () => {
    expect(formatarAtraso(18)).toBe('Atrasada 18 d')
    // R-09: vacina atrasada é sempre atenção (WARNING), nunca crítica, com 10, 15, 18 ou 60 dias de atraso
    for (const dia of ['2026-09-20', '2026-09-15', '2026-09-12', '2026-08-01']) expect(classificarPrazo(dia, AGORA).severidade).toBe('WARNING')
    expect(classificarPrazo('2026-09-12', AGORA)).toMatchObject({ texto: 'Atrasada 18 d', severidade: 'WARNING' })
    expect(classificarPrazo('2026-10-18', AGORA)).toMatchObject({ texto: 'em 18 dias', severidade: 'INFO' })
  })
})

describe('idade', () => {
  it('formata anos e meses', () => {
    expect(formatarIdade(54)).toBe('4 anos e 6 meses')
    expect(formatarIdade(12)).toBe('1 ano')
    expect(formatarIdade(13)).toBe('1 ano e 1 mês')
    expect(formatarIdade(8)).toBe('8 meses')
    expect(formatarIdade(0)).toBe('menos de 1 mês')
    expect(formatarIdade(null)).toBe('—')
  })
  it('idade curta, estimada com til', () => {
    expect(formatarIdadeCurta(54)).toBe('4 anos')
    expect(formatarIdadeCurta(54, true)).toBe('~4 anos')
    expect(formatarIdadeCurta(5)).toBe('5 meses')
  })
  it('meses desde o nascimento', () => {
    expect(idadeEmMeses('2022-03-30', AGORA)).toBe(54)
    expect(idadeEmMeses('2022-03-31', AGORA)).toBe(53)
  })
})

describe('iniciais', () => {
  it('ignora títulos e partículas', () => {
    expect(iniciais('Dra. Helena Bortolini')).toBe('HB')
    expect(iniciais('Rafael Menegazzo')).toBe('RM')
    expect(iniciais('Maria da Silva Souza')).toBe('MS')
    expect(iniciais('Thor')).toBe('TH')
    expect(iniciais('')).toBe('?')
  })
})
