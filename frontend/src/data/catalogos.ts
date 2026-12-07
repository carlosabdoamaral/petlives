/**
 * Catálogos administrativos: slug pt-BR da URL (`/cadastros/catalogos/:tipo`) e nome na API
 * (`/api/admin/v1/catalogs/{catalog}`, contratos §5.3).
 */
export interface InfoCatalogo {
  slug: string
  /** Nome do catálogo na API. */
  api: string
  rotulo: string
  /** Texto do botão primário: "Adicionar <singular>". */
  singular: string
  /** Formulário longo vai em página inteira; os demais em painel lateral (telas.md §3.14). */
  formulario: 'painel' | 'pagina'
  /** Versionado: alterar cria nova versão e retira a anterior (K4). */
  versionado: boolean
}

export const CATALOGOS: readonly InfoCatalogo[] = [
  { slug: 'especies', api: 'species', rotulo: 'Espécies', singular: 'espécie', formulario: 'painel', versionado: false },
  { slug: 'racas', api: 'breeds', rotulo: 'Raças', singular: 'raça', formulario: 'painel', versionado: false },
  { slug: 'vacinas', api: 'vaccines', rotulo: 'Vacinas', singular: 'vacina', formulario: 'painel', versionado: false },
  { slug: 'alimentos', api: 'foods', rotulo: 'Alimentos', singular: 'alimento', formulario: 'painel', versionado: false },
  { slug: 'faixas-referencia', api: 'reference-ranges', rotulo: 'Faixas de referência', singular: 'faixa de referência', formulario: 'painel', versionado: true },
  { slug: 'limites-rigidos', api: 'hard-limits', rotulo: 'Limites rígidos', singular: 'limite rígido', formulario: 'painel', versionado: true },
  { slug: 'regras-alerta', api: 'alert-rules', rotulo: 'Regras de alerta', singular: 'regra de alerta', formulario: 'pagina', versionado: true },
]

export function catalogoPorSlug(slug: unknown): InfoCatalogo | null {
  return CATALOGOS.find((c) => c.slug === slug) ?? null
}

export const CATALOGO_INICIAL = CATALOGOS[0].slug
