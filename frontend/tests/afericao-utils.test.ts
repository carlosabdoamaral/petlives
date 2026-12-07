import { describe, expect, it } from 'vitest'
import { ProblemaApi } from '@/services/api'
import { JANELAS_CONTAGEM, SEGUNDOS_MINIMOS_CONTAGEM, formatarCronometro, janelaPadrao, projetarContagem } from '@/utils/contagem'
import {
  ROTULO_METODO_PESO,
  ROTULO_NIVEL_HIDRATACAO,
  SINAIS_NAO_AVALIADOS,
  detalhesDeSinais,
  extrairLimiteRigido,
  extrairUuid,
  faixaPadraoDoNivel,
  faixasDoNivel,
  formatarValorAfericao,
  nivelDaFaixa,
  nomeDoAutor,
  percentualDaFaixa,
  sugerirFaixa,
  textoForaDaFaixa,
  textoReferencia,
  textoSugestao,
  unidadeExibicao,
} from '@/utils/afericao'
import type { ReferenciaHidratacao } from '@/types/catalogo'

describe('contador de FC/FR: projeção (R-01, REV-01)', () => {
  it('janela incompleta projeta com os segundos decorridos, nunca com a janela', () => {
    // 6 batidas em 7 s numa janela de 15 s: 6 × 60 ÷ 7 ≈ 51 (e não 6 × 4 = 24)
    const p = projetarContagem(6, 7000, 15, 'bpm')
    expect(p.segundos).toBe(7)
    expect(p.valor).toBe(51)
    expect(p.parcial).toBe(true)
    expect(p.utilizavel).toBe(false)
    expect(p.texto).toBe('6 × 60 ÷ 7 s = 51 bpm (parcial)')
  })

  it('equino com 72 bpm contado por 10 s não sai subestimado', () => {
    const p = projetarContagem(12, 10_000, 15, 'bpm')
    expect(p.valor).toBe(72)
    expect(p.utilizavel).toBe(true)
  })

  it('janela completa usa a janela; 30 s e 60 s multiplicam por 2 e 1', () => {
    const p30 = projetarContagem(40, 30_000, 30, 'bpm')
    expect(p30).toMatchObject({ segundos: 30, valor: 80, parcial: false, utilizavel: true, texto: '40 × 60 ÷ 30 s = 80 bpm' })
    const p60 = projetarContagem(12, 60_000, 60, 'mpm')
    expect(p60).toMatchObject({ valor: 12, texto: '12 × 60 ÷ 60 s = 12 mpm' })
    expect(projetarContagem(18, 15_000, 15, 'bpm').valor).toBe(72)
  })

  it('usa 1 casa dos segundos decorridos e bloqueia abaixo de 10 s', () => {
    expect(SEGUNDOS_MINIMOS_CONTAGEM).toBe(10)
    expect(projetarContagem(5, 9_900, 15, 'mpm').utilizavel).toBe(false)
    const p = projetarContagem(10, 12_340, 15, 'bpm')
    expect(p.segundos).toBe(12.3)
    expect(p.valor).toBe(49)
    expect(p.texto).toBe('10 × 60 ÷ 12,3 s = 49 bpm (parcial)')
    expect(p.utilizavel).toBe(true)
  })

  it('sem tempo decorrido não projeta nada', () => {
    const p = projetarContagem(1, 0, 15, 'bpm')
    expect(p).toMatchObject({ valor: 0, texto: '', utilizavel: false })
  })

  it('janelas disponíveis e padrão por espécie (FC 15 s; FR 30 s em pets e 60 s em grandes animais)', () => {
    expect(JANELAS_CONTAGEM).toEqual([15, 30, 60])
    expect(janelaPadrao('FC', 'EQUINE')).toBe(15)
    expect(janelaPadrao('FR', 'DOG')).toBe(30)
    expect(janelaPadrao('FR', undefined)).toBe(30)
    for (const e of ['EQUINE', 'BOVINE', 'OVINE', 'CAPRINE', 'SWINE']) expect(janelaPadrao('FR', e)).toBe(60)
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

describe('hidratação: níveis sobre as 6 faixas da API (R-06, REV-03)', () => {
  it('agrupa as faixas em 5 níveis, com a faixa de choque separada', () => {
    expect(FAIXAS.map(nivelDaFaixa)).toEqual(['NORMAL', 'MILD', 'MODERATE', 'SEVERE', 'SEVERE', 'SHOCK'])
    expect(faixasDoNivel(FAIXAS, 'SEVERE').map((f) => f.id)).toEqual(['4', '5'])
    expect(Object.values(ROTULO_NIVEL_HIDRATACAO)).toEqual(['Sem desidratação detectável', 'Leve', 'Moderada', 'Grave', 'Choque'])
  })

  it('tocar no nível só escolhe a faixa menos grave; choque só por escolha do nível Choque', () => {
    expect(faixaPadraoDoNivel(FAIXAS, 'SEVERE')?.id).toBe('4')
    expect(faixaPadraoDoNivel(FAIXAS, 'NORMAL')?.id).toBe('1')
    expect(faixaPadraoDoNivel(FAIXAS, 'SHOCK')?.id).toBe('6')
  })

  it('percentual: < 5 % grava 0; demais, ponto médio (5,5; 7; 9; 11; 13,5)', () => {
    expect(FAIXAS.map(percentualDaFaixa)).toEqual([0, 5.5, 7, 9, 11, 13.5])
  })
})

describe('hidratação: só sinais observados (R-02, REV-02)', () => {
  it('sem sinais marcados, details fica vazio: nada é derivado da faixa', () => {
    expect(detalhesDeSinais(SINAIS_NAO_AVALIADOS)).toEqual({})
  })

  it('details leva apenas o que o veterinário marcou, inclusive "não" na enoftalmia e o TPC medido', () => {
    expect(detalhesDeSinais({ ...SINAIS_NAO_AVALIADOS, skinTurgor: 'DECREASED' })).toEqual({ skinTurgor: 'DECREASED' })
    expect(detalhesDeSinais({ skinTurgor: null, mucousMembranes: 'TACKY', enophthalmos: false, crtSeconds: 2.5 })).toEqual({
      mucousMembranes: 'TACKY',
      enophthalmos: false,
      crtSeconds: 2.5,
    })
  })

  it('sugestão exige todos os critérios marcados: sinal não avaliado nunca casa (R-07)', () => {
    expect(sugerirFaixa(SINAIS_NAO_AVALIADOS, FAIXAS)).toBeNull()
    expect(sugerirFaixa({ skinTurgor: 'NORMAL', mucousMembranes: 'MOIST', enophthalmos: false, crtSeconds: null }, FAIXAS)?.id).toBe('1')
    expect(sugerirFaixa({ skinTurgor: 'NORMAL', mucousMembranes: 'TACKY', enophthalmos: null, crtSeconds: null }, FAIXAS)?.id).toBe('2')
    // turgor normal marcado, mucosas não avaliadas: não casa com a faixa "normal"
    expect(sugerirFaixa({ skinTurgor: 'NORMAL', mucousMembranes: null, enophthalmos: false, crtSeconds: null }, FAIXAS)).toBeNull()
  })

  it('sem TPC, nunca sugere faixa que exige TPC (10–12 %) e não há plano B', () => {
    const grave = { skinTurgor: 'MARKEDLY_DECREASED', mucousMembranes: null, enophthalmos: true, crtSeconds: null } as const
    expect(sugerirFaixa(grave, FAIXAS)).toBeNull()
    // com mucosas secas casa a faixa 8–10, que não exige TPC
    expect(sugerirFaixa({ ...grave, mucousMembranes: 'DRY' }, FAIXAS)?.id).toBe('4')
    // com TPC medido > 3 s, a faixa 10–12 passa a ser sugerida (e vence a mais grave)
    expect(sugerirFaixa({ ...grave, mucousMembranes: 'DRY', crtSeconds: 3.5 }, FAIXAS)?.id).toBe('5')
    // turgor diminuído sem TPC: a faixa 6–8 exige TPC, então não há sugestão
    expect(sugerirFaixa({ skinTurgor: 'DECREASED', mucousMembranes: null, enophthalmos: null, crtSeconds: null }, FAIXAS)).toBeNull()
    expect(sugerirFaixa({ skinTurgor: 'DECREASED', mucousMembranes: null, enophthalmos: null, crtSeconds: 2.5 }, FAIXAS)?.id).toBe('3')
  })

  it('a faixa de choque nunca é sugerida', () => {
    for (const t of ['NORMAL', 'DECREASED', 'MARKEDLY_DECREASED'] as const)
      for (const m of ['MOIST', 'TACKY', 'DRY'] as const)
        expect(sugerirFaixa({ skinTurgor: t, mucousMembranes: m, enophthalmos: true, crtSeconds: 5 }, FAIXAS)?.id).not.toBe('6')
  })
})

describe('terminologia (T-02, T-03)', () => {
  it('FR em mpm e métodos de peso com nomes inequívocos', () => {
    expect(unidadeExibicao('mpm')).toBe('mpm')
    expect(formatarValorAfericao({ type: 'RESPIRATORY_RATE', numericValue: 24, unit: 'mpm', details: {} })).toBe('24 mpm')
    expect(ROTULO_METODO_PESO.VISUAL_ESTIMATE).toBe('Estimativa visual')
    expect(ROTULO_METODO_PESO.FORMULA).toBe('Fórmula (medidas)')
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
    expect(unidadeExibicao('mpm')).toBe('mpm')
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
