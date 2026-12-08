package com.agendafacil.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import com.agendafacil.appointment.dto.CreateAppointmentRequest;
import com.agendafacil.catalog.ServiceOffering;
import com.agendafacil.catalog.ServiceOfferingRepository;
import com.agendafacil.shared.AgendaProperties;
import com.agendafacil.shared.BusinessRuleException;
import com.agendafacil.shared.ConflictException;
import com.agendafacil.shared.NotFoundException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * Teste unitário das regras de negócio do agendamento, isolado de Spring e do banco:
 * os repositórios são simulados com Mockito e o relógio é fixo.
 */
@ExtendWith(MockitoExtension.class)
class AppointmentServiceTest {

    private static final ZoneId ZONE = ZoneId.of("America/Sao_Paulo");
    private static final LocalDateTime NOW = LocalDateTime.of(2027, 3, 8, 7, 0);
    private static final LocalDateTime TEN_AM = LocalDateTime.of(2027, 3, 10, 10, 0);
    private static final ServiceOffering HAIRCUT_AND_BEARD =
            new ServiceOffering(2L, "Corte e barba", "Corte com barba", new BigDecimal("70.00"), 60);

    @Mock
    private AppointmentRepository appointments;
    @Mock
    private ServiceOfferingRepository services;

    private AppointmentService service;

    @BeforeEach
    void setUp() {
        AgendaProperties agenda = new AgendaProperties(ZONE, LocalTime.of(8, 0), LocalTime.of(18, 0),
                Duration.ofMinutes(30), 2);
        Clock clock = Clock.fixed(NOW.atZone(ZONE).toInstant(), ZONE);
        service = new AppointmentService(appointments, services, agenda, clock);
    }

    @Nested
    class Booking {

        @Test
        void confirmsAppointmentWhenAllRulesAreSatisfied() {
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));
            when(appointments.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));

            Appointment booked = service.book(request(2L, TEN_AM));

            assertThat(booked.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
            assertThat(booked.getStartAt()).isEqualTo(TEN_AM);
            assertThat(booked.getEndAt()).as("fim = início + duração do serviço").isEqualTo(TEN_AM.plusMinutes(60));
            assertThat(booked.getCreatedAt()).isEqualTo(NOW);
        }

        @Test
        void locksTheDayBeforeCheckingConflictsAndOnlyThenPersists() {                            // RN04 + RN07
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));

            service.book(request(2L, TEN_AM));

            InOrder order = inOrder(appointments);
            order.verify(appointments).lockScheduleDay(TEN_AM.toLocalDate().toEpochDay());
            order.verify(appointments).existsConfirmedOverlapping(TEN_AM, TEN_AM.plusMinutes(60));
            order.verify(appointments).saveAndFlush(any());
        }

        @Test
        void rejectsUnknownServiceWithoutPersisting() {                                            // RN02
            when(services.findById(99L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.book(request(99L, TEN_AM)))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("não está cadastrado");
            verify(appointments, never()).saveAndFlush(any());
        }

        @Test
        void rejectsStartInThePast() {                                                              // RN03
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));

            assertThatThrownBy(() -> service.book(request(2L, NOW.minusDays(1))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("passado");
            verify(appointments, never()).saveAndFlush(any());
        }

        @Test
        void rejectsStartExactlyNowBecauseItIsNotInTheFuture() {                                   // RN03 (limite)
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));

            assertThatThrownBy(() -> service.book(request(2L, NOW)))
                    .isInstanceOf(BusinessRuleException.class);
        }

        @Test
        void rejectsAppointmentThatWouldEndAfterClosingTime() {                                    // RC01
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));

            assertThatThrownBy(() -> service.book(request(2L, TEN_AM.withHour(17).withMinute(30))))
                    .isInstanceOf(BusinessRuleException.class)
                    .hasMessageContaining("horário de funcionamento");
            verify(appointments, never()).saveAndFlush(any());
        }

        @Test
        void rejectsAppointmentThatOverlapsAnActiveOne() {                                         // RN04
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));
            when(appointments.existsConfirmedOverlapping(TEN_AM, TEN_AM.plusMinutes(60))).thenReturn(true);

            assertThatThrownBy(() -> service.book(request(2L, TEN_AM)))
                    .isInstanceOf(ConflictException.class)
                    .hasMessageContaining("não está disponível");
            verify(appointments, never()).saveAndFlush(any());
        }

        @Test
        void translatesDatabaseExclusionViolationIntoScheduleConflict() {                         // RN04 sob concorrência
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));
            SQLException exclusionViolation = new SQLException("conflicting key value", "23P01");
            when(appointments.saveAndFlush(any()))
                    .thenThrow(new DataIntegrityViolationException("could not execute statement", exclusionViolation));

            assertThatThrownBy(() -> service.book(request(2L, TEN_AM)))
                    .isInstanceOf(ConflictException.class);
        }

        @Test
        void doesNotMaskOtherIntegrityViolations() {
            when(services.findById(2L)).thenReturn(Optional.of(HAIRCUT_AND_BEARD));
            DataIntegrityViolationException fkViolation = new DataIntegrityViolationException(
                    "fk", new SQLException("violates foreign key constraint", "23503"));
            when(appointments.saveAndFlush(any())).thenThrow(fkViolation);

            assertThatThrownBy(() -> service.book(request(2L, TEN_AM))).isSameAs(fkViolation);
        }
    }

    @Nested
    class Cancelling {

        @Test
        void cancelsActiveAppointmentAndRecordsWhen() {                                             // RN05/RN06
            Appointment active = confirmedAppointment();
            when(appointments.findByIdForUpdate(1L)).thenReturn(Optional.of(active));
            when(appointments.saveAndFlush(active)).thenReturn(active);

            Appointment cancelled = service.cancel(1L);

            assertThat(cancelled.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
            assertThat(cancelled.getCancelledAt()).isEqualTo(NOW);
        }

        @Test
        void rejectsCancellingAnAlreadyCancelledAppointment() {                                    // RN05
            Appointment alreadyCancelled = confirmedAppointment();
            alreadyCancelled.cancel(NOW.minusHours(1));
            when(appointments.findByIdForUpdate(1L)).thenReturn(Optional.of(alreadyCancelled));

            assertThatThrownBy(() -> service.cancel(1L)).isInstanceOf(ConflictException.class);
            assertThat(alreadyCancelled.getCancelledAt()).as("data original preservada").isEqualTo(NOW.minusHours(1));
            verify(appointments, never()).saveAndFlush(any());
        }

        @Test
        void rejectsCancellingUnknownAppointment() {                                               // RN05
            when(appointments.findByIdForUpdate(42L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.cancel(42L)).isInstanceOf(NotFoundException.class);
        }
    }

    private static CreateAppointmentRequest request(Long serviceId, LocalDateTime startAt) {
        return new CreateAppointmentRequest(serviceId, "Maria Silva", "(31) 99999-0000", startAt);
    }

    private static Appointment confirmedAppointment() {
        return Appointment.confirm(HAIRCUT_AND_BEARD, "Maria Silva", "(31) 99999-0000",
                new TimeInterval(TEN_AM, TEN_AM.plusMinutes(60)), NOW.minusDays(1));
    }
}
