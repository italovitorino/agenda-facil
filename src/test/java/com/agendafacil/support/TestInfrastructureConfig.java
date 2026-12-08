package com.agendafacil.support;

import java.time.LocalDateTime;

import com.agendafacil.shared.AgendaProperties;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Infraestrutura compartilhada pelos testes de integração, BDD e Fault Injection:
 * <ul>
 *   <li>PostgreSQL real em contêiner (mesma imagem do docker-compose), com migrações Flyway aplicadas;</li>
 *   <li>relógio controlável, com "agora" padrão fixo em {@link #DEFAULT_NOW}.</li>
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestInfrastructureConfig {

    /** Segunda-feira, 08/03/2027, 07:00: antes da abertura, de modo que todo o dia 10/03 está no futuro. */
    public static final LocalDateTime DEFAULT_NOW = LocalDateTime.of(2027, 3, 8, 7, 0);

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgresContainer() {
        return new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));
    }

    @Bean
    @Primary
    MutableClock mutableClock(AgendaProperties agenda) {
        return new MutableClock(DEFAULT_NOW, agenda.zone());
    }
}
