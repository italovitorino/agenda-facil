package com.agendafacil.appointment;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.agendafacil.appointment.dto.AvailabilityResponse;
import com.agendafacil.catalog.ServiceOffering;
import com.agendafacil.catalog.ServiceOfferingRepository;
import com.agendafacil.shared.AgendaProperties;
import com.agendafacil.shared.BusinessRuleException;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** RF05: horários livres de um dia para um serviço, considerando a duração do serviço (RN04) e o expediente (RC01/RC02). */
@Service
public class AvailabilityService {

    private final AppointmentRepository appointments;
    private final ServiceOfferingRepository services;
    private final AgendaProperties agenda;
    private final Clock clock;

    public AvailabilityService(AppointmentRepository appointments, ServiceOfferingRepository services,
                               AgendaProperties agenda, Clock clock) {
        this.appointments = appointments;
        this.services = services;
        this.agenda = agenda;
        this.clock = clock;
    }

    /**
     * O timeout limita quanto tempo o consumidor espera quando o banco está lento:
     * passado o prazo, a transação é abortada e a API responde 503, sem ficar pendurada.
     */
    @Transactional(readOnly = true, timeoutString = "${agenda.availability-timeout-seconds}")
    public AvailabilityResponse findAvailableSlots(Long serviceId, LocalDate date) {
        ServiceOffering service = services.findById(serviceId)
                .orElseThrow(() -> new BusinessRuleException("O serviço " + serviceId + " não está cadastrado."));

        LocalDateTime opening = agenda.openingOn(date);
        LocalDateTime closing = agenda.closingOn(date);
        List<TimeInterval> busy = appointments.findConfirmedIntervalsOverlapping(opening, closing);

        List<TimeInterval> free = SlotCalculator.freeSlots(opening, closing, agenda.slotStep(),
                Duration.ofMinutes(service.getDurationMinutes()), busy, LocalDateTime.now(clock));

        return new AvailabilityResponse(date, service.getId(), service.getDurationMinutes(),
                free.stream().map(AvailabilityResponse.Slot::from).toList());
    }
}
