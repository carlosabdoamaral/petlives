import { reactive } from 'vue'
import type { Perfil } from '@/types/api'
import type { TokenResponse, UserMe } from '@/types/usuario'
import { ehObjeto, gravar, ler, remover } from '@/services/armazenamento'
import { configurarSessao, executarLimpadores, ProblemaApi } from '@/services/api'
import { buscarMe, login, logout, renovarTokens } from '@/services/auth'
import { pode, rotaInicial, type Acao } from '@/utils/permissoes'
import { iniciais } from '@/utils/formatacao'

export const CHAVE_SESSAO = 'petlives.sessao.v1'
/** Margem para renovar antes de o token de acesso vencer. */
const MARGEM_MS = 30_000
const LIMITE_TOKEN = 4096

interface TokenGuardado {
  token: string
  /** Instante de expiração em ms desde a época. */
  expiraEm: number
}
export interface SessaoGuardada {
  acesso: TokenGuardado | null
  refresh: TokenGuardado | null
}

const tokenValido = (v: unknown): v is string => typeof v === 'string' && v.length > 0 && v.length <= LIMITE_TOKEN && !/\s/.test(v)
const expiracaoValida = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v) && v > 0

function lerPar(bruto: Record<string, unknown>, chaveToken: string, chaveExp: string): TokenGuardado | null {
  const token = bruto[chaveToken]
  const exp = bruto[chaveExp]
  return tokenValido(token) && expiracaoValida(exp) ? { token, expiraEm: exp } : null
}

/** Lê o storage validando cada campo: par inválido vira null, nunca quebra a sessão. */
export function lerSessaoGuardada(): SessaoGuardada {
  const bruto = ler(CHAVE_SESSAO, ehObjeto)
  if (!bruto) return { acesso: null, refresh: null }
  return {
    acesso: lerPar(bruto, 'accessToken', 'accessTokenExpiresAt'),
    refresh: lerPar(bruto, 'refreshToken', 'refreshTokenExpiresAt'),
  }
}

/**
 * Sessão do usuário (singleton reativo, sem Pinia). Guarda só tokens e expirações no storage
 * (`petlives.sessao.v1`); o perfil, o escopo e o contador vêm sempre de `GET /me`.
 * A interface esconde o que o perfil não pode; o backend é quem decide (regra de ouro 1).
 */
