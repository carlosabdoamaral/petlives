package com.carlosamaral.petlives.clinical.domain

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AgeBandsTest {
    @Test
    fun `cao tem neonato, filhote e adulto sem lacunas entre os grupos`() {
        assertEquals(
            listOf(AgeBand(AgeGroup.NEONATE, 0, 14), AgeBand(AgeGroup.YOUNG, 15, 365), AgeBand(AgeGroup.ADULT, 366, null)),
            AgeBands.of(14, 365),
        )
    }

    @Test
    fun `especie sem neonato comeca no filhote e especie sem limites so tem adulto sem corte`() {
        assertEquals(listOf(AgeBand(AgeGroup.YOUNG, 0, 180), AgeBand(AgeGroup.ADULT, 181, null)), AgeBands.of(null, 180))
        assertEquals(listOf(AgeBand(AgeGroup.ADULT, null, null)), AgeBands.of(null, null))
    }
}
