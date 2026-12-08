package com.agendafacil.appointment;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Cálculo puro (sem I/O) dos horários livres de um dia (RF05).
 * Percorre a grade de {@code step} entre a abertura e o fechamento e mantém os horários
 * que comportam a duração completa do serviço, estão no futuro e não se sobrepõem a nenhum
 * intervalo ocupado.
 */
final class SlotCalculator {

    private SlotCalculator() {
    }

    static List<TimeInterval> freeSlots(LocalDateTime opening, LocalDateTime closing, Duration step,
                                        Duration serviceDuration, List<TimeInterval> busy, LocalDateTime now) {
        List<TimeInterval> slots = new ArrayList<>();
        for (LocalDateTime start = opening; !start.plus(serviceDuration).isAfter(closing); start = start.plus(step)) {
            TimeInterval candidate = new TimeInterval(start, start.plus(serviceDuration));
            if (start.isAfter(now) && busy.stream().noneMatch(candidate::overlaps)) {
                slots.add(candidate);
            }
        }
        return slots;
    }
}
