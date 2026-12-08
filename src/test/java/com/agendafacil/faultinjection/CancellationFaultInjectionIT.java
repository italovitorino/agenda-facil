package com.agendafacil.faultinjection;

import static com.agendafacil.faultinjection.BookingFaultInjectionIT.expectServiceUnavailable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;

import com.agendafacil.appointment.AppointmentRepository;
import com.agendafacil.support.ApiIntegrationTest;
import com.agendafacil.support.DatabaseSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

/** Fault Injection em RF04 (cancelar agendamento): falha parcial dentro da transação. */
@ApiIntegrationTest
class CancellationFaultInjectionIT {

    private static final LocalDateTime TEN = LocalDateTime.of(2027, 3, 10, 10, 0);

    @MockitoSpyBean
    private AppointmentRepository appointmentRepository;
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSupport db;
    private long appointmentId;

    @BeforeEach
    void setUp() {
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
        appointmentId = db.insertConfirmed(2, TEN, TEN.plusHours(1));
    }

    @Test
    @DisplayName("FI-3: falha após o UPDATE de status → 503, rollback: agendamento segue ativo e horário segue ocupado")
    void failureAfterStatusUpdateKeepsAppointmentActive() throws Exception {
        // Ponto de injeção: gravação do cancelamento. O UPDATE real é enviado ao banco
        // e então a operação falha antes do commit.
        doAnswer(invocation -> {
            RealCall.proceed(invocation);
            throw new DataAccessResourceFailureException("FI-3: conexão perdida após o UPDATE, antes do commit");
        }).when(appointmentRepository).saveAndFlush(any());

        expectServiceUnavailable(mvc.perform(patch("/appointments/{id}/cancel", appointmentId)));
        verify(appointmentRepository, times(1)).saveAndFlush(any());

        // Consistência: nenhum cancelamento "pela metade"
        assertThat(db.findAppointment(appointmentId))
                .containsEntry("status", "CONFIRMED")
                .containsEntry("cancelled_at", null);

        reset(appointmentRepository);

        // RN06 só vale para cancelamentos concluídos: o horário continua ocupado
        mvc.perform(post("/appointments").contentType(MediaType.APPLICATION_JSON).content("""
                        {"serviceId": 1, "clientName": "Outro Cliente", "clientContact": "outro@exemplo.com",
                         "startAt": "2027-03-10T10:00:00"}"""))
                .andExpect(status().isConflict());

        // Recuperação: repetir o cancelamento após a falha funciona normalmente
        mvc.perform(patch("/appointments/{id}/cancel", appointmentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
