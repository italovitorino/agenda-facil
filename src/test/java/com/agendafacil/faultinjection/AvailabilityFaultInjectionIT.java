package com.agendafacil.faultinjection;

import static com.agendafacil.faultinjection.BookingFaultInjectionIT.expectServiceUnavailable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.agendafacil.appointment.AppointmentRepository;
import com.agendafacil.shared.AgendaProperties;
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

/**
 * Fault Injection em RF05 (verificar disponibilidade): a própria consulta dos horários ocupados
 * fica bloqueada no PostgreSQL por outra transação e excede o tempo-limite da operação.
 */
@ApiIntegrationTest
class AvailabilityFaultInjectionIT {

    /**
     * Válvula de segurança: o lock é liberado após este prazo mesmo que a aplicação não reaja.
     * Sem o timeout da aplicação, a requisição terminaria com 200 após ~10 s e o teste falharia,
     * em vez de ficar pendurado para sempre.
     */
    private static final Duration SAFETY_RELEASE = Duration.ofSeconds(10);

    @MockitoSpyBean
    private AppointmentRepository appointmentRepository;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private DataSource dataSource;
    @Autowired
    private AgendaProperties agenda;

    @BeforeEach
    void setUp() {
        new DatabaseSupport(jdbc).clearAppointments();
    }

    @Test
    @DisplayName("FI-4: tabela de agendamentos bloqueada por outra transação → a consulta real é cortada pelo timeout e a API responde 503 em ~2 s")
    void blockedOccupiedSlotsQueryIsCutByTransactionTimeout() throws Exception {
        Duration timeout = Duration.ofSeconds(agenda.availabilityTimeoutSeconds());

        // Linha de base, sem falha: a consulta responde normalmente (e o primeiro acesso não entra na medição)
        mvc.perform(availability()).andExpect(status().isOk());
        clearInvocations(appointmentRepository);

        // Ponto de injeção: a consulta dos horários ocupados (findConfirmedIntervalsOverlapping).
        // Outra conexão mantém um lock exclusivo na tabela appointments, como faria uma migração ou
        // uma manutenção pesada. A consulta da aplicação fica esperando, sem prazo do lado do banco.
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        Duration elapsed;
        try (ExecutorService blockerThread = Executors.newSingleThreadExecutor()) {
            Future<?> blocker = blockerThread.submit(() -> {
                try (Connection connection = dataSource.getConnection()) {
                    connection.setAutoCommit(false);
                    try (Statement statement = connection.createStatement()) {
                        statement.execute("LOCK TABLE appointments IN ACCESS EXCLUSIVE MODE");
                    }
                    locked.countDown();
                    release.await(SAFETY_RELEASE.toMillis(), TimeUnit.MILLISECONDS);
                    connection.rollback();
                }
                return null;
            });
            assertThat(locked.await(5, TimeUnit.SECONDS)).as("lock obtido pela outra transação").isTrue();

            long startedAt = System.nanoTime();
            try {
                expectServiceUnavailable(mvc.perform(availability()));
                elapsed = Duration.ofNanos(System.nanoTime() - startedAt);
            } finally {
                release.countDown();   // remove a falha: libera a tabela
                blocker.get();
            }
        }
        System.out.printf("[FI-4] tabela bloqueada por outra transação | timeout configurado: %d s | resposta 503 recebida em %d ms%n",
                timeout.toSeconds(), elapsed.toMillis());

        // A espera aconteceu na consulta da aplicação, e não em outro ponto
        verify(appointmentRepository).findConfirmedIntervalsOverlapping(any(), any());
        assertThat(elapsed)
                .as("a consulta bloqueada foi cancelada perto do tempo-limite, sem deixar o cliente esperando o lock")
                .isBetween(timeout.minusMillis(500), timeout.plusMillis(1500));

        // Recuperação: liberada a tabela, a mesma consulta volta a responder normalmente
        mvc.perform(availability()).andExpect(status().isOk());
    }

    private static MockHttpServletRequestBuilder availability() {
        return get("/appointments/availability").param("serviceId", "2").param("date", "2027-03-10");
    }
}