export class SessaoStore {
  private static inst: SessaoStore | null = null
  static get instancia(): SessaoStore {
    return (this.inst ??= new SessaoStore())
  }
  /** Só para testes: descarta o singleton e cria outro lendo o storage atual. */
  static recriar(): SessaoStore {
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{
    usuario: UserMe | null
    acesso: string | null
    acessoExpiraEm: number
    refresh: string | null
    refreshExpiraEm: number
    /** true quando a sessão acabou no meio do uso (a interface mostra o aviso de sessão expirada). */
    expirada: boolean
  }>({ usuario: null, acesso: null, acessoExpiraEm: 0, refresh: null, refreshExpiraEm: 0, expirada: false })

  /** Resolve quando a sessão guardada foi restaurada (renovação e `GET /me` incluídos). O guard da rota espera por ela. */
  readonly pronta: Promise<void>
  private restaurando = true

  private constructor() {
    configurarSessao({
      obterAcesso: () => this.estado.acesso,
      renovar: () => this.renovarAcesso(),
      aoExpirar: () => this.aoExpirar(),
    })
    this.pronta = this.restaurar().finally(() => {
      this.restaurando = false
    })
  }

  // ------------------------------------------------------------ leitura

  get autenticado(): boolean {
    return this.estado.usuario !== null
  }
  get usuario(): UserMe | null {
    return this.estado.usuario
  }
  get perfil(): Perfil | null {
    return this.estado.usuario?.profile ?? null
  }
  /** Escopo efetivo de dados (informativo: o backend aplica o escopo em toda consulta). */
  get escopo(): UserMe['effectiveScope'] | null {
    return this.estado.usuario?.effectiveScope ?? null
  }
  get nome(): string {
    return this.estado.usuario?.name ?? ''
  }
  get iniciais(): string {
    return iniciais(this.estado.usuario?.name)
  }
  get subtitulo(): string {
    return this.estado.usuario?.displaySubtitle ?? ''
  }
  /** Conflitos de sincronização abertos (contador do menu). */
  get conflitosAbertos(): number {
    return this.estado.usuario?.counters.openSyncConflicts ?? 0
  }
  get ehSomenteLeitura(): boolean {
    return this.perfil === 'OBSERVER'
  }
  get rotaInicial(): string {
    return rotaInicial(this.perfil)
  }

  /** O usuário atual pode executar a ação? (matriz em `utils/permissoes.ts`.) */
  pode(acao: Acao): boolean {
    return pode(this.perfil, acao)
  }
  /** O perfil atual está na lista (usado pelo guard de rota). */
  temPerfil(perfis: readonly Perfil[]): boolean {
    return this.perfil !== null && perfis.includes(this.perfil)
  }

  // ------------------------------------------------------------ ações

  /** Faz login e devolve a rota inicial do perfil. Erros chegam como ProblemaApi (401, 423 com `lockedUntil`, 403). */
  async entrar(email: string, senha: string): Promise<string> {
    const t = await login({ email: email.trim(), password: senha })
    this.instalar(t)
    return this.rotaInicial
  }

  /** Recarrega `/me` (atualiza o contador de conflitos e o escopo). Silencioso em erro de rede. */
  async atualizarUsuario(): Promise<void> {
    if (!this.estado.acesso) return
    try {
      this.estado.usuario = await buscarMe()
    } catch {
      /* mantém o que já tinha */
    }
  }

  /** Sai: revoga o refresh token (melhor esforço, até 3 s) e limpa tudo. */
  async sair(): Promise<void> {
    const r = this.estado.refresh
    if (r && this.estado.acesso) {
      await Promise.race([logout(r).catch(() => undefined), new Promise<void>((resolve) => setTimeout(resolve, 3000))])
    }
    this.limpar()
  }

  /** Esquece a sessão (sem chamar a API) e apaga dados das stores. */
  limpar(): void {
    this.estado.usuario = null
    this.estado.acesso = null
    this.estado.acessoExpiraEm = 0
    this.estado.refresh = null
    this.estado.refreshExpiraEm = 0
    remover(CHAVE_SESSAO)
    executarLimpadores()
  }

  /** A interface já mostrou o aviso de sessão expirada. */
  reconhecerExpiracao(): void {
    this.estado.expirada = false
  }

  // ------------------------------------------------------------ internos

  private instalar(t: TokenResponse): void {
    const acessoExp = Date.parse(t.accessTokenExpiresAt)
    const refreshExp = Date.parse(t.refreshTokenExpiresAt)
    this.estado.acesso = t.accessToken
    this.estado.acessoExpiraEm = Number.isFinite(acessoExp) ? acessoExp : Date.now() + 60_000
    this.estado.refresh = t.refreshToken
    this.estado.refreshExpiraEm = Number.isFinite(refreshExp) ? refreshExp : Date.now() + 3_600_000
    this.estado.usuario = t.user
    this.estado.expirada = false
    gravar(CHAVE_SESSAO, {
      accessToken: t.accessToken,
      accessTokenExpiresAt: this.estado.acessoExpiraEm,
      refreshToken: t.refreshToken,
      refreshTokenExpiresAt: this.estado.refreshExpiraEm,
    })
  }

  /**
   * Usada pelo cliente da API em 401. true = renovou; false = servidor recusou o refresh (sessão acabou).
   * Falha de rede propaga (status 0) sem encerrar a sessão.
   */
  private async renovarAcesso(): Promise<boolean> {
    const r = this.estado.refresh
    if (!r || this.estado.refreshExpiraEm <= Date.now()) return false
    try {
      const t = await renovarTokens(r)
      this.instalar(t)
      return true
    } catch (e) {
      if (e instanceof ProblemaApi && e.status === 0) throw e
      return false
    }
  }

  private aoExpirar(): void {
    const estavaLogado = this.estado.acesso !== null || this.estado.usuario !== null
    this.limpar()
    if (estavaLogado && !this.restaurando) this.estado.expirada = true
  }

  private async restaurar(): Promise<void> {
    const g = lerSessaoGuardada()
    const agora = Date.now()
    if (!g.refresh || g.refresh.expiraEm <= agora) {
      remover(CHAVE_SESSAO)
      return
    }
    this.estado.refresh = g.refresh.token
    this.estado.refreshExpiraEm = g.refresh.expiraEm
    if (g.acesso && g.acesso.expiraEm - MARGEM_MS > agora) {
      this.estado.acesso = g.acesso.token
      this.estado.acessoExpiraEm = g.acesso.expiraEm
    } else {
      try {
        if (!(await this.renovarAcesso())) return this.limpar()
      } catch {
        return this.esquecerEmMemoria() // sem rede: mantém o storage para a próxima tentativa
      }
    }
    try {
      this.estado.usuario = await buscarMe()
    } catch (e) {
      if (e instanceof ProblemaApi && e.status === 0) this.esquecerEmMemoria()
      else this.limpar()
    }
  }

  private esquecerEmMemoria(): void {
    this.estado.usuario = null
    this.estado.acesso = null
    this.estado.refresh = null
  }
}
