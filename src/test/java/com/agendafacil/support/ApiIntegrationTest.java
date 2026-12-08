package com.agendafacil.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * Contexto Spring completo, com PostgreSQL real (Testcontainers) e MockMvc.
 * Usado pelos testes de integração e de Fault Injection. Uma configuração única
 * permite que o Spring reaproveite o mesmo contexto entre as classes de teste.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestInfrastructureConfig.class)
public @interface ApiIntegrationTest {
}
