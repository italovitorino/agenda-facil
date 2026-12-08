package com.agendafacil.faultinjection;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;

import com.agendafacil.appointment.AppointmentRepository;
import com.agendafacil.shared.GlobalExceptionHandler;
import com.agendafacil.support.ApiIntegrationTest;
import com.agendafacil.support.DatabaseSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * Fault Injection em RF02 (realizar agendamento).
 * <p>
 * O {@link AppointmentRepository} real é envolvido por um spy do Mockito: todo o restante
 * (controller, serviço, transação, PostgreSQL) é real. Apenas o ponto escolhido falha.
 * Após cada teste o spy volta a delegar para a implementação real.
 */
@ApiIntegrationTest
class BookingFaultInjectionIT {

    private static final String BOOKING = """
            {"serviceId": 2, "clientName": "Maria Silva", "clientContact": "(31) 99999-0000",
             "startAt": "2027-03-10T10:00:00"}""";

    @MockitoSpyBean
    private AppointmentRepository appointmentRepository;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSupport db;

    @BeforeEach
    void setUp() {
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
    }

    @Test
    @DisplayName("FI-1: banco falha durante a verificação de conflitos → 503 e nada é gravado (RN07)")
    void failureWhileValidatingAbortsBookingBeforeAnyWrite() throws Exception {
        // Ponto de injeção: consulta de conflitos (etapa de validação, antes da gravação)
        doThrow(new DataAccessResourceFailureException("FI-1: conexão perdida durante a verificação de conflitos"))
                .when(appointmentRepository).existsConfirmedOverlapping(any(), any());

        expectServiceUnavailable(book());

        verify(appointmentRepository, never()).saveAndFlush(any());
        assertThat(db.countAppointments()).as("nenhum agendamento confirmado sem validação completa").isZero();
    }

    @Test
    @DisplayName("FI-2: falha após o INSERT e antes do commit → 503, rollback e horário continua livre")
    void failureAfterInsertIsRolledBackAndSlotRemainsBookable() throws Exception {
        // Ponto de injeção: persistência. O INSERT real é executado (dentro da transação)
        // e, em seguida, simula-se a perda de conexão antes do commit.
        doAnswer(invocation -> {
            RealCall.proceed(invocation);
            throw new CannotGetJdbcConnectionException("FI-2: conexão perdida antes do commit",
                    new SQLException("connection refused", "08001"));
        }).when(appointmentRepository).saveAndFlush(any());

        expectServiceUnavailable(book());

        assertThat(db.countAppointments()).as("o INSERT foi desfeito pelo rollback").isZero();

        // Recuperação: sem a falha, o mesmo horário é aceito (não ficou "vaga fantasma" nem lock preso)
        reset(appointmentRepository);
        book().andExpect(status().isCreated())
                // Prova de que o INSERT chegou a ser executado na tentativa com falha: sequências do
                // PostgreSQL não retrocedem no rollback, então o id 1 foi consumido e descartado.
                .andExpect(header().string("Location", endsWith("/appointments/2")));
        assertThat(db.countConfirmed()).isEqualTo(1);
    }

    private ResultActions book() throws Exception {
        return mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON).content(BOOKING));
    }

    /** Resposta esperada diante de falha de infraestrutura: 503, mensagem genérica, sem vazar detalhes internos. */
    static void expectServiceUnavailable(ResultActions result) throws Exception {
        result.andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value(GlobalExceptionHandler.UNAVAILABLE_MESSAGE))
                .andExpect(content().string(not(containsString("FI-"))))
                .andExpect(content().string(not(containsString("Exception"))))
                .andExpect(content().string(not(containsString("SQL"))));
    }
}
