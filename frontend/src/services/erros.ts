import { ProblemaApi, mensagemDeErro } from './api'
import type { FieldError } from '@/types/api'

/** Mensagens pt-BR por `type` do problema (catálogo de erros, contratos §10) para ações de cadastro. */
const MENSAGENS: Record<string, string> = {
  'field-conflict': 'Outra pessoa alterou este cadastro enquanto você editava. Recarregue a página e refaça a alteração.',
  'version-conflict': 'O cadastro mudou desde que você o abriu. Recarregue a página e tente de novo.',
  'email-already-used': 'Já existe um usuário com este e-mail.',
  'document-already-used': 'Já existe uma empresa com este documento.',
  'code-already-used': 'Já existe um item com este código.',
  'invalid-links': 'Os vínculos não respeitam as regras do perfil. Revise empresa e endereços.',
  'profile-immutable': 'O perfil não muda depois que o usuário é criado.',
  'cannot-delete-self': 'Você não pode inativar o seu próprio usuário.',
  'company-has-active-addresses': 'Esta empresa ainda tem endereços ativos. Inative os endereços antes.',
  'address-has-active-animals': 'Este endereço tem animais ativos. Transfira ou inative os animais antes.',
  'tutor-has-animals': 'Este tutor tem animais cadastrados e não pode ser inativado.',
  'tutor-anonymized': 'Tutor anonimizado não pode ser editado.',
  'tutor-already-anonymized': 'Este tutor já foi anonimizado.',
  'suggestion-already-reviewed': 'Esta sugestão já foi analisada por outra pessoa.',
  'export-already-running': 'Já existe uma exportação em andamento. Aguarde terminar.',
  'admin-cannot-record-clinical': 'O administrador não registra dados clínicos. Peça a um veterinário.',
  forbidden: 'Você não tem permissão para esta ação.',
  'not-found': 'Registro não encontrado ou fora do seu escopo.',
}

export type ErroDeAcao = { geral: string; campos: FieldError[]; slug: string; correlationId: string | null }

/** Interpreta um erro de API para formulário/ação: erros por campo + mensagem geral em pt-BR. */
export function descreverErro(e: unknown): ErroDeAcao {
  if (e instanceof ProblemaApi) {
    const campos = e.erros
    const conhecida = MENSAGENS[e.slug]
    const geral = conhecida ?? (campos.length > 0 ? '' : mensagemDeErro(e))
    return { geral, campos, slug: e.slug, correlationId: e.correlationId }
  }
  return { geral: mensagemDeErro(e), campos: [], slug: '', correlationId: null }
}

/** Mensagem curta para toasts e banners (sem erros por campo). */
export function mensagemDeAcao(e: unknown): string {
  const d = descreverErro(e)
  return d.geral || d.campos[0]?.message || mensagemDeErro(e)
}
