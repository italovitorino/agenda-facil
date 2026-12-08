package com.agendafacil.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;

import org.springframework.beans.factory.annotation.Autowired;

/** Passos da funcionalidade "Cancelar agendamento" (RF04). */
public class CancelamentoSteps {

    @Autowired
    private CommonSteps common;

    @Quando("o cliente solicita o cancelamento desse agendamento")
    public void cancelReferenceAppointment() {
        cancel(common.referenceAppointmentId());
    }

    @Quando("o cliente solicita o cancelamento do agendamento {long}")
    public void cancel(Long id) {
        common.lastResponse(common.api().patch("/appointments/" + id + "/cancel"));
    }

    @Então("o agendamento deve constar como cancelado")
    public void appointmentCancelled() {
        common.responseStatus(200);
        assertThat(common.lastResponse().<String>json("$.status")).isEqualTo("CANCELLED");
        assertThat(common.db().findAppointment(common.referenceAppointmentId()))
                .containsEntry("status", "CANCELLED")
                .extractingByKey("cancelled_at").isNotNull();
    }

    @E("uma nova solicitação de {string} para {string} às {string} deve ser confirmada")
    public void slotIsFreeAgain(String service, String date, String time) {
        common.requestAppointment(service, "Carlos Dias", "carlos@exemplo.com", date, time);

        common.responseStatus(201);
        assertThat(common.db().countConfirmed()).isEqualTo(1);
        assertThat(common.db().countAppointments()).as("o cancelado continua no histórico").isEqualTo(2);
    }
}
