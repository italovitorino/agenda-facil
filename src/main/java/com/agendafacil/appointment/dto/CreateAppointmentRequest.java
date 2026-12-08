package com.agendafacil.appointment.dto;

import java.time.LocalDateTime;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.OptBoolean;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Dados de entrada do agendamento (RF02). RN01: nome e contato do cliente são obrigatórios.
 * A data passada (RN03) é validada no serviço, que usa o {@code Clock} injetado.
 * O início é um horário local do estabelecimento: valores com fuso ({@code Z} ou {@code ±hh:mm}) são rejeitados (400).
 */
public record CreateAppointmentRequest(
        @Schema(example = "2")
        @NotNull(message = "O serviço é obrigatório.")
        Long serviceId,

        @Schema(example = "Maria Silva")
        @NotBlank(message = "O nome do cliente é obrigatório.")
        @Size(max = 100, message = "O nome do cliente deve ter no máximo 100 caracteres.")
        String clientName,

        @Schema(example = "(31) 99999-0000")
        @NotBlank(message = "O contato do cliente é obrigatório.")
        @Size(max = 100, message = "O contato do cliente deve ter no máximo 100 caracteres.")
        String clientContact,

        // Estrito: sem "lenient", o Jackson descartaria um sufixo "Z" e gravaria o horário UTC como se fosse local.
        @Schema(example = "2030-03-11T10:00:00",
                description = "Início do atendimento, no fuso do estabelecimento (ISO-8601 sem fuso horário)")
        @JsonFormat(lenient = OptBoolean.FALSE)
        @NotNull(message = "A data e o horário do agendamento são obrigatórios.")
        LocalDateTime startAt) {
}
