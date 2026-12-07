import { existsSync, readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'
import { confirmacaoNomeValida, montarPedidoAnonimizacao } from '@/utils/anonimizacao'
import { MINIMO_ITENS_INDICE, agruparChecklist, contarAvaliados, montarItens, respostasVazias, rotuloFaixa, validarAvaliacao, variacaoIndice } from '@/utils/avaliacaoAmbiental'
import { linhasDeMudanca, resumoMudancas } from '@/utils/auditoria'
import { lerParamsJson, temFormularioAmigavel, validarParams } from '@/utils/paramsRegra'
import { MAX_DIAS_RELATORIO, fimDoDiaSp, inicioDoDiaSp, validarPeriodo } from '@/utils/periodo'
import { ehMarcacaoDoTutor, montarCorrecao, montarExecucao, pendentesPorAnimal, proximaVacina, resumoDoDia, validarExecucao, formExecucaoVazio } from '@/utils/tutorArea'
import { validarVinculos } from '@/utils/vinculos'
import { diferencasEntreVersoes, ehVigente, montarHistoricoVersoes, rotuloVersao } from '@/utils/versoesCatalogo'
import { lerDecimal } from '@/utils/formatacao'
import type { OcorrenciaAlimentar, VacinacaoTutor } from '@/types/tutorArea'
import type { EnvironmentAssessmentDto } from '@/types/ambiente'

const enderecos = [
  { id: 'a1', companyId: 'c1' },
  { id: 'a2', companyId: 'c1' },
  { id: 'b1', companyId: 'c2' },
]

describe('cardinalidade dos vínculos (contratos §5.1)', () => {
  it('ADMIN não recebe vínculos', () => {
    expect(validarVinculos({ perfil: 'ADMIN', companyIds: [], addressIds: [], enderecos }).valido).toBe(true)
    expect(validarVinculos({ perfil: 'ADMIN', companyIds: ['c1'], addressIds: [], enderecos }).valido).toBe(false)
  })

  it('VET precisa de pelo menos uma empresa e um endereço', () => {
    const r = validarVinculos({ perfil: 'VET', companyIds: [], addressIds: [], enderecos })
    expect(r.valido).toBe(false)
    expect(r.erros.empresas).toBe('Veterinário precisa de pelo menos uma empresa.')
    expect(r.erros.enderecos).toContain('endereço')
    expect(validarVinculos({ perfil: 'VET', companyIds: ['c1', 'c2'], addressIds: ['a1', 'b1'], enderecos }).valido).toBe(true)
  })

  it('OBSERVER e TUTOR têm uma única empresa', () => {
    const r = validarVinculos({ perfil: 'OBSERVER', companyIds: ['c1', 'c2'], addressIds: ['a1'], enderecos })
    expect(r.valido).toBe(false)
    expect(r.erros.empresas).toBe('Observador tem um único vínculo. Escolha qual manter.')
    expect(validarVinculos({ perfil: 'OBSERVER', companyIds: ['c1'], addressIds: ['a1', 'a2'], enderecos }).valido).toBe(true)
  })

  it('endereço de outra empresa é recusado', () => {
    const r = validarVinculos({ perfil: 'VET', companyIds: ['c1'], addressIds: ['b1'], enderecos })
    expect(r.valido).toBe(false)
    expect(r.erros.enderecos).toBeTruthy()
  })

  it('TUTOR exige o cadastro de tutor da mesma empresa', () => {
    expect(validarVinculos({ perfil: 'TUTOR', companyIds: ['c1'], addressIds: ['a1'], enderecos }).erros.tutor).toBeTruthy()
    expect(validarVinculos({ perfil: 'TUTOR', companyIds: ['c1'], addressIds: ['a1'], enderecos, tutorId: 't1', tutorCompanyId: 'c2' }).valido).toBe(false)
    expect(validarVinculos({ perfil: 'TUTOR', companyIds: ['c1'], addressIds: ['a1'], enderecos, tutorId: 't1', tutorCompanyId: 'c1' }).valido).toBe(true)
  })
})

describe('parâmetros de regra de alerta (vocabulário fechado)', () => {
  it('recusa chave desconhecida e aceita o caso comum', () => {
    expect(validarParams('RANGE', { operator: '>', threshold: 39.5 })).toEqual([])
    const e = validarParams('RANGE', { operator: '>', threshold: 39.5, inventada: 1 })
    expect(e.some((x) => x.chave === 'inventada')).toBe(true)
  })

  it('TREND exige janela e perda; SCHEDULE exige evento', () => {
    expect(validarParams('TREND', { windowDays: 30, lossPercent: 10 })).toEqual([])
    expect(validarParams('TREND', { lossPercent: 10 }).some((x) => x.chave === 'windowDays')).toBe(true)
    expect(validarParams('SCHEDULE', { event: 'VACCINE_NEXT_DOSE_DUE', defaultDaysBefore: 7 })).toEqual([])
    expect(validarParams('SCHEDULE', { defaultDaysBefore: 7 }).some((x) => x.chave === 'event')).toBe(true)
  })

  it('lê o JSON do editor com mensagem em pt-BR', () => {
    expect(lerParamsJson('{"a":1}')).toEqual({ valor: { a: 1 } })
    expect('erro' in lerParamsJson('{')).toBe(true)
    expect('erro' in lerParamsJson('[1]')).toBe(true)
    expect(temFormularioAmigavel('RANGE', { kind: 'COMPOSITE' })).toBe(false)
    expect(temFormularioAmigavel('RANGE', { operator: '>', threshold: 1 })).toBe(true)
  })

  const caminho = resolve(process.cwd(), '../docs/semente-clinica.json')
  it.skipIf(!existsSync(caminho))('todas as regras da semente clínica passam na validação', () => {
    const semente = JSON.parse(readFileSync(caminho, 'utf-8')) as { alertRules: { code: string; type: 'RANGE' | 'TREND' | 'SCHEDULE'; params: unknown }[] }
    const falhas = semente.alertRules.map((r) => ({ code: r.code, erros: validarParams(r.type, r.params) })).filter((x) => x.erros.length > 0)
    expect(falhas).toEqual([])
  })
})

describe('anonimização do tutor (LGPD)', () => {
  it('o nome digitado confere ignorando caixa e espaços', () => {
    expect(confirmacaoNomeValida('Maria da Silva', 'maria  da silva ')).toBe(true)
    expect(confirmacaoNomeValida('Maria da Silva', 'Maria')).toBe(false)
    expect(confirmacaoNomeValida('', '')).toBe(false)
  })

  it('o pedido leva a confirmação ANONIMIZAR e o motivo; "Outro" exige detalhe', () => {
    expect(montarPedidoAnonimizacao('TITULAR', '')).toEqual({ confirmation: 'ANONIMIZAR', reason: 'Pedido do titular' })
    expect(montarPedidoAnonimizacao('OUTRO', '')).toBeNull()
    expect(montarPedidoAnonimizacao('OUTRO', 'Erro de cadastro')?.reason).toContain('Erro de cadastro')
    expect(montarPedidoAnonimizacao('', '')).toBeNull()
  })
})

describe('versões de catálogo', () => {
  const v1 = { id: '1', code: 'FR-1', active: false, version: 1, ruleVersion: 1, retiredAt: '2026-03-01T00:00:00Z', max: 39.2 }
  const v2 = { id: '2', code: 'FR-1', active: true, version: 1, ruleVersion: 2, max: 39.5 }

  it('rótulo, vigência e histórico (mais recente primeiro)', () => {
    expect(rotuloVersao(v2)).toBe('v2')
    expect(rotuloVersao({})).toBe('v1')
    expect(ehVigente(v1)).toBe(false)
    expect(ehVigente(v2)).toBe(true)
    const h = montarHistoricoVersoes([v1, v2])
    expect(h.map((x) => x.versao)).toEqual([2, 1])
    expect(h[0].vigente).toBe(true)
    expect(h[1].retiredAt).toBe('2026-03-01T00:00:00Z')
  })

  it('mostra o que mudou entre versões', () => {
    expect(diferencasEntreVersoes(v1, v2, [{ chave: 'max', rotulo: 'Máximo' }])).toEqual([{ chave: 'max', rotulo: 'Máximo', antes: '39,2', depois: '39,5' }])
  })
})

describe('período, auditoria e avaliação ambiental', () => {
  it('período: obrigatório, ordenado e de até 366 dias', () => {
    expect(validarPeriodo('', '2026-01-01')).toBeTruthy()
    expect(validarPeriodo('2026-02-01', '2026-01-01')).toBeTruthy()
    expect(validarPeriodo('2025-01-01', '2026-12-31')).toContain(String(MAX_DIAS_RELATORIO))
    expect(validarPeriodo('2026-01-01', '2026-12-31')).toBe('')
    expect(inicioDoDiaSp('2026-10-01')).toBe('2026-10-01T03:00:00.000Z')
    expect(fimDoDiaSp('2026-10-01')).toBe('2026-10-02T02:59:59.000Z')
  })

  it('mudanças do log: PII mascarada aparece como valor protegido', () => {
    expect(linhasDeMudanca({ name: { changed: true } })).toEqual([{ campo: 'name', texto: 'alterado (valor protegido)' }])
    expect(linhasDeMudanca({ weight: { old: 23.1, new: 32.1 } })[0].texto).toBe('23,1 → 32,1')
    expect(resumoMudancas(null)).toBe('—')
  })

  const itens = [
    { id: 'i2', code: 'B', groupLabel: 'Instalações', label: 'Piso', critical: false, displayOrder: 2 },
    { id: 'i1', code: 'A', groupLabel: 'Água', label: 'Qualidade da água', critical: true, displayOrder: 1 },
    { id: 'i3', code: 'C', groupLabel: 'Água', label: 'Disponibilidade', critical: true, displayOrder: 3 },
  ]
  it('checklist: agrupa na ordem, envia só o avaliado e valida', () => {
    const g = agruparChecklist(itens)
    expect(g.map((x) => x.rotulo)).toEqual(['Água', 'Instalações'])
    expect(g[0].itens.map((i) => i.id)).toEqual(['i1', 'i3'])
    const r = respostasVazias(itens)
    expect(validarAvaliacao(r, null).geral).toBeTruthy()
    r.i1 = { rating: 'ADEQUATE', note: ' ok ' }
    r.i2 = { rating: 'NOT_APPLICABLE', note: '' }
    expect(montarItens(r)).toEqual(expect.arrayContaining([{ checklistItemId: 'i1', rating: 'ADEQUATE', note: 'ok' }, { checklistItemId: 'i2', rating: 'NOT_APPLICABLE' }]))
    expect(montarItens(r)).toHaveLength(2)
    expect(contarAvaliados(r)).toBe(1)
    expect(MINIMO_ITENS_INDICE).toBe(8)
    expect(validarAvaliacao(r, 'abc').motivo).toBeTruthy()
    expect(validarAvaliacao(r, 'Item trocado').motivo).toBeUndefined()
  })

  it('faixa do índice e variação', () => {
    expect(rotuloFaixa('GOOD', 90)).toBe('Bom')
    expect(rotuloFaixa('?', 60)).toBe('Regular')
    expect(rotuloFaixa('?', 10)).toBe('Crítico')
    const a = { index: { score: 70, band: 'REGULAR' } } as EnvironmentAssessmentDto
    const b = { index: { score: 62.5, band: 'REGULAR' } } as EnvironmentAssessmentDto
    expect(variacaoIndice(a, b)).toBe(7.5)
    expect(variacaoIndice(a, undefined)).toBeNull()
  })
})

describe('área do tutor', () => {
  const vac = (id: string, vacina: string, evento: string, proxima: string | null): VacinacaoTutor =>
    ({ id, vaccine: { id: vacina, code: vacina, name: `Vacina ${vacina}` }, nextDoseDueDate: proxima, authorship: { eventAt: evento } }) as VacinacaoTutor

  it('próxima vacina: a data mais próxima, ignorando dose já seguida por outra aplicação', () => {
    const lista = [vac('1', 'V1', '2026-01-10T10:00:00Z', '2026-02-10'), vac('2', 'V1', '2026-02-10T10:00:00Z', '2027-02-10'), vac('3', 'V2', '2026-03-01T10:00:00Z', '2026-11-01')]
    expect(proximaVacina(lista)).toEqual({ nome: 'Vacina V2', data: '2026-11-01' })
    expect(proximaVacina([])).toBeNull()
  })

  const ocorrencia = { planItemId: 'i1', planVersionId: 'v1', food: { id: 'f', name: 'Ração' }, plannedQuantity: 100, unit: 'g', scheduledAt: '2026-10-01T11:00:00Z', state: 'PENDING', lateMinutes: null, execution: null } as OcorrenciaAlimentar

  it('parcial exige quantidade, não feita exige motivo e correção exige 5 caracteres', () => {
    expect(validarExecucao(formExecucaoVazio(), false, lerDecimal).status).toBeTruthy()
    expect(validarExecucao({ ...formExecucaoVazio('PARTIAL') }, false, lerDecimal).quantidade).toBeTruthy()
    expect(validarExecucao({ ...formExecucaoVazio('PARTIAL'), quantidade: '50' }, false, lerDecimal)).toEqual({})
    expect(validarExecucao(formExecucaoVazio('NOT_DONE'), false, lerDecimal).motivoNaoFeito).toBeTruthy()
    expect(validarExecucao({ ...formExecucaoVazio('DONE'), motivoCorrecao: 'ops' }, true, lerDecimal).motivoCorrecao).toBeTruthy()
  })

  it('monta F6 e R5 com os campos do contrato', () => {
    const agora = new Date('2026-10-01T12:00:00Z')
    expect(montarExecucao(ocorrencia, { ...formExecucaoVazio('PARTIAL'), quantidade: '40,5' }, 'x', agora, lerDecimal)).toEqual({
      id: 'x', planItemId: 'i1', scheduledAt: '2026-10-01T11:00:00Z', status: 'PARTIAL', actualQuantity: 40.5, eventAt: agora.toISOString(),
    })
    const c = montarCorrecao(ocorrencia, { ...formExecucaoVazio('NOT_DONE'), motivoNaoFeito: 'Recusou', motivoCorrecao: ' Marquei errado ' }, 'y', agora, lerDecimal)
    expect(c.notDoneReason).toBe('Recusou')
    expect(c.correctionReason).toBe('Marquei errado')
  })

  it('só a marcação feita pelo próprio tutor pode ser corrigida por ele; resumos do dia', () => {
    const feita = { ...ocorrencia, state: 'DONE', execution: { authorship: { sourceDevice: 'TUTOR_PORTAL' } } } as OcorrenciaAlimentar
    const daClinica = { ...ocorrencia, state: 'DONE', execution: { authorship: { sourceDevice: 'APP_ANDROID' } } } as OcorrenciaAlimentar
    expect(ehMarcacaoDoTutor(feita)).toBe(true)
    expect(ehMarcacaoDoTutor(daClinica)).toBe(false)
    expect(ehMarcacaoDoTutor(ocorrencia)).toBe(false)
    expect(resumoDoDia([feita, ocorrencia])).toEqual({ feitas: 1, total: 2 })
    const p = pendentesPorAnimal([{ animal: { id: 'a1' }, state: 'LATE' }, { animal: { id: 'a1' }, state: 'PENDING' }] as never)
    expect(p.a1).toEqual({ pendentes: 1, atrasadas: 1 })
  })
})
