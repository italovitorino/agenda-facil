package com.agendafacil.appointment.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import com.agendafacil.appointment.TimeInterval;

public record AvailabilityResponse(LocalDate date, Long serviceId, int durationMinutes, List<Slot> slots) {

    public record Slot(LocalDateTime start, LocalDateTime end) {

        public static Slot from(TimeInterval interval) {
            return new Slot(interval.start(), interval.end());
        }
    }
}
