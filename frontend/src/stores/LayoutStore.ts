import { reactive } from 'vue'
import { aoSair } from '@/services/api'
import { ehObjeto, gravar, ler } from '@/services/armazenamento'
import type { Aviso } from '@/types/ui'

/** Chave versionada da preferência do menu lateral (recolhido/expandido). */
export const CHAVE_LAYOUT = 'petlives.layout.v1'
/** Abaixo disso (--bp-medium, 1200 px) o menu começa recolhido (trilho de ícones) se a pessoa nunca escolheu. */
export const QUERY_MENU_COMPACTO = '(max-width: 1199px)'

interface PreferenciaLayout {
  menuRecolhido: boolean
}
const ehPreferencia = (v: unknown): v is PreferenciaLayout => ehObjeto(v) && typeof v.menuRecolhido === 'boolean'

function telaCompacta(): boolean {
  if (typeof window === 'undefined') return false
  if (typeof window.matchMedia === 'function') return window.matchMedia(QUERY_MENU_COMPACTO).matches
  return window.innerWidth < 1200
}

export interface OpcoesAviso {
  rotuloAcao?: string
  aoAcionar?: () => void
  /** Padrão 5000 ms (telas.md §3.0). */
  duracaoMs?: number
}

/**
 * Estado de layout: gaveta do menu no mobile, menu lateral recolhido/expandido no desktop e avisos (toast "Atendimento salvo.").
 * Só a escolha explícita de recolher/expandir é persistida (`petlives.layout.v1`); sem escolha, o padrão acompanha a largura da tela
 * (recolhido abaixo de 1200 px) e é reavaliado quando a janela muda de faixa.
 */
export class LayoutStore {
  private static inst: LayoutStore | null = null
  static get instancia(): LayoutStore {
    return (this.inst ??= new LayoutStore())
  }
  /** Só para testes: descarta o singleton e cria outro lendo o storage e a largura atuais. */
  static recriar(): LayoutStore {
    this.inst?.desligar()
    this.inst = null
    return this.instancia
  }

  readonly estado = reactive<{ menuAberto: boolean; menuRecolhido: boolean; avisos: Aviso[] }>({ menuAberto: false, menuRecolhido: false, avisos: [] })
  private proximoId = 1
  private temporizadores = new Map<number, ReturnType<typeof setTimeout>>()
  /** `true` quando a pessoa escolheu recolher/expandir (valor persistido); `false` = segue a largura da tela. */
  private escolhaExplicita = false
  private consulta: MediaQueryList | null = null
  private readonly aoMudarLargura = (): void => {
    if (!this.escolhaExplicita) this.estado.menuRecolhido = telaCompacta()
  }

  private constructor() {
    aoSair(() => this.limpar())
    const salva = ler(CHAVE_LAYOUT, ehPreferencia)
    this.escolhaExplicita = salva !== null
    this.estado.menuRecolhido = salva ? salva.menuRecolhido : telaCompacta()
    if (typeof window !== 'undefined' && typeof window.matchMedia === 'function') {
      this.consulta = window.matchMedia(QUERY_MENU_COMPACTO)
      this.consulta.addEventListener?.('change', this.aoMudarLargura)
    }
  }

  private desligar(): void {
    this.consulta?.removeEventListener?.('change', this.aoMudarLargura)
    this.consulta = null
  }

  /** Recolhe ou expande o menu lateral (desktop) e guarda a escolha. */
  definirRecolhido(recolhido: boolean): void {
    this.estado.menuRecolhido = recolhido
    this.escolhaExplicita = true
    gravar(CHAVE_LAYOUT, { menuRecolhido: recolhido } satisfies PreferenciaLayout)
  }
  alternarRecolhido(): void {
    this.definirRecolhido(!this.estado.menuRecolhido)
  }

  abrirMenu(): void {
    this.estado.menuAberto = true
  }
  fecharMenu(): void {
    this.estado.menuAberto = false
  }
  alternarMenu(): void {
    this.estado.menuAberto = !this.estado.menuAberto
  }

  /** Mostra um aviso inferior (`role="status"`) por 5 s. Devolve o id para dispensar antes. */
  mostrarAviso(texto: string, opcoes: OpcoesAviso = {}): number {
    const id = this.proximoId++
    this.estado.avisos.push({ id, texto, rotuloAcao: opcoes.rotuloAcao ?? null, aoAcionar: opcoes.aoAcionar ?? null })
    this.temporizadores.set(id, setTimeout(() => this.dispensar(id), opcoes.duracaoMs ?? 5000))
    return id
  }

  dispensar(id: number): void {
    const t = this.temporizadores.get(id)
    if (t) clearTimeout(t)
    this.temporizadores.delete(id)
    this.estado.avisos = this.estado.avisos.filter((a) => a.id !== id)
  }

  limpar(): void {
    for (const t of this.temporizadores.values()) clearTimeout(t)
    this.temporizadores.clear()
    this.estado.avisos = []
    this.estado.menuAberto = false
  }
}
