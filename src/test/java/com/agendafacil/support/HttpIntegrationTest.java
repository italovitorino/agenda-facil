package com.agendafacil.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/**
 * Aplicação completa escutando em porta HTTP aleatória, com PostgreSQL real (Testcontainers).
 * Usado pelos cenários BDD e pelo teste de concorrência, que exercitam a API como um cliente externo.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestInfrastructureConfig.class)
public @interface HttpIntegrationTest {
}
