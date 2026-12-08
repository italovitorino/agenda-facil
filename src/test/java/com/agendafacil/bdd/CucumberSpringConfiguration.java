package com.agendafacil.bdd;

import com.agendafacil.support.HttpIntegrationTest;

import io.cucumber.spring.CucumberContextConfiguration;

/**
 * Os cenários exercitam a aplicação completa (porta HTTP aleatória + PostgreSQL em contêiner),
 * como um consumidor externo da API.
 */
@CucumberContextConfiguration
@HttpIntegrationTest
public class CucumberSpringConfiguration {
}
