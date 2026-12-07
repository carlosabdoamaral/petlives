package com.carlosamaral.petlives.shared.integration

import java.util.UUID

/**
 * Estado reprodutivo derivado (modelo-dados §3.7), fornecido pelo módulo reproduction e consumido pela ficha do animal
 * (registry). Fica em `shared` porque nenhum módulo importa classes de outro (ADR-020). O módulo registry o obtém por
 * `ObjectProvider`: sem implementação, `AnimalDetail.reproductiveStatus` continua nulo.
 */
interface ReproductiveStatusPort {
    /** `ReproductiveStatus` do contrato (§7.5) para o animal; o chamador já validou o escopo. */
    fun statusOf(animalId: UUID, sex: String): Any
}
