package com.agendafacil.shared;

import java.time.Clock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * O "agora" da aplicação vem de um {@link Clock} injetado, e não de {@code LocalDateTime.now()}.
 * Isso torna a regra de datas passadas (RN03) determinística nos testes.
 */
@Configuration(proxyBeanMethods = false)
public class ClockConfig {

    @Bean
    public Clock clock(AgendaProperties properties) {
        return Clock.system(properties.zone());
    }
}
