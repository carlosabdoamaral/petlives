import type { Perfil } from '@/types/api'

/**
 * Cardinalidade dos vínculos de usuário (contratos §5.1, 422 `invalid-links`; telas.md §3.15).
 * - ADMIN: sem vínculos (acesso global).
 * - VET: 1..n empresas e ao menos 1 endereço.
 * - OBSERVER e TUTOR: exatamente 1 empresa e ao menos 1 endereço (o contrato vale sobre o "1 endereço" da tela).
 * - Todo endereço pertence a uma das empresas escolhidas.
 * - TUTOR exige o cadastro de tutor da mesma empresa.
 * É só conforto de interface: o servidor revalida.
 */
export type EntradaVinculos = {
  perfil: Perfil
  companyIds: string[]
  addressIds: string[]
  /** Todos os endereços conhecidos (id → empresa), para conferir a pertinência. */
  enderecos: { id: string; companyId: string }[]
  tutorId?: string | null
  /** Empresa do tutor escolhido (quando conhecida). */
  tutorCompanyId?: string | null
}

export type ErrosVinculos = { empresas?: string; enderecos?: string; tutor?: string; perfil?: string }
export type ResultadoVinculos = { valido: boolean; erros: ErrosVinculos }

const ROTULO_PERFIL: Record<Perfil, string> = { ADMIN: 'Administrador', VET: 'Veterinário', OBSERVER: 'Observador', TUTOR: 'Tutor' }

export function validarVinculos(e: EntradaVinculos): ResultadoVinculos {
  const erros: ErrosVinculos = {}
  const rotulo = ROTULO_PERFIL[e.perfil]
  const empresas = new Set(e.companyIds)

  if (e.perfil === 'ADMIN') {
    if (e.companyIds.length > 0 || e.addressIds.length > 0) erros.perfil = 'Administrador tem acesso global e não recebe vínculos.'
    return { valido: Object.keys(erros).length === 0, erros }
  }

  if (e.perfil === 'VET') {
    if (empresas.size < 1) erros.empresas = 'Veterinário precisa de pelo menos uma empresa.'
  } else if (empresas.size > 1) {
    erros.empresas = `${rotulo} tem um único vínculo. Escolha qual manter.`
  } else if (empresas.size < 1) {
    erros.empresas = `${rotulo} precisa de uma empresa.`
  }

  if (e.addressIds.length < 1) {
    erros.enderecos = `${rotulo} precisa de pelo menos um endereço.`
  } else {
    const porId = new Map(e.enderecos.map((a) => [a.id, a.companyId]))
    const fora = e.addressIds.some((id) => !empresas.has(porId.get(id) ?? ''))
    if (fora) erros.enderecos = 'Todo endereço precisa pertencer a uma das empresas escolhidas.'
  }

  if (e.perfil === 'TUTOR') {
    if (!e.tutorId) erros.tutor = 'Ligue o usuário a um cadastro de tutor para que ele veja os seus animais.'
    else if (e.tutorCompanyId && !empresas.has(e.tutorCompanyId)) erros.tutor = 'O tutor precisa ser da mesma empresa do vínculo.'
  }

  return { valido: Object.keys(erros).length === 0, erros }
}

/** Texto de apoio fixo sob o seletor de perfil (telas.md §3.15: "regra exibida como texto de apoio"). */
export function regraDoPerfil(perfil: Perfil): string {
  switch (perfil) {
    case 'ADMIN':
      return 'Administrador tem acesso global e não recebe vínculos com empresa ou endereço.'
    case 'VET':
      return 'Veterinário: uma ou mais empresas e, em cada uma, ao menos um endereço.'
    case 'OBSERVER':
      return 'Observador: exatamente uma empresa e ao menos um endereço. Só leitura, sem dados de tutores.'
    case 'TUTOR':
      return 'Tutor: exatamente uma empresa, ao menos um endereço e a ligação com o cadastro de tutor.'
  }
}

/** "Unisul · 2 endereços" para a lista de usuários. */
export function resumoVinculos(u: { companies: { name: string }[]; addresses: unknown[]; profile: Perfil }): string {
  if (u.profile === 'ADMIN') return 'Acesso global'
  const e = u.companies.length
  const a = u.addresses.length
  const empresa = e === 0 ? 'Sem empresa' : e === 1 ? u.companies[0].name : `${e} empresas`
  return `${empresa} · ${a} ${a === 1 ? 'endereço' : 'endereços'}`
}
