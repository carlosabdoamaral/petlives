package com.carlosamaral.petlives.support

import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.testcontainers.service.connection.ServiceConnection
import org.springframework.context.annotation.Bean
import org.testcontainers.postgresql.PostgreSQLContainer

/**
 * Um único Postgres 16 para toda a suíte. O container é um bean do contexto (e não um campo estático
 * com @Container) para que o ciclo de vida acompanhe o contexto do Spring, que é reaproveitado entre classes.
 */
@TestConfiguration(proxyBeanMethods = false)
class PostgresTestConfig {
    @Bean
    @ServiceConnection
    fun postgres(): PostgreSQLContainer = PostgreSQLContainer("postgres:16")
}
