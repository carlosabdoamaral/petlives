import { reactive } from 'vue'
import { aoSair } from '@/services/api'
import type { Aviso } from '@/types/ui'

export interface OpcoesAviso {
  rotuloAcao?: string
  aoAcionar?: () => void
  /** Padrão 5000 ms (telas.md §3.0). */
  duracaoMs?: number
}

/** Estado de layout: gaveta do menu no mobile e avisos (toast "Atendimento salvo."). Não persiste nada. */
export class LayoutStore {
  private static inst: LayoutStore | null = null
  static get instancia(): LayoutStore {
    return (this.inst ??= new LayoutStore())
  }

  readonly estado = reactive<{ menuAberto: boolean; avisos: Aviso[] }>({ menuAberto: false, avisos: [] })
  private proximoId = 1
  private temporizadores = new Map<number, ReturnType<typeof setTimeout>>()

  private constructor() {
    aoSair(() => this.limpar())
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
