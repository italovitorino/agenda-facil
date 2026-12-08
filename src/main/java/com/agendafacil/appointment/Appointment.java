package com.agendafacil.appointment;

import java.time.LocalDateTime;

import com.agendafacil.catalog.ServiceOffering;
import com.agendafacil.shared.ConflictException;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

@Entity
@Table(name = "appointments")
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private ServiceOffering service;

    @Column(name = "client_name", nullable = false, length = 100)
    private String clientName;

    @Column(name = "client_contact", nullable = false, length = 100)
    private String clientContact;

    @Column(name = "start_at", nullable = false)
    private LocalDateTime startAt;

    @Column(name = "end_at", nullable = false)
    private LocalDateTime endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    protected Appointment() {
        // exigido pelo JPA
    }

    private Appointment(ServiceOffering service, String clientName, String clientContact,
                        TimeInterval interval, LocalDateTime createdAt) {
        this.service = service;
        this.clientName = clientName;
        this.clientContact = clientContact;
        this.startAt = interval.start();
        this.endAt = interval.end();
        this.status = AppointmentStatus.CONFIRMED;
        this.createdAt = createdAt;
    }

    /**
     * Cria um agendamento já confirmado. Deve ser chamado somente depois de todas as validações (RN07).
     * O fim é calculado a partir da duração do serviço no momento da reserva.
     */
    public static Appointment confirm(ServiceOffering service, String clientName, String clientContact,
                                      TimeInterval interval, LocalDateTime now) {
        return new Appointment(service, clientName, clientContact, interval, now);
    }

    /** RN05: somente agendamentos ainda não cancelados podem ser cancelados. RN06: o cancelamento libera o horário. */
    public void cancel(LocalDateTime now) {
        if (status == AppointmentStatus.CANCELLED) {
            throw new ConflictException("O agendamento " + id + " já está cancelado.");
        }
        this.status = AppointmentStatus.CANCELLED;
        this.cancelledAt = now;
    }

    public TimeInterval interval() {
        return new TimeInterval(startAt, endAt);
    }

    public Long getId() {
        return id;
    }

    public ServiceOffering getService() {
        return service;
    }

    public String getClientName() {
        return clientName;
    }

    public String getClientContact() {
        return clientContact;
    }

    public LocalDateTime getStartAt() {
        return startAt;
    }

    public LocalDateTime getEndAt() {
        return endAt;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getCancelledAt() {
        return cancelledAt;
    }
}
