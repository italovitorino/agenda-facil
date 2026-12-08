package com.agendafacil.support;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Acesso direto ao banco nos testes: prepara o estado e verifica os efeitos da persistência
 * sem passar pela API (consistência dos dados).
 */
public final class DatabaseSupport {

    private final JdbcTemplate jdbc;

    public DatabaseSupport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void clearAppointments() {
        jdbc.execute("TRUNCATE TABLE appointments RESTART IDENTITY");
    }

    public long insertConfirmed(long serviceId, LocalDateTime start, LocalDateTime end) {
        return jdbc.queryForObject("""
                INSERT INTO appointments (service_id, client_name, client_contact, start_at, end_at, status, created_at)
                VALUES (?, 'Cliente Pré-existente', 'contato@exemplo.com', ?, ?, 'CONFIRMED', ?)
                RETURNING id""", Long.class, serviceId, start, end, TestInfrastructureConfig.DEFAULT_NOW);
    }

    public int countAppointments() {
        return jdbc.queryForObject("SELECT count(*) FROM appointments", Integer.class);
    }

    /** Agendamentos (de qualquer status) que começam no dia informado. */
    public int countAppointmentsOn(LocalDate day) {
        return jdbc.queryForObject("SELECT count(*) FROM appointments WHERE start_at >= ? AND start_at < ?",
                Integer.class, day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    }

    public int countConfirmed() {
        return jdbc.queryForObject("SELECT count(*) FROM appointments WHERE status = 'CONFIRMED'", Integer.class);
    }

    public Map<String, Object> findAppointment(long id) {
        return jdbc.queryForMap("SELECT * FROM appointments WHERE id = ?", id);
    }

    public void cancel(long id) {
        jdbc.update("UPDATE appointments SET status = 'CANCELLED', cancelled_at = ? WHERE id = ?",
                TestInfrastructureConfig.DEFAULT_NOW, id);
    }

    public long serviceIdByName(String name) {
        return jdbc.queryForObject("SELECT id FROM services WHERE name = ?", Long.class, name);
    }

    public int serviceDurationByName(String name) {
        return jdbc.queryForObject("SELECT duration_minutes FROM services WHERE name = ?", Integer.class, name);
    }
}
