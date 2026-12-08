import { describe, expect, it } from 'vitest'
import { PERMISSOES, pode, rotaInicial, type Acao } from '@/utils/permissoes'
import { montarMenu, itemAtivo, ITENS_MENU } from '@/data/menu'
import { voltaSegura } from '@/utils/rotas'

describe('pode(perfil, acao)', () => {
  it('ADMIN não cria registro clínico, mas corrige e marca execução de plano', () => {
    for (const a of ['atendimento.registrar', 'vacina.registrar', 'reproducao.registrar', 'plano.prescrever', 'ambiente.avaliar'] as Acao[]) {
      expect(pode('ADMIN', a)).toBe(false)
      expect(pode('VET', a)).toBe(true)
    }
    expect(pode('ADMIN', 'registro.corrigir')).toBe(true)
    expect(pode('ADMIN', 'plano.marcarExecucao')).toBe(true)
  })

  it('correção clínica: VET e ADMIN; observador e tutor não', () => {
    expect(pode('VET', 'registro.corrigir')).toBe(true)
    expect(pode('OBSERVER', 'registro.corrigir')).toBe(false)
    expect(pode('TUTOR', 'registro.corrigir')).toBe(false)
  })

  it('alertas: VET e ADMIN tratam; observador só vê; tutor não acessa alertas nem painel', () => {
    expect(pode('VET', 'alerta.tratar')).toBe(true)
    expect(pode('ADMIN', 'alerta.tratar')).toBe(true)
    expect(pode('OBSERVER', 'alerta.tratar')).toBe(false)
    expect(pode('OBSERVER', 'alerta.ver')).toBe(true)
    expect(pode('TUTOR', 'alerta.ver')).toBe(false)
    expect(pode('TUTOR', 'painel.ver')).toBe(false)
  })

  it('observador: somente leitura, sem CSV e sem dados de tutor', () => {
    expect(pode('OBSERVER', 'relatorio.ver')).toBe(true)
    expect(pode('OBSERVER', 'relatorio.exportar')).toBe(false)
    expect(pode('OBSERVER', 'tutor.verDadosPessoais')).toBe(false)
    expect(pode('OBSERVER', 'animal.cadastrar')).toBe(false)
    expect(pode('OBSERVER', 'animal.ver')).toBe(true)
  })

  it('tutor cadastra animal e marca execução do plano; não vê sincronização nem catálogos', () => {
    expect(pode('TUTOR', 'animal.cadastrar')).toBe(true)
    expect(pode('TUTOR', 'plano.marcarExecucao')).toBe(true)
    expect(pode('TUTOR', 'sincronizacao.ver')).toBe(false)
    expect(pode('TUTOR', 'catalogo.ver')).toBe(false)
  })

  it('catálogos: ADMIN gerencia, VET sugere; áreas administrativas só do ADMIN', () => {
    expect(pode('ADMIN', 'catalogo.gerenciar')).toBe(true)
    expect(pode('VET', 'catalogo.gerenciar')).toBe(false)
    expect(pode('VET', 'catalogo.sugerir')).toBe(true)
    for (const a of ['usuarios.gerenciar', 'auditoria.ver', 'lgpd.gerenciar', 'cadastros.gerenciar'] as Acao[]) {
      expect(PERMISSOES[a]).toEqual(['ADMIN'])
    }
  })

  it('sem perfil nunca pode', () => {
    expect(pode(null, 'animal.ver')).toBe(false)
    expect(pode(undefined, 'painel.ver')).toBe(false)
  })

  it('rota inicial por perfil', () => {
    expect(rotaInicial('TUTOR')).toBe('/meus-animais')
    expect(rotaInicial('VET')).toBe('/')
    expect(rotaInicial('ADMIN')).toBe('/')
  })
})

describe('menu lateral por perfil', () => {
  const rotulos = (p: Parameters<typeof montarMenu>[0]) => montarMenu(p).principal.map((i) => i.rotulo)
  it('veterinário', () => {
    expect(rotulos('VET')).toEqual(['Painel', 'Animais', 'Atendimentos', 'Agenda', 'Avaliação ambiental', 'Sincronização', 'Relatórios', 'Catálogos'])
    expect(montarMenu('VET').cadastros.map((i) => i.rotulo)).toEqual(['Tutores'])
  })
  it('observador não vê Sincronização', () => {
    expect(rotulos('OBSERVER')).toEqual(['Painel', 'Animais', 'Atendimentos', 'Agenda', 'Avaliação ambiental', 'Relatórios'])
  })
  it('tutor vê só Meus animais e Minha conta', () => {
    expect(rotulos('TUTOR')).toEqual(['Meus animais', 'Minha conta'])
  })
  it('administrador tem o grupo Cadastros', () => {
    expect(montarMenu('ADMIN').cadastros.map((i) => i.rotulo)).toEqual(['Empresas e endereços', 'Usuários e vínculos', 'Tutores', 'Catálogos', 'Auditoria', 'Privacidade/LGPD'])
  })
  it('item ativo: painel só na raiz; animais também na ficha', () => {
    const painel = ITENS_MENU.find((i) => i.chave === 'painel')!
    const animais = ITENS_MENU.find((i) => i.chave === 'animais')!
    expect(itemAtivo(painel, '/')).toBe(true)
    expect(itemAtivo(painel, '/animais')).toBe(false)
    expect(itemAtivo(animais, '/animais/abc')).toBe(true)
    expect(itemAtivo(animais, '/animaisx')).toBe(false)
  })
})

describe('voltaSegura (destino depois do login)', () => {
  it('aceita só caminho interno', () => {
    expect(voltaSegura('/animais/abc?aba=vacinas')).toBe('/animais/abc?aba=vacinas')
    expect(voltaSegura('//evil.com')).toBeNull()
    expect(voltaSegura('https://evil.com')).toBeNull()
    expect(voltaSegura('/' + String.fromCharCode(92) + 'evil.com')).toBeNull()
    expect(voltaSegura('/entrar')).toBeNull()
    expect(voltaSegura(['/x'])).toBeNull()
    expect(voltaSegura(undefined)).toBeNull()
  })
})
