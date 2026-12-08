package com.agendafacil.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import com.agendafacil.support.ApiClient;
import com.agendafacil.support.DatabaseSupport;
import com.agendafacil.support.HttpIntegrationTest;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Teste de integração de concorrência (RN04): várias requisições HTTP simultâneas disputam o
 * mesmo horário. Exatamente uma deve ser confirmada e as demais recebem 409, sem gravações duplicadas.
 */
@HttpIntegrationTest
class ConcurrentBookingIT {

    private static final int CONCURRENT_CLIENTS = 20;

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSupport db;

    @BeforeEach
    void setUp() {
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
    }

    /** Repetido porque condições de corrida são não determinísticas: uma execução isolada pode não expor o problema. */
    @RepeatedTest(10)
    void onlyOneOfManySimultaneousRequestsForTheSameSlotIsConfirmed() throws Exception {
        ApiClient api = new ApiClient(port);
        CountDownLatch startSignal = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_CLIENTS)) {
            for (int i = 0; i < CONCURRENT_CLIENTS; i++) {
                String client = "Cliente " + i;
                results.add(pool.submit(() -> {
                    startSignal.await();
                    return api.post("/appointments", Map.of(
                            "serviceId", 2, "clientName", client, "clientContact", "contato" + client,
                            // horários diferentes, mas todos sobrepostos ao intervalo 10:00-11:00
                            "startAt", client.endsWith("0") ? "2027-03-10T10:00:00" : "2027-03-10T10:30:00"))
                            .status();
                }));
            }
            startSignal.countDown();
        }

        Map<Integer, Long> responsesByStatus = new TreeMap<>();
        for (Future<Integer> result : results) {
            responsesByStatus.merge(result.get(), 1L, Long::sum);
        }
        assertThat(responsesByStatus)
                .as("distribuição de status HTTP (status -> quantidade)")
                .containsExactlyInAnyOrderEntriesOf(Map.of(201, 1L, 409, (long) CONCURRENT_CLIENTS - 1));
        assertThat(db.countAppointments()).as("nenhuma gravação parcial ou duplicada").isEqualTo(1);
    }
}
