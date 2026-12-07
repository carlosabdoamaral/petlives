import type { Perfil } from '@/types/api'

/**
 * Matriz de permissões da interface (requisitos §4.1 + ADR-016 + precedência de telas.md).
 * É só conveniência de UI: o backend sempre revalida (regra de ouro 1); esconder não basta.
 *
 * Observações codificadas aqui:
 * - ADMIN nunca cria registro clínico (atendimento, vacina, evento reprodutivo, plano, avaliação ambiental),
 *   mas corrige registro e marca execução de plano.
 * - Correção clínica: qualquer VET no escopo (autor ou outro) e ADMIN.
 * - Reconhecer/resolver/descartar alerta: VET e ADMIN.
 * - OBSERVER: só leitura, sem exportar CSV, sem dados de tutor.
 * - TUTOR: não vê alertas nem painel; marca execução do plano alimentar.
 * - Conflitos de sincronização: ADMIN resolve; VET só os próprios (o chamador confere a autoria).
 */
export type Acao =
  | 'painel.ver'
  | 'animal.ver'
  | 'animal.cadastrar'
  | 'animal.editar'
  | 'animal.inativar'
  | 'animal.validar'
  | 'tutor.cadastrar'
  | 'tutor.verDadosPessoais'
  | 'atendimento.ver'
  | 'atendimento.registrar'
  | 'vacina.registrar'
  | 'reproducao.registrar'
  | 'plano.prescrever'
  | 'plano.marcarExecucao'
  | 'ambiente.avaliar'
  | 'registro.corrigir'
  | 'alerta.ver'
  | 'alerta.tratar'
  | 'agenda.ver'
  | 'sincronizacao.ver'
  | 'sincronizacao.resolver'
  | 'relatorio.ver'
  | 'relatorio.exportar'
  | 'catalogo.ver'
  | 'catalogo.gerenciar'
  | 'catalogo.sugerir'
  | 'usuarios.gerenciar'
  | 'cadastros.gerenciar'
  | 'auditoria.ver'
  | 'lgpd.gerenciar'

const A: Perfil = 'ADMIN'
const V: Perfil = 'VET'
const O: Perfil = 'OBSERVER'
const T: Perfil = 'TUTOR'

export const PERMISSOES: Record<Acao, readonly Perfil[]> = {
  'painel.ver': [A, V, O],
  'animal.ver': [A, V, O, T],
  'animal.cadastrar': [A, V, T],
  'animal.editar': [A, V, T],
  'animal.inativar': [A, V],
  'animal.validar': [V],
  'tutor.cadastrar': [A, V],
  'tutor.verDadosPessoais': [A, V, T],
  'atendimento.ver': [A, V, O],
  'atendimento.registrar': [V],
  'vacina.registrar': [V],
  'reproducao.registrar': [V],
  'plano.prescrever': [V],
  'plano.marcarExecucao': [A, V, T],
  'ambiente.avaliar': [V],
  'registro.corrigir': [A, V],
  'alerta.ver': [A, V, O],
  'alerta.tratar': [A, V],
  'agenda.ver': [A, V, O],
  'sincronizacao.ver': [A, V],
  'sincronizacao.resolver': [A, V],
  'relatorio.ver': [A, V, O],
  'relatorio.exportar': [A, V],
  'catalogo.ver': [A, V],
  'catalogo.gerenciar': [A],
  'catalogo.sugerir': [V],
  'usuarios.gerenciar': [A],
  'cadastros.gerenciar': [A],
  'auditoria.ver': [A],
  'lgpd.gerenciar': [A],
}

/** O perfil pode executar a ação? Sem perfil (não autenticado) nunca pode. */
export function pode(perfil: Perfil | null | undefined, acao: Acao): boolean {
  if (!perfil) return false
  return PERMISSOES[acao].includes(perfil)
}

/** Rota inicial depois do login: Tutor vai para os seus animais, os demais para o painel. */
export function rotaInicial(perfil: Perfil | null | undefined): string {
  return perfil === 'TUTOR' ? '/meus-animais' : '/'
}
