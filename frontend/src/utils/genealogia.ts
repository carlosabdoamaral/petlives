/** Posiciona os nós da genealogia numa grade (geração = coluna). Puro, sem DOM. */
import type { GenealogyNode } from '@/types/animal'

export type TipoCelula = 'animal' | 'externo' | 'desconhecido'

export interface CelulaGenealogia {
  chave: string
  /** 0 = o animal; 1 = pais; 2 = avós; 3 = bisavós. */
  geracao: number
  /** Caminho a partir do animal: "M" mãe, "P" pai, "MP" pai da mãe... */
  caminho: string
  papel: string
  tipo: TipoCelula
  nome: string
  detalhe: string
  /** Id do animal interno que o usuário pode abrir; nulo para externo, desconhecido ou fora do escopo. */
  idLink: string | null
  foraDoEscopo: boolean
  /** Linha inicial (1-based) e quantas linhas ocupa na grade de `2^geracoes` linhas. */
  linhaInicial: number
  linhas: number
}

const ROTULO_BASE: Record<number, [string, string]> = { 1: ['Mãe', 'Pai'], 2: ['Avó', 'Avô'], 3: ['Bisavó', 'Bisavô'] }

/** "Mãe", "Avô paterno", "Bisavó materna": o sexo vem do último passo; o lado, do primeiro. */
export function papelDoCaminho(caminho: string): string {
  if (caminho === '') return 'Animal'
  const [fem, masc] = ROTULO_BASE[caminho.length] ?? ['Ancestral', 'Ancestral']
  const feminino = caminho.endsWith('M')
  const base = feminino ? fem : masc
  if (caminho.length === 1) return base
  const materno = caminho.startsWith('M')
  const lado = feminino ? (materno ? 'materna' : 'paterna') : materno ? 'materno' : 'paterno'
  return `${base} ${lado}`
}

function indiceNaGeracao(caminho: string): number {
  let n = 0
  for (const c of caminho) n = n * 2 + (c === 'P' ? 1 : 0)
  return n
}

/** `geracoes` = quantas gerações de ancestrais desenhar (1 a 3). Nó nulo vira "Não informado" e não gera descendentes. */
export function celulasGenealogia(raiz: GenealogyNode, geracoes = 3): CelulaGenealogia[] {
  const total = Math.pow(2, geracoes)
  const lista: CelulaGenealogia[] = []

  const visitar = (no: GenealogyNode | null, caminho: string): void => {
    const g = caminho.length
    const span = Math.pow(2, geracoes - g)
    const base = { chave: `g${g}-${caminho || 'raiz'}`, geracao: g, caminho, papel: papelDoCaminho(caminho), linhaInicial: indiceNaGeracao(caminho) * span + 1, linhas: span }
    if (no === null || (no.animal === null && no.external === null)) {
      lista.push({ ...base, tipo: 'desconhecido', nome: 'Não informado', detalhe: '', idLink: null, foraDoEscopo: false })
      return
    }
    if (no.animal) {
      lista.push({
        ...base,
        tipo: 'animal',
        nome: no.animal.name,
        detalhe: no.animal.breedName ?? no.animal.speciesName,
        idLink: no.inScope ? no.animal.id : null,
        foraDoEscopo: !no.inScope,
      })
    } else if (no.external) {
      lista.push({ ...base, tipo: 'externo', nome: no.external.name, detalhe: no.external.registry ? `Registro ${no.external.registry}` : 'Animal de fora do sistema', idLink: null, foraDoEscopo: false })
    }
    if (g < geracoes) {
      visitar(no.mother, `${caminho}M`)
      visitar(no.father, `${caminho}P`)
    }
  }

  visitar(raiz, '')
  // A raiz ocupa a grade inteira, centralizada na coluna.
  lista[0].linhaInicial = 1
  lista[0].linhas = total
  return lista
}
