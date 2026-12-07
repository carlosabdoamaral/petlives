import { describe, expect, it } from 'vitest'
import { calcularGrafico, dominioYBonito, escalaLinear, passoBonito, rotuloIdade } from '@/utils/graficoSerie'
import type { FaixaSerie, PontoSerie } from '@/types/clinico'

const ponto = (id: string, eventAt: string, ageDays: number | null, value: number, corrected = false): PontoSerie => ({ measurementId: id, eventAt, ageDays, value, method: 'SCALE', corrected })

describe('escalas e ticks', () => {
  it('escala linear mapeia domínio para faixa (inclusive invertida, como o Y do SVG)', () => {
    const y = escalaLinear([0, 40], [200, 0])
    expect(y(0)).toBe(200)
    expect(y(40)).toBe(0)
    expect(y(20)).toBe(100)
    expect(escalaLinear([5, 5], [0, 10])(5)).toBe(5)
  })

  it('passo bonito e domínio Y ancorado em zero para peso', () => {
    expect(passoBonito(40, 4)).toBe(10)
    const { dominio, passo } = dominioYBonito(6.9, 34.2, true)
    expect(dominio).toEqual([0, 40])
    expect(passo).toBe(10)
    // temperatura não ancora em zero
    expect(dominioYBonito(37.8, 39.8, false).dominio[0]).toBeGreaterThan(30)
  })

  it('rótulos de idade em pt-BR', () => {
    expect(rotuloIdade(0)).toBe('0')
    expect(rotuloIdade(90)).toBe('3 m')
    expect(rotuloIdade(365)).toBe('1 ano')
    expect(rotuloIdade(730)).toBe('2 anos')
  })
})

describe('calcularGrafico (peso)', () => {
  const pontos: PontoSerie[] = [
    ponto('a', '2022-05-01T10:00:00Z', 48, 7),
    ponto('b', '2022-09-01T10:00:00Z', 170, 21.5),
    ponto('c', '2023-03-14T10:00:00Z', 365, 30.4),
    ponto('d', '2026-09-12T10:20:00Z', 1642, 32.1, true),
    ponto('e', '2026-09-30T08:52:00Z', 1660, 32.4),
  ]
  // Faixa só a partir da idade adulta (365 d); antes não há faixa (curvas de crescimento são pós-MVP)
  const faixas: FaixaSerie[] = [{ fromAgeDays: 365, toAgeDays: null, min: 29, max: 34, basis: 'BREED', validated: false }]
  const L = 700
  const A = 260
  const g = calcularGrafico({ pontos, faixas, tipo: 'WEIGHT', periodo: 'tudo', largura: L, altura: A })

  it('usa eixo de idade e começa em 0', () => {
    expect(g.modoX).toBe('idade')
    expect(g.dominioX[0]).toBe(0)
    expect(g.vazio).toBe(false)
    expect(g.dominioY).toEqual([0, 40])
  })

  it('pontos ficam dentro da área de plotagem e crescem para a direita', () => {
    for (const p of g.pontos) {
      expect(p.x).toBeGreaterThanOrEqual(g.area.x0)
      expect(p.x).toBeLessThanOrEqual(g.area.x1)
      expect(p.y).toBeLessThanOrEqual(g.area.y0)
      expect(p.y).toBeGreaterThanOrEqual(g.area.y1)
    }
    const xs = g.pontos.map((p) => p.x)
    expect([...xs].sort((a, b) => a - b)).toEqual(xs)
    // 32,4 kg fica acima de 7 kg (y menor no SVG)
    expect(g.pontos[4].y).toBeLessThan(g.pontos[0].y)
  })

  it('marca o ponto corrigido e o último valor', () => {
    expect(g.pontos.filter((p) => p.corrigido).map((p) => p.id)).toEqual(['d'])
    expect(g.pontos.find((p) => p.ultimo)?.id).toBe('e')
    expect(g.pontos[3].rotulo).toContain('valor corrigido')
    expect(g.pontos[4].rotulo).toBe('30/09/2026: 32,4 kg')
  })

  it('a faixa da raça só começa na idade adulta e ocupa 29 a 34 kg', () => {
    expect(g.faixas).toHaveLength(1)
    const f = g.faixas[0]
    const x365 = g.pontos[2].x // idade 365 d
    expect(f.x).toBeCloseTo(x365, 5)
    expect(f.x + f.largura).toBeCloseTo(g.area.x1, 5)
    const escalaY = escalaLinear(g.dominioY, [g.area.y0, g.area.y1])
    expect(f.y).toBeCloseTo(escalaY(34), 5)
    expect(f.y + f.altura).toBeCloseTo(escalaY(29), 5)
  })

  it('limites nulos da faixa significam borda do domínio', () => {
    const aberta = calcularGrafico({ pontos, faixas: [{ fromAgeDays: null, toAgeDays: null, min: 29, max: null, basis: 'BREED', validated: true }], tipo: 'WEIGHT', periodo: 'tudo', largura: L, altura: A })
    const f = aberta.faixas[0]
    expect(f.x).toBeCloseTo(aberta.area.x0, 5)
    expect(f.y).toBeCloseTo(aberta.area.y1, 5)
  })

  it('período de 1 ano recorta os pontos antigos e reescala o eixo X', () => {
    const recorte = calcularGrafico({ pontos, faixas, tipo: 'WEIGHT', periodo: '1a', largura: L, altura: A })
    expect(recorte.pontos.map((p) => p.id)).toEqual(['d', 'e'])
    expect(recorte.dominioX[0]).toBeGreaterThan(1000)
  })

  it('sem idade em algum ponto, cai para eixo de datas e ignora faixas com idade', () => {
    const semIdade = [ponto('x', '2026-01-01T12:00:00Z', null, 30), ponto('y', '2026-03-01T12:00:00Z', null, 31)]
    const c = calcularGrafico({ pontos: semIdade, faixas, tipo: 'WEIGHT', periodo: 'tudo', largura: L, altura: A })
    expect(c.modoX).toBe('data')
    expect(c.faixas).toHaveLength(0)
    expect(c.ticksX.length).toBeGreaterThan(0)
  })

  it('sem pontos o gráfico é vazio', () => {
    expect(calcularGrafico({ pontos: [], faixas, tipo: 'WEIGHT', periodo: 'tudo', largura: L, altura: A }).vazio).toBe(true)
  })
})
