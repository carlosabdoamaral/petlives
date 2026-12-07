package com.carlosamaral.petlives.alerts

import org.springframework.jdbc.core.simple.JdbcClient

/**
 * O banco dos testes é compartilhado e outras classes (catálogo) criam regras ativas de teste (`RULE-TST-*`) que
 * disparariam nos testes de alertas. Chamado em `@BeforeEach` das classes clínicas e de alertas.
 */
fun deactivateForeignAlertRules(jdbc: JdbcClient) {
    jdbc.sql("UPDATE alert_rule SET active = false WHERE active AND code LIKE 'RULE-TST%'").update()
}
