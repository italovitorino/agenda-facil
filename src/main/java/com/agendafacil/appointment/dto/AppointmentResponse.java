package com.agendafacil.appointment.dto;

import java.time.LocalDateTime;

import com.agendafacil.appointment.Appointment;
import com.agendafacil.appointment.AppointmentStatus;

public record AppointmentResponse(
        Long id,
        Long serviceId,
        String serviceName,
        String clientName,
        String clientContact,
        LocalDateTime startAt,
        LocalDateTime endAt,
        AppointmentStatus status,
        LocalDateTime createdAt,
        LocalDateTime cancelledAt) {

    public static AppointmentResponse from(Appointment appointment) {
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getService().getId(),
                appointment.getService().getName(),
                appointment.getClientName(),
                appointment.getClientContact(),
                appointment.getStartAt(),
                appointment.getEndAt(),
                appointment.getStatus(),
                appointment.getCreatedAt(),
                appointment.getCancelledAt());
    }
}
