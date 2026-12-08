package com.agendafacil.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import com.agendafacil.support.ApiIntegrationTest;
import com.agendafacil.support.DatabaseSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Teste de integração do contrato HTTP: códigos de status, cabeçalhos, formato ProblemDetail
 * e efeito no banco. Os comportamentos de negócio de ponta a ponta ficam nos cenários BDD.
 */
@ApiIntegrationTest
class AppointmentApiIT {

    private static final String VALID_BODY = """
            {"serviceId": 2, "clientName": "Maria Silva", "clientContact": "(31) 99999-0000",
             "startAt": "2027-03-10T10:00:00"}""";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSupport db;

    @BeforeEach
    void cleanDatabase() {
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
    }

    @Test
    void listsSeededServicesWithPriceAndDuration() throws Exception {
        mvc.perform(get("/services"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(3)))
                .andExpect(jsonPath("$[1].name").value("Corte e barba"))
                .andExpect(jsonPath("$[1].price").value(70.00))
                .andExpect(jsonPath("$[1].durationMinutes").value(60));
    }

    @Test
    void createReturns201WithLocationOfTheNewResource() throws Exception {
        String location = mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON).content(VALID_BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", endsWith("/appointments/1")))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.serviceName").value("Corte e barba"))
                .andExpect(jsonPath("$.endAt").value("2027-03-10T11:00:00"))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clientName").value("Maria Silva"));
        assertThat(db.countConfirmed()).isEqualTo(1);
    }

    @Test
    void missingClientDataReturns400ListingEachInvalidField() throws Exception {
        mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                        {"serviceId": 2, "clientName": " ", "startAt": "2027-03-10T10:00:00"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.errors.clientName").value("O nome do cliente é obrigatório."))
                .andExpect(jsonPath("$.errors.clientContact").value("O contato do cliente é obrigatório."));

        assertThat(db.countAppointments()).isZero();
    }

    @Test
    void malformedDateReturns400() throws Exception {
        mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("2027-03-10T10:00:00", "10/03/2027 10h")))
                .andExpect(status().isBadRequest());
    }

    /** O início é interpretado no fuso do estabelecimento: aceitar um fuso e ignorá-lo deslocaria o atendimento. */
    @ParameterizedTest
    @ValueSource(strings = {"2027-03-10T10:00:00Z", "2027-03-10T10:00:00-03:00"})
    void startAtWithTimeZoneIsRejectedInsteadOfSilentlyShifted(String startAt) throws Exception {
        mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_BODY.replace("2027-03-10T10:00:00", startAt)))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.detail", containsString("sem fuso horário")));

        assertThat(db.countAppointments()).isZero();
    }

    @Test
    void unknownAppointmentReturns404ProblemDetail() throws Exception {
        mvc.perform(get("/appointments/999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.title").value("Recurso não encontrado"))
                .andExpect(jsonPath("$.detail").value("Agendamento 999 não encontrado."));

        mvc.perform(patch("/appointments/999/cancel")).andExpect(status().isNotFound());
    }

    @Test
    void listsAppointmentsOrderedByStartTimeWithOptionalDateAndStatusFilters() throws Exception {
        long afternoon = db.insertConfirmed(2, LocalDateTime.of(2027, 3, 10, 14, 0), LocalDateTime.of(2027, 3, 10, 15, 0));
        long nextDay = db.insertConfirmed(1, LocalDateTime.of(2027, 3, 11, 9, 0), LocalDateTime.of(2027, 3, 11, 9, 30));
        long morning = db.insertConfirmed(1, LocalDateTime.of(2027, 3, 10, 9, 0), LocalDateTime.of(2027, 3, 10, 9, 30));
        db.cancel(morning);

        mvc.perform(get("/appointments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) morning, (int) afternoon, (int) nextDay)));

        mvc.perform(get("/appointments").param("date", "2027-03-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) morning, (int) afternoon)))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"))
                .andExpect(jsonPath("$[1].serviceName").value("Corte e barba"));

        mvc.perform(get("/appointments").param("date", "2027-03-10").param("status", "CONFIRMED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains((int) afternoon)));

        mvc.perform(get("/appointments").param("date", "2027-03-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(get("/appointments").param("status", "PENDENTE"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cancelPersistsStatusAndCancellationTime() throws Exception {
        long id = db.insertConfirmed(2, LocalDateTime.of(2027, 3, 10, 10, 0), LocalDateTime.of(2027, 3, 10, 11, 0));

        mvc.perform(patch("/appointments/{id}/cancel", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertThat(db.findAppointment(id))
                .containsEntry("status", "CANCELLED")
                .extractingByKey("cancelled_at").isNotNull();
    }

    @Test
    void availabilityRequiresServiceAndDateAndRejectsUnknownService() throws Exception {
        mvc.perform(get("/appointments/availability").param("date", "2027-03-10"))
                .andExpect(status().isBadRequest());

        mvc.perform(get("/appointments/availability").param("serviceId", "99").param("date", "2027-03-10"))
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void availabilityListsSlotsForTheRequestedDay() throws Exception {
        mvc.perform(get("/appointments/availability").param("serviceId", "3").param("date", "2027-03-10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.durationMinutes").value(90))
                .andExpect(jsonPath("$.slots", hasSize(18)))        // 08:00 ... 16:30 (90 min até 18:00)
                .andExpect(jsonPath("$.slots[0].start").value("2027-03-10T08:00:00"))
                .andExpect(jsonPath("$.slots[17].end").value("2027-03-10T18:00:00"));
    }

    @Test
    void openApiDocumentIsPublished() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("AgendaFácil API"));
    }
}
