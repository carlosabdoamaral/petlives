package com.carlosamaral.petlives.environment.domain

import java.math.BigDecimal
import java.math.RoundingMode

/** Faixa do índice (`clinical_setting` ENVIRONMENT_INDEX): vale o maior `min` que o índice alcança. */
data class IndexBand(val min: BigDecimal, val label: String)

/** Configuração lida de `clinical_setting`: pontos por classificação (ENVIRONMENT_SCALE) e faixas/mínimo (ENVIRONMENT_INDEX). */
data class EnvironmentIndexConfig(
    /** classificação → pontos; `null` = excluída do cálculo (NOT_APPLICABLE). */
    val points: Map<String, Int?>,
    val bands: List<IndexBand>,
    val minimumItemsForIndex: Int,
)

data class EnvironmentIndex(val score: BigDecimal, val band: String)

data class EnvironmentSummary(val adequate: Int, val partial: Int, val inadequate: Int, val notApplicable: Int)

object EnvironmentRules {

    /**
     * Índice = 100 × Σpontos ÷ (máximo de pontos × itens avaliados sem NOT_APPLICABLE), uma casa decimal (VET-21).
     * O máximo por item é o maior valor da escala (2 na semente). `null` quando os itens avaliados são menos que
     * `minimumItemsForIndex` (ou não há nenhum).
     */
    fun index(ratings: Collection<String>, config: EnvironmentIndexConfig): EnvironmentIndex? {
        val scored = ratings.mapNotNull { config.points[it] }
        val maxPoints = config.points.values.filterNotNull().maxOrNull() ?: return null
        if (scored.isEmpty() || maxPoints <= 0 || scored.size < config.minimumItemsForIndex) return null
        val score = BigDecimal(100 * scored.sum()).divide(BigDecimal(maxPoints * scored.size), 1, RoundingMode.HALF_UP)
        val band = config.bands.sortedByDescending { it.min }.firstOrNull { score >= it.min }?.label ?: return EnvironmentIndex(score, "")
        return EnvironmentIndex(score, band)
    }

    fun summary(ratings: Collection<String>): EnvironmentSummary = EnvironmentSummary(
        ratings.count { it == "ADEQUATE" }, ratings.count { it == "PARTIAL" },
        ratings.count { it == "INADEQUATE" }, ratings.count { it == "NOT_APPLICABLE" },
    )
}
