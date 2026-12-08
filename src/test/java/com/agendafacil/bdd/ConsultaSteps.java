package com.agendafacil.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Quando;

import org.springframework.beans.factory.annotation.Autowired;

/** Passos da funcionalidade "Consultar agendamentos" (RF03). */
public class ConsultaSteps {

    @Autowired
    private CommonSteps common;

    @Quando("o responsável consulta os agendamentos de {string}")
    public void listAppointmentsOn(String date) {
        common.lastResponse(common.api().get("/appointments?date=" + CommonSteps.date(date)));
    }

    @Então("devem ser listados os agendamentos:")
    public void listedAppointments(DataTable expected) {
        common.responseStatus(200);
        List<String> starts = common.lastResponse().json("$[*].startAt");
        List<String> services = common.lastResponse().json("$[*].serviceName");
        List<String> statuses = common.lastResponse().json("$[*].status");

        List<List<String>> listed = IntStream.range(0, starts.size())
                .mapToObj(i -> List.of(starts.get(i).substring(11, 16), services.get(i), statuses.get(i)))
                .toList();
        List<List<String>> wanted = expected.asMaps().stream()
                .map((Map<String, String> row) -> List.of(row.get("horário"), row.get("serviço"), row.get("status")))
                .toList();

        assertThat(listed).as("agendamentos listados, na ordem (horário, serviço, status)").isEqualTo(wanted);
    }
}
