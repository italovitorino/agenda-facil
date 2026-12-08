package com.agendafacil.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import com.agendafacil.support.ApiClient.Response;

import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;

import org.springframework.beans.factory.annotation.Autowired;

/** Passos da funcionalidade "Realizar agendamento" (RF02). */
public class AgendamentoSteps {

    @Autowired
    private CommonSteps common;

    @Dado("que não há agendamentos para {string}")
    public void noAppointmentsOn(String date) {
        assertThat(common.db().countAppointmentsOn(CommonSteps.date(date)))
                .as("agendamentos em %s", date).isZero();
    }

    @Quando("o cliente {string} solicita o serviço {string} para {string} às {string}")
    public void clientRequests(String client, String service, String date, String time) {
        common.requestAppointment(service, client, "(31) 98888-7777", date, time);
    }

    @Quando("é solicitado o serviço {string} para o cliente {string} com contato {string} em {string} às {string}")
    public void requestWithData(String service, String client, String contact, String date, String time) {
        common.requestAppointment(service, client, contact, date, time);
    }

    @Então("o agendamento deve ser confirmado")
    public void appointmentConfirmed() {
        common.responseStatus(201);
        assertThat(common.lastResponse().<String>json("$.status")).isEqualTo("CONFIRMED");
    }

    @E("o atendimento deve terminar às {string}")
    public void endsAt(String time) {
        assertThat(common.lastResponse().<String>json("$.endAt")).endsWith("T" + time + ":00");
    }

    @E("o agendamento deve estar registrado no sistema")
    public void appointmentPersisted() {
        String location = common.lastResponse().headers().getLocation().getPath();
        Response stored = common.api().get(location);

        assertThat(stored.status()).isEqualTo(200);
        assertThat(stored.<String>json("$.status")).isEqualTo("CONFIRMED");
        assertThat(stored.<String>json("$.startAt")).isEqualTo(common.lastResponse().json("$.startAt"));
        assertThat(common.db().countConfirmed()).isEqualTo(1);
    }
}
