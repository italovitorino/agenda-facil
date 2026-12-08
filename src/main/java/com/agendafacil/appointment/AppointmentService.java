package com.agendafacil.appointment;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import com.agendafacil.appointment.dto.CreateAppointmentRequest;
import com.agendafacil.catalog.ServiceOffering;
import com.agendafacil.catalog.ServiceOfferingRepository;
import com.agendafacil.shared.AgendaProperties;
import com.agendafacil.shared.BusinessRuleException;
import com.agendafacil.shared.ConflictException;
import com.agendafacil.shared.NotFoundException;

import jakarta.persistence.criteria.Predicate;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Regras de agendamento (RF02), consulta e listagem (RF03) e cancelamento (RF04). */
@Service
public class AppointmentService {

    static final String SLOT_UNAVAILABLE_MESSAGE =
            "O horário solicitado não está disponível: conflita com outro agendamento ativo.";

    /** SQLState do PostgreSQL para violação de exclusion constraint. */
    private static final String EXCLUSION_VIOLATION_SQL_STATE = "23P01";

    private final AppointmentRepository appointments;
    private final ServiceOfferingRepository services;
    private final AgendaProperties agenda;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointments, ServiceOfferingRepository services,
                              AgendaProperties agenda, Clock clock) {
        this.appointments = appointments;
        this.services = services;
        this.agenda = agenda;
        this.clock = clock;
    }

    /**
     * Realiza um agendamento. Todas as validações acontecem antes da gravação, e a gravação
     * ocorre na mesma transação (RN07). Se qualquer etapa falhar, nada é persistido.
     */
    @Transactional
    public Appointment book(CreateAppointmentRequest request) {
        ServiceOffering service = services.findById(request.serviceId())
                .orElseThrow(() -> new BusinessRuleException(
                        "O serviço " + request.serviceId() + " não está cadastrado."));                      // RN02

        LocalDateTime now = now();
        TimeInterval interval = new TimeInterval(request.startAt(),
                request.startAt().plusMinutes(service.getDurationMinutes()));

        if (!interval.start().isAfter(now)) {
            throw new BusinessRuleException("Não é permitido agendar para uma data ou horário passado.");   // RN03
        }
        if (!agenda.isWithinBusinessHours(interval.start(), interval.end())) {
            throw new BusinessRuleException("O atendimento deve começar e terminar dentro do horário de funcionamento ("
                    + agenda.opening() + " às " + agenda.closing() + ").");                                  // RC01
        }
        // A partir daqui, outras reservas para o mesmo dia aguardam o fim desta transação.
        // Assim a verificação de conflito abaixo enxerga o estado já confirmado pelas anteriores.
        appointments.lockScheduleDay(interval.start().toLocalDate().toEpochDay());
        if (appointments.existsConfirmedOverlapping(interval.start(), interval.end())) {
            throw new ConflictException(SLOT_UNAVAILABLE_MESSAGE);                                           // RN04
        }

        Appointment appointment = Appointment.confirm(service, request.clientName().strip(),
                request.clientContact().strip(), interval, now);
        try {
            return appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException ex) {
            // Barreira final: mesmo que algum caminho escape do lock (outro processo gravando direto
            // no banco, por exemplo), a exclusion constraint impede a sobreposição (RN04).
            if (isOverlapViolation(ex)) {
                throw new ConflictException(SLOT_UNAVAILABLE_MESSAGE);
            }
            throw ex;
        }
    }

    /**
     * RF03: agendamentos cadastrados, em ordem de horário, com filtros opcionais por dia e por status.
     * Os cancelados também são listados, porque fazem parte do histórico.
     */
    @Transactional(readOnly = true)
    public List<Appointment> list(LocalDate date, AppointmentStatus status) {
        Specification<Appointment> filters = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (date != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("startAt"), date.atStartOfDay()));
                predicates.add(cb.lessThan(root.get("startAt"), date.plusDays(1).atStartOfDay()));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
        return appointments.findAll(filters, Sort.by("startAt", "id"));
    }

    @Transactional(readOnly = true)
    public Appointment findById(Long id) {
        return appointments.findById(id).orElseThrow(() -> notFound(id));
    }

    /**
     * RN05 + RN06: cancela um agendamento existente e ativo, liberando o horário.
     * A linha fica bloqueada até o commit: entre cancelamentos simultâneos do mesmo agendamento,
     * só o primeiro encontra o status CONFIRMED; os demais recebem 409.
     */
    @Transactional
    public Appointment cancel(Long id) {
        Appointment appointment = appointments.findByIdForUpdate(id).orElseThrow(() -> notFound(id));
        appointment.cancel(now());
        return appointments.saveAndFlush(appointment);
    }

    /** "Agora" no fuso do estabelecimento, com precisão de segundos (a mesma exibida ao consumidor). */
    private LocalDateTime now() {
        return LocalDateTime.now(clock).truncatedTo(ChronoUnit.SECONDS);
    }

    private static NotFoundException notFound(Long id) {
        return new NotFoundException("Agendamento " + id + " não encontrado.");
    }

    private static boolean isOverlapViolation(Throwable ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && EXCLUSION_VIOLATION_SQL_STATE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }
}
