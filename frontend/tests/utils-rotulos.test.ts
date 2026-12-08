import { describe, expect, it } from 'vitest'
import { formatarValor, nomeAutor, resumoSeveridades } from '@/utils/rotulos'

describe('utils/rotulos', () => {
  it('nomeAutor usa o nome, "Tutor" para o perfil tutor e traço sem autor', () => {
    expect(nomeAutor({ id: 'u1', name: 'Dra. Helena', profile: 'VET' })).toBe('Dra. Helena')
    expect(nomeAutor({ id: 'u2', name: null, profile: 'TUTOR' })).toBe('Tutor')
    expect(nomeAutor(null)).toBe('—')
  })
  it('formatarValor trata vazio, booleano, número, data e texto', () => {
    expect(formatarValor(null)).toBe('—')
    expect(formatarValor('')).toBe('—')
    expect(formatarValor(true)).toBe('Sim')
    expect(formatarValor(false)).toBe('Não')
    expect(formatarValor('2026-09-30')).toBe('30/09/2026')
    expect(formatarValor('Rex')).toBe('Rex')
  })
  it('resumoSeveridades escreve contagens por extenso', () => {
    expect(resumoSeveridades({ critical: 1, warning: 3, info: 2 })).toBe('1 crítico · 3 atenção · 2 informativos')
  })
})
