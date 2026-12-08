package com.agendafacil.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;

import com.agendafacil.support.ApiIntegrationTest;
import com.agendafacil.support.DatabaseSupport;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Teste de integração da persistência: a exclusion constraint do PostgreSQL garante a RN04
 * independentemente da aplicação. É a última barreira quando requisições concorrentes passam
 * juntas pela verificação feita em Java.
 */
@ApiIntegrationTest
class OverlapConstraintIT {

    private static final LocalDateTime TEN = LocalDateTime.of(2027, 3, 10, 10, 0);
    private static final LocalDateTime ELEVEN = TEN.plusHours(1);

    @Autowired
    private JdbcTemplate jdbc;

    private DatabaseSupport db;

    @BeforeEach
    void setUp() {
        db = new DatabaseSupport(jdbc);
        db.clearAppointments();
        db.insertConfirmed(2, TEN, ELEVEN);
    }

    @Test
    void databaseRejectsOverlappingConfirmedAppointments() {
        assertThatThrownBy(() -> db.insertConfirmed(1, TEN.plusMinutes(30), TEN.plusMinutes(60)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("appointments_no_overlap");
        assertThat(db.countConfirmed()).isEqualTo(1);
    }

    @Test
    void databaseAllowsBackToBackAppointments() {
        assertThatCode(() -> {
            db.insertConfirmed(1, TEN.minusMinutes(30), TEN);
            db.insertConfirmed(1, ELEVEN, ELEVEN.plusMinutes(30));
        }).doesNotThrowAnyException();
    }

    @Test
    void cancelledAppointmentsDoNotOccupyTheSlot() {
        jdbc.update("UPDATE appointments SET status = 'CANCELLED', cancelled_at = now()");

        assertThatCode(() -> db.insertConfirmed(2, TEN, ELEVEN)).doesNotThrowAnyException();
    }
}
