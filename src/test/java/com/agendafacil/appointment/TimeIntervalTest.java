package com.agendafacil.appointment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDateTime;
import java.time.LocalTime;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Teste unitário da regra de sobreposição (RN04) com análise de valor-limite. */
class TimeIntervalTest {

    private static final TimeInterval EXISTING = interval("10:00", "11:00");

    @ParameterizedTest(name = "[{0}, {1}) sobrepõe [10:00, 11:00)? {2}")
    @CsvSource({
            "09:00, 10:00, false",  // termina exatamente quando o existente começa
            "09:30, 10:01, true",   // invade 1 minuto do início
            "10:00, 11:00, true",   // idêntico
            "10:15, 10:45, true",   // contido
            "09:00, 12:00, true",   // contém o existente
            "10:59, 11:59, true",   // começa 1 minuto antes do fim
            "11:00, 12:00, false"   // começa exatamente quando o existente termina
    })
    void detectsOverlapUsingHalfOpenIntervals(String start, String end, boolean expected) {
        TimeInterval candidate = interval(start, end);

        assertThat(candidate.overlaps(EXISTING)).isEqualTo(expected);
        assertThat(EXISTING.overlaps(candidate)).as("a relação é simétrica").isEqualTo(expected);
    }

    @Test
    void rejectsIntervalThatDoesNotEndAfterItStarts() {
        assertThatThrownBy(() -> interval("10:00", "10:00")).isInstanceOf(IllegalArgumentException.class);
    }

    private static TimeInterval interval(String start, String end) {
        LocalDateTime day = LocalDateTime.of(2027, 3, 10, 0, 0);
        return new TimeInterval(day.with(LocalTime.parse(start)), day.with(LocalTime.parse(end)));
    }
}
