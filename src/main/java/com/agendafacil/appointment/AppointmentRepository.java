package com.agendafacil.appointment;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AppointmentRepository extends JpaRepository<Appointment, Long>, JpaSpecificationExecutor<Appointment> {

    /**
     * Serializa os agendamentos de um mesmo dia com um advisory lock transacional do PostgreSQL,
     * liberado automaticamente no commit/rollback. Sem ele, inserções simultâneas e conflitantes
     * esperam umas pelas outras na exclusion constraint e o PostgreSQL aborta parte delas por
     * deadlock (SQLState 40P01). Ver docs/regras-de-negocio.md, seção "Concorrência".
     */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(:dayKey)) AS schedule_lock", nativeQuery = true)
    Integer lockScheduleDay(@Param("dayKey") long dayKey);

    /**
     * Busca o agendamento bloqueando a linha até o fim da transação ({@code SELECT ... FOR UPDATE}).
     * Usada no cancelamento (RN05): cancelamentos simultâneos do mesmo agendamento passam a ser
     * serializados, e quem chega depois enxerga o status já gravado por quem chegou antes.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdForUpdate(@Param("id") Long id);

    /** RN04: existe algum agendamento confirmado cujo intervalo se sobrepõe a {@code [start, end)}? */
    @Query("""
            select count(a) > 0 from Appointment a
            where a.status = com.agendafacil.appointment.AppointmentStatus.CONFIRMED
              and a.startAt < :end and a.endAt > :start""")
    boolean existsConfirmedOverlapping(@Param("start") LocalDateTime start, @Param("end") LocalDateTime end);

    /** Intervalos ocupados por agendamentos confirmados dentro de {@code [start, end)}. Projeção leve, sem carregar entidades. */
    @Query("""
            select new com.agendafacil.appointment.TimeInterval(a.startAt, a.endAt) from Appointment a
            where a.status = com.agendafacil.appointment.AppointmentStatus.CONFIRMED
              and a.startAt < :end and a.endAt > :start
            order by a.startAt""")
    List<TimeInterval> findConfirmedIntervalsOverlapping(@Param("start") LocalDateTime start,
                                                         @Param("end") LocalDateTime end);
}
