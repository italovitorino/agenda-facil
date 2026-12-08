package com.agendafacil.appointment;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Teste unitário do cálculo de horários livres (RF05). */
class SlotCalculatorTest {

    private static final LocalDate DAY = LocalDate.of(2027, 3, 10);
    private static final LocalDateTime OPENING = DAY.atTime(8, 0);
    private static final LocalDateTime CLOSING = DAY.atTime(18, 0);
    private static final Duration STEP = Duration.ofMinutes(30);
    private static final LocalDateTime BEFORE_OPENING = DAY.minusDays(1).atTime(12, 0);

    @Test
    void emptyAgendaOffersEverySlotThatFitsBeforeClosing() {
        List<TimeInterval> slots = SlotCalculator.freeSlots(OPENING, CLOSING, STEP, Duration.ofMinutes(60),
                List.of(), BEFORE_OPENING);

        assertThat(starts(slots)).hasSize(19)           // 08:00 ... 17:00, de 30 em 30 minutos
                .startsWith(at("08:00"))
                .endsWith(at("17:00"));                  // 17:30 não cabe: terminaria 18:30
        assertThat(slots.getLast().end()).isEqualTo(CLOSING);
    }

    @Test
    void excludesSlotsThatWouldOverlapAnExistingAppointmentConsideringServiceDuration() {
        List<TimeInterval> busy = List.of(new TimeInterval(at("10:00"), at("11:00")));

        List<TimeInterval> slots = SlotCalculator.freeSlots(OPENING, CLOSING, STEP, Duration.ofMinutes(60),
                busy, BEFORE_OPENING);

        assertThat(starts(slots))
                .contains(at("09:00"), at("11:00"))                     // encostados: permitidos
                .doesNotContain(at("09:30"), at("10:00"), at("10:30")); // terminariam ou começariam dentro de 10:00-11:00
    }

    @Test
    void omitsSlotsThatAreNotInTheFuture() {
        LocalDateTime now = at("12:00");

        List<TimeInterval> slots = SlotCalculator.freeSlots(OPENING, CLOSING, STEP, Duration.ofMinutes(30),
                List.of(), now);

        assertThat(starts(slots).getFirst()).isEqualTo(at("12:30"));
    }

    @Test
    void returnsNoSlotsWhenServiceIsLongerThanTheBusinessDay() {
        List<TimeInterval> slots = SlotCalculator.freeSlots(OPENING, CLOSING, STEP, Duration.ofHours(11),
                List.of(), BEFORE_OPENING);

        assertThat(slots).isEmpty();
    }

    private static List<LocalDateTime> starts(List<TimeInterval> slots) {
        return slots.stream().map(TimeInterval::start).toList();
    }

    private static LocalDateTime at(String time) {
        return DAY.atTime(LocalTime.parse(time));
    }
}
