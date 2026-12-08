package com.agendafacil.shared;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
public class OpenApiConfig {

    @Bean
    public OpenAPI agendaFacilOpenApi() {
        return new OpenAPI().info(new Info()
                .title("AgendaFácil API")
                .version("1.0.0")
                .description("""
                        API REST para agendamento simplificado de serviços.
                        Trabalho Final de Teste de Software: BDD, Fault Injection e testes de desempenho.
                        Datas e horários no fuso do estabelecimento (America/Sao_Paulo), formato ISO-8601."""));
    }
}
