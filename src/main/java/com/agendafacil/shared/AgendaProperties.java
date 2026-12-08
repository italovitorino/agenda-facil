package com.agendafacil.shared;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * Parâmetros de negócio da agenda: fuso horário do estabelecimento, horário de
 * funcionamento (RC01), granularidade da grade de disponibilidade (RC02) e timeout
 * da consulta de disponibilidade.
 */
@ConfigurationProperties("agenda")
public record AgendaProperties(
        ZoneId zone,
        @DateTimeFormat(pattern = "HH:mm") LocalTime opening,
        @DateTimeFormat(pattern = "HH:mm") LocalTime closing,
        Duration slotStep,
        int availabilityTimeoutSeconds) {

    public AgendaProperties {
        if (!opening.isBefore(closing)) {
            throw new IllegalArgumentException("agenda.opening deve ser anterior a agenda.closing");
        }
        if (slotStep.isZero() || slotStep.isNegative()) {
            throw new IllegalArgumentException("agenda.slot-step deve ser positivo");
        }
    }

    public LocalDateTime openingOn(LocalDate date) {
        return date.atTime(opening);
    }

    public LocalDateTime closingOn(LocalDate date) {
        return date.atTime(closing);
    }

    /** RC01: o atendimento deve começar e terminar dentro do expediente do mesmo dia. */
    public boolean isWithinBusinessHours(LocalDateTime start, LocalDateTime end) {
        LocalDate day = start.toLocalDate();
        return !start.isBefore(openingOn(day)) && !end.isAfter(closingOn(day));
    }
}
