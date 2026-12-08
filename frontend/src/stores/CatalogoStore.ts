import { reactive } from 'vue'
import { aoSair, ProblemaApi } from '@/services/api'
import { buscarCatalogos } from '@/services/catalogos'
import type { CatalogosPortal, EscalaEcc, ModeloAnamnese, RacaCatalogo } from '@/types/catalogo'

/**
 * Cache em memória do pacote de catálogos (`GET /catalogs`). Não persiste nada (os catálogos mudam por versão
 * e a sessão limpa tudo ao sair). `carregar()` é single-flight.
 */
export class CatalogoStore {
  private static inst: CatalogoStore | null = null
  static get instancia(): CatalogoStore {
    return (this.inst ??= new CatalogoStore())
  }
  /** Só para testes. */
  static recriar(): CatalogoStore {
    this.inst = new CatalogoStore()
    return this.inst
  }

  readonly estado = reactive<{ dados: CatalogosPortal | null; carregando: boolean; erro: ProblemaApi | null }>({ dados: null, carregando: false, erro: null })
  private emCurso: Promise<CatalogosPortal | null> | null = null

  private constructor() {
    aoSair(() => this.limpar())
  }

  get dados(): CatalogosPortal | null {
    return this.estado.dados
  }

  carregar(forcar = false): Promise<CatalogosPortal | null> {
    if (this.estado.dados && !forcar) return Promise.resolve(this.estado.dados)
    this.emCurso ??= (async () => {
      this.estado.carregando = true
      this.estado.erro = null
      try {
        this.estado.dados = await buscarCatalogos()
        return this.estado.dados
      } catch (e) {
        this.estado.erro = e instanceof ProblemaApi ? e : new ProblemaApi({ status: 0 })
        return null
      } finally {
        this.estado.carregando = false
        this.emCurso = null
      }
    })()
    return this.emCurso
  }

  limpar(): void {
    this.estado.dados = null
    this.estado.erro = null
    this.estado.carregando = false
    this.emCurso = null
  }

  racasDaEspecie(especieId: string): RacaCatalogo[] {
    return (this.estado.dados?.breeds ?? []).filter((b) => b.speciesId === especieId).sort((a, b) => a.name.localeCompare(b.name, 'pt-BR'))
  }

  /** Escala de ECC da espécie (`species.bcsScaleCode`), ou a primeira da espécie. */
  escalaEcc(especieId: string): EscalaEcc | null {
    const d = this.estado.dados
    if (!d) return null
    const sp = d.species.find((s) => s.id === especieId)
    return d.bcsScales.find((e) => e.code === sp?.bcsScaleCode) ?? d.bcsScales.find((e) => e.speciesId === especieId) ?? null
  }

  /** Modelo de anamnese: o da espécie, senão o geral (`speciesId` nulo). */
  modeloAnamnese(especieId: string): ModeloAnamnese | null {
    const lista = this.estado.dados?.anamnesisTemplates ?? []
    return lista.find((m) => m.speciesId === especieId) ?? lista.find((m) => m.speciesId === null) ?? lista[0] ?? null
  }
}
