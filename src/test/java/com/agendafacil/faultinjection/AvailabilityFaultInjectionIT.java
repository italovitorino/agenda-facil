package com.agendafacil.faultinjection;

import static com.agendafacil.faultinjection.BookingFaultInjectionIT.expectServiceUnavailable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import com.agendafacil.appointment.AppointmentRepository;
import com.agendafacil.support.ApiIntegrationTest;
import com.agendafacil.support.DatabaseSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Fault Injection em RF05 (verificar disponibilidade): banco lento além do tempo-limite. */
@ApiIntegrationTest
class AvailabilityFaultInjectionIT {

    /** Latência real injetada no PostgreSQL, acima do timeout de 2 s da consulta de disponibilidade. */
    private static final int INJECTED_DB_LATENCY_SECONDS = 5;

    @MockitoSpyBean
    private AppointmentRepository appointmentRepository;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void setUp() {
        new DatabaseSupport(jdbc).clearAppointments();
    }

    @Test
    @DisplayName("FI-4: banco lento (5 s) na consulta de disponibilidade → 503 em ~2 s, sem deixar o cliente pendurado")
    void slowDatabaseIsCutByTransactionTimeout() throws Exception {
        // Ponto de injeção: consulta dos horários ocupados. Antes da consulta real, a mesma
        // transação executa pg_sleep no PostgreSQL, simulando um banco sobrecarregado.
        doAnswer(invocation -> {
            jdbc.execute("SELECT pg_sleep(" + INJECTED_DB_LATENCY_SECONDS + ")");
            return RealCall.proceed(invocation);
        }).when(appointmentRepository).findConfirmedIntervalsOverlapping(any(), any());

        long startedAt = System.nanoTime();
        expectServiceUnavailable(mvc.perform(availability()));
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
        System.out.printf("[FI-4] latência injetada: %d s | resposta 503 recebida em %d ms%n",
                INJECTED_DB_LATENCY_SECONDS, elapsed.toMillis());

        assertThat(elapsed)
                .as("a consulta lenta foi cancelada pelo timeout, e não aguardada até o fim")
                .isLessThan(Duration.ofSeconds(INJECTED_DB_LATENCY_SECONDS));

        // Recuperação: removida a lentidão, a mesma consulta volta a responder normalmente
        reset(appointmentRepository);
        mvc.perform(availability()).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder availability() {
        return get("/appointments/availability").param("serviceId", "2").param("date", "2027-03-10");
    }
}
