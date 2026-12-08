package com.agendafacil.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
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
 * Teste de integração de concorrência (RN05): várias requisições HTTP simultâneas tentam cancelar
 * o mesmo agendamento. Exatamente uma deve ser aceita; as demais encontram o agendamento já
 * cancelado e recebem 409.
 */
@HttpIntegrationTest
class ConcurrentCancellationIT {

    private static final int CONCURRENT_CLIENTS = 20;
    private static final LocalDateTime TEN = LocalDateTime.of(2027, 3, 10, 10, 0);

    @LocalServerPort
    private int port;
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

    /** Repetido porque condições de corrida são não determinísticas: uma execução isolada pode não expor o problema. */
    @RepeatedTest(10)
    void onlyOneOfManySimultaneousCancellationsOfTheSameAppointmentSucceeds() throws Exception {
        ApiClient api = new ApiClient(port);
        CountDownLatch startSignal = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();

        try (ExecutorService pool = Executors.newFixedThreadPool(CONCURRENT_CLIENTS)) {
            for (int i = 0; i < CONCURRENT_CLIENTS; i++) {
                results.add(pool.submit(() -> {
                    startSignal.await();
                    return api.patch("/appointments/" + appointmentId + "/cancel").status();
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
                .containsExactlyInAnyOrderEntriesOf(Map.of(200, 1L, 409, (long) CONCURRENT_CLIENTS - 1));
        assertThat(db.findAppointment(appointmentId))
                .containsEntry("status", "CANCELLED")
                .extractingByKey("cancelled_at").isNotNull();
    }
}
