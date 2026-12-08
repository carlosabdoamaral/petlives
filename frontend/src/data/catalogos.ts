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
  /** Catálogo da semente, só leitura (contratos §5.3): lido do pacote `GET /api/web/v1/catalogs`, sem rotas K. */
  somenteLeitura?: boolean
  /** Chave da lista no pacote de catálogos (`CatalogBundle`, contratos §9.1). */
  pacote?: string
}

export const CATALOGOS: readonly InfoCatalogo[] = [
  { slug: 'especies', api: 'species', rotulo: 'Espécies', singular: 'espécie', formulario: 'painel', versionado: false },
  { slug: 'racas', api: 'breeds', rotulo: 'Raças', singular: 'raça', formulario: 'painel', versionado: false },
  { slug: 'vacinas', api: 'vaccines', rotulo: 'Vacinas', singular: 'vacina', formulario: 'painel', versionado: false },
  { slug: 'alimentos', api: 'foods', rotulo: 'Alimentos', singular: 'alimento', formulario: 'painel', versionado: false },
  { slug: 'faixas-referencia', api: 'reference-ranges', rotulo: 'Faixas de referência', singular: 'faixa de referência', formulario: 'painel', versionado: true },
  { slug: 'limites-rigidos', api: 'hard-limits', rotulo: 'Limites rígidos', singular: 'limite rígido', formulario: 'painel', versionado: true },
  { slug: 'regras-alerta', api: 'alert-rules', rotulo: 'Regras de alerta', singular: 'regra de alerta', formulario: 'pagina', versionado: true },
  { slug: 'cores-pelagem', api: 'coat-colors', rotulo: 'Cores de pelagem', singular: 'cor de pelagem', formulario: 'painel', versionado: false },
  // Catálogos da semente: só leitura (mudam por changelog novo), contratos §5.3.
  { slug: 'escalas-ecc', api: 'bcs_scale', rotulo: 'Escalas de condição corporal', singular: 'escala', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'bcsScales' },
  { slug: 'gestacao', api: 'gestation_reference', rotulo: 'Duração da gestação', singular: 'referência', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'gestationReferences' },
  { slug: 'medidas-corporais', api: 'body_measurement_type', rotulo: 'Medidas corporais', singular: 'medida', formulario: 'painel', versionado: false, somenteLeitura: true, pacote: 'bodyMeasurementTypes' },
  { slug: 'formulas-peso', api: 'weight_formula', rotulo: 'Fórmulas de peso', singular: 'fórmula', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'weightFormulas' },
  { slug: 'predisposicoes-raca', api: 'breed_predisposition', rotulo: 'Predisposições de raça', singular: 'predisposição', formulario: 'painel', versionado: false, somenteLeitura: true, pacote: 'breedPredispositions' },
  { slug: 'modelos-anamnese', api: 'anamnesis_template', rotulo: 'Modelos de anamnese', singular: 'modelo', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'anamnesisTemplates' },
  { slug: 'checklist-ambiente', api: 'environment_checklist_item', rotulo: 'Itens do checklist ambiental', singular: 'item', formulario: 'painel', versionado: false, somenteLeitura: true, pacote: 'environmentChecklistItems' },
  { slug: 'parametros-clinicos', api: 'clinical_setting', rotulo: 'Parâmetros clínicos', singular: 'parâmetro', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'clinicalSettings' },
  { slug: 'motivos-descarte', api: 'dismiss_reason', rotulo: 'Motivos de descarte de alerta', singular: 'motivo', formulario: 'painel', versionado: false, somenteLeitura: true, pacote: 'dismissReasons' },
  { slug: 'hidratacao', api: 'hydration_reference', rotulo: 'Referências de hidratação', singular: 'referência', formulario: 'painel', versionado: true, somenteLeitura: true, pacote: 'hydrationReferences' },
  { slug: 'campos-completude', api: 'completeness_field', rotulo: 'Campos de completude', singular: 'campo', formulario: 'painel', versionado: false, somenteLeitura: true, pacote: 'completenessFields' },
]

export function catalogoPorSlug(slug: unknown): InfoCatalogo | null {
  return CATALOGOS.find((c) => c.slug === slug) ?? null
}

export const CATALOGO_INICIAL = CATALOGOS[0].slug
