import { describe, expect, it } from 'vitest'
import { camposApi, camposEmConflito, corpoCriacao, dataPorIdade, diffAnimal, errosPorIdentificador, formVazio, idadeDeData, validarIdentificador } from '@/utils/animalForm'

const base = () => ({ ...formVazio(), name: ' Thor ', speciesId: 'sp-cao', breedId: 'br-golden', sex: 'MALE' as const, addressId: 'end-1', tutorId: 't-1' })

describe('diff do PATCH (ADR-009)', () => {
  it('só os campos alterados entram', () => {
    const original = camposApi(base())
    const atual = camposApi({ ...base(), coatPattern: 'Mancha branca no peito', name: 'Thor' })
    expect(diffAnimal(original, atual)).toEqual({ coatPattern: 'Mancha branca no peito' })
  })

  it('limpar um campo vira null no diff', () => {
    const original = camposApi({ ...base(), hairType: 'Longo' })
    const atual = camposApi({ ...base(), hairType: '' })
    expect(diffAnimal(original, atual)).toEqual({ hairType: null })
  })

  it('genitor interno limpa o externo e vice-versa', () => {
    const c = camposApi({ ...base(), motherId: 'm-1', motherExternalName: 'Estrela' })
    expect(c.motherId).toBe('m-1')
    expect(c.motherExternal).toBeNull()
    const e = camposApi({ ...base(), motherExternalName: 'Estrela', motherExternalRegistry: 'LOP 123' })
    expect(e.motherExternal).toEqual({ name: 'Estrela', registry: 'LOP 123' })
  })

  it('raça definida ignora origens e cruzamento ignora raça única', () => {
    expect(camposApi({ ...base(), breedOriginIds: ['a', 'b'] }).breedOriginIds).toEqual([])
    const cruz = camposApi({ ...base(), breedKind: 'CROSSBREED', breedOriginIds: ['b', 'a'] })
    expect(cruz.breedId).toBeNull()
    expect(cruz.breedOriginIds).toEqual(['a', 'b'])
  })
})

describe('corpo do cadastro (N3)', () => {
  it('monta o pedido sem vazios e com identificadores', () => {
    const corpo = corpoCriacao(base(), [{ type: 'MICROCHIP', value: '985112004771233', appliedAt: '' }, { type: 'TATTOO', value: '  ', appliedAt: '' }], { id: 'x', enviarTutor: true })
    expect(corpo).toEqual({
      id: 'x', name: 'Thor', speciesId: 'sp-cao', breedKind: 'DEFINED', sex: 'MALE', addressId: 'end-1', breedId: 'br-golden', tutorId: 't-1',
      identifiers: [{ type: 'MICROCHIP', value: '985112004771233' }],
    })
  })

  it('tutor logado não envia tutorId', () => {
    const corpo = corpoCriacao(base(), [], { enviarTutor: false })
    expect('tutorId' in corpo).toBe(false)
  })

  it('data estimada grava birthDateEstimated', () => {
    const corpo = corpoCriacao({ ...base(), birthDate: '2022-03-14', birthDateEstimated: true }, [], { enviarTutor: true })
    expect(corpo.birthDate).toBe('2022-03-14')
    expect(corpo.birthDateEstimated).toBe(true)
  })
})

describe('datas, identificadores e erros', () => {
  it('data estimada a partir da idade', () => {
    expect(dataPorIdade(4, 6, '2026-09-30')).toBe('2022-03-30')
    expect(dataPorIdade(0, 8, '2026-10-31')).toBe('2026-02-28')
    expect(idadeDeData('2022-03-14', '2026-09-30')).toEqual({ anos: 4, meses: 6 })
  })

  it('microchip e SISBOV exigem 15 dígitos', () => {
    expect(validarIdentificador('MICROCHIP', '98511200477')).toMatch(/15 dígitos/)
    expect(validarIdentificador('MICROCHIP', '985112004771233')).toBeNull()
    expect(validarIdentificador('EAR_TAG', 'A12')).toBeNull()
  })

  it('mapeia o erro de microchip duplicado para a linha certa', () => {
    const m = errosPorIdentificador([{ field: 'identifiers[1].value', code: 'UNIQUE', message: 'Este microchip já está no animal Luna.' }])
    expect(m.get(1)).toBe('Este microchip já está no animal Luna.')
    expect(m.has(0)).toBe(false)
  })

  it('lista os campos de um 409 field-conflict', () => {
    expect(camposEmConflito([{ field: 'name', code: 'FIELD_CONFLICT', message: '' }, { field: 'coatPattern', code: 'FIELD_CONFLICT', message: '' }, { field: 'xyz', code: 'FIELD_CONFLICT', message: '' }])).toEqual(['name', 'coatPattern'])
  })
})
