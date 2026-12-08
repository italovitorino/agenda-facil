package com.agendafacil.bdd;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import com.agendafacil.support.ApiClient;
import com.agendafacil.support.ApiClient.Response;
import com.agendafacil.support.DatabaseSupport;
import com.agendafacil.support.MutableClock;
import com.agendafacil.support.TestInfrastructureConfig;

import io.cucumber.datatable.DataTable;
import io.cucumber.java.Before;
import io.cucumber.java.pt.Dado;
import io.cucumber.java.pt.E;
import io.cucumber.java.pt.Então;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Passos reutilizados por todas as funcionalidades: controle do "agora", preparação do estado,
 * verificação da resposta HTTP e da persistência. Mantém o estado do cenário (última resposta e
 * agendamento de referência), compartilhado com as demais classes de passos.
 */
public class CommonSteps {

    /** Identificador usado para um serviço que não existe no catálogo (RN02). */
    static final long UNKNOWN_SERVICE_ID = 9_999L;

    private static final DateTimeFormatter BR_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MutableClock clock;

    private ApiClient api;
    private DatabaseSupport db;
    private Response lastResponse;
    private Long referenceAppointmentId;

    @Before
    public void startScenarioFromCleanState() {
        api = new ApiClient(port);
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
        clock.setNow(TestInfrastructureConfig.DEFAULT_NOW);
    }

    // ---------- Dado ----------

    @Dado("que hoje é {string} às {string}")
    public void today(String date, String time) {
        clock.setNow(dateTime(date, time));
    }

    @Dado("que o catálogo possui os serviços:")
    public void catalogContains(DataTable table) {
        Response catalog = api.get("/services");
        assertThat(catalog.status()).isEqualTo(200);
        for (Map<String, String> row : table.asMaps()) {
            List<Integer> durations = catalog.json("$[?(@.name == '" + row.get("serviço") + "')].durationMinutes");
            assertThat(durations).as("duração do serviço %s", row.get("serviço"))
                    .containsExactly(Integer.valueOf(row.get("duração")));
        }
    }

    @Dado("que existe um agendamento ativo de {string} para {string} às {string}")
    public void existingConfirmedAppointment(String service, String date, String time) {
        LocalDateTime start = dateTime(date, time);
        referenceAppointmentId = db.insertConfirmed(db.serviceIdByName(service), start,
                start.plusMinutes(db.serviceDurationByName(service)));
    }

    @Dado("que existe um agendamento cancelado de {string} para {string} às {string}")
    public void existingCancelledAppointment(String service, String date, String time) {
        existingConfirmedAppointment(service, date, time);
        db.cancel(referenceAppointmentId);
    }

    // ---------- Então ----------

    @Então("a resposta deve ter status {int}")
    public void responseStatus(int status) {
        assertThat(lastResponse.status()).as("status HTTP; corpo: %s", lastResponse.body()).isEqualTo(status);
    }

    @Então("a solicitação deve ser rejeitada com status {int}")
    public void rejectedWithStatus(int status) {
        responseStatus(status);
        assertThat(lastResponse.headers().getContentType()).hasToString("application/problem+json");
    }

    @E("a resposta deve conter a mensagem {string}")
    public void responseContainsMessage(String message) {
        assertThat(lastResponse.body()).contains(message);
    }

    @E("deve existir apenas {int} agendamento ativo")
    public void activeAppointments(int expected) {
        assertThat(db.countConfirmed()).isEqualTo(expected);
    }

    @E("nenhum agendamento deve ter sido registrado")
    public void nothingPersisted() {
        assertThat(db.countAppointments()).isZero();
    }

    // ---------- utilitários compartilhados ----------

    long serviceId(String name) {
        List<Integer> ids = api.get("/services").json("$[?(@.name == '" + name + "')].id");
        return ids.isEmpty() ? UNKNOWN_SERVICE_ID : ids.getFirst();
    }

    Response requestAppointment(String service, String client, String contact, String date, String time) {
        lastResponse = api.post("/appointments", Map.of(
                "serviceId", serviceId(service),
                "clientName", client,
                "clientContact", contact,
                "startAt", dateTime(date, time).toString()));
        return lastResponse;
    }

    static LocalDate date(String brDate) {
        return LocalDate.parse(brDate, BR_DATE);
    }

    static LocalDateTime dateTime(String brDate, String time) {
        return date(brDate).atTime(LocalTime.parse(time));
    }

    ApiClient api() {
        return api;
    }

    DatabaseSupport db() {
        return db;
    }

    Response lastResponse() {
        return lastResponse;
    }

    void lastResponse(Response response) {
        this.lastResponse = response;
    }

    Long referenceAppointmentId() {
        return referenceAppointmentId;
    }
}
