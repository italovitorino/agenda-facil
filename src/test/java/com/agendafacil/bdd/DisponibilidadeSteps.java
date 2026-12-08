package com.agendafacil.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;

import io.cucumber.java.pt.Então;
import io.cucumber.java.pt.Mas;
import io.cucumber.java.pt.Quando;

import org.springframework.beans.factory.annotation.Autowired;

/** Passos da funcionalidade "Verificar disponibilidade de horários" (RF05). */
public class DisponibilidadeSteps {

    @Autowired
    private CommonSteps common;

    @Quando("o cliente consulta a disponibilidade de {string} para {string}")
    public void checkAvailability(String service, String date) {
        common.lastResponse(common.api().get("/appointments/availability?serviceId=" + common.serviceId(service)
                + "&date=" + CommonSteps.date(date)));
        common.responseStatus(200);
    }

    @Então("os horários {string} devem estar disponíveis")
    public void slotsAvailable(String times) {
        assertThat(availableStartTimes()).containsAll(parse(times));
    }

    @Mas("os horários {string} não devem estar disponíveis")
    public void slotsNotAvailable(String times) {
        assertThat(availableStartTimes()).doesNotContainAnyElementsOf(parse(times));
    }

    @Então("o primeiro horário disponível deve ser {string}")
    public void firstAvailable(String time) {
        assertThat(availableStartTimes()).first().isEqualTo(time);
    }

    /** Horários de início livres, no formato HH:mm. */
    private List<String> availableStartTimes() {
        List<String> starts = common.lastResponse().json("$.slots[*].start");
        return starts.stream().map(start -> start.substring(11, 16)).toList();
    }

    private static List<String> parse(String times) {
        return Arrays.stream(times.split(",")).map(String::strip).toList();
    }
}
