/** Tipos de apoio dos componentes de interface. */
export type VarianteBotao = 'primaria' | 'tonal' | 'neutra' | 'texto' | 'desabilitada' | 'escura'
export type TamanhoBotao = 40 | 44 | 48 | 52

export interface OpcaoUi<T extends string = string> {
  valor: T
  rotulo: string
  /** Opção não selecionável. */
  desabilitada?: boolean
}

export interface AbaUi {
  chave: string
  rotulo: string
}

/** Coluna da TabelaCrud. */
export interface ColunaCrud {
  /** Chave do campo na linha (aceita caminho com ponto: "species.name"). */
  chave: string
  rotulo: string
  /** Largura CSS opcional. */
  largura?: string
  /** Rótulo curto usado quando a tabela vira lista de cartões (<900 px); padrão = `rotulo`. */
  rotuloCartao?: string
  /** Formata o valor da célula como texto (padrão: String(valor ?? '—')). */
  formatar?: (valor: unknown, linha: Record<string, unknown>) => string
  /** Coluna aparece como título do cartão em <900 px. */
  titulo?: boolean
}

export type TipoCampoCrud = 'texto' | 'numero' | 'select' | 'area' | 'segmentado' | 'sim-nao'

/** Campo do FormularioCrud. */
export interface CampoCrud {
  chave: string
  rotulo: string
  tipo: TipoCampoCrud
  obrigatorio?: boolean
  opcoes?: OpcaoUi[]
  apoio?: string
  placeholder?: string
  /** Só leitura (ex.: código imutável na edição). */
  somenteLeitura?: boolean
  /** Linhas do textarea. */
  linhas?: number
}

export interface SecaoCrud {
  titulo?: string
  campos: CampoCrud[]
}

/** Aviso inferior (toast) mostrado pelo ToastHost; criado pela LayoutStore. */
export interface Aviso {
  id: number
  texto: string
  /** Rótulo da ação opcional (ex.: "Desfazer"). */
  rotuloAcao: string | null
  aoAcionar: (() => void) | null
}

export interface MigalhaUi {
  rotulo: string
  /** Destino; a última migalha (página atual) não tem. */
  para?: string
}
