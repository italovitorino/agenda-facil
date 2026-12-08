package com.agendafacil.appointment;

import java.time.LocalDateTime;

/** Intervalo de tempo semiaberto {@code [start, end)}: um atendimento que termina às 10:00 não conflita com outro que começa às 10:00. */
public record TimeInterval(LocalDateTime start, LocalDateTime end) {

    public TimeInterval {
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("O fim do intervalo deve ser posterior ao início");
        }
    }

    /** RN04: há sobreposição quando cada intervalo começa antes de o outro terminar. */
    public boolean overlaps(TimeInterval other) {
        return start.isBefore(other.end) && other.start.isBefore(end);
    }
}
