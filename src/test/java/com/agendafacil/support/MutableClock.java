package com.agendafacil.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

/** Relógio controlável pelos testes: permite fixar o "agora" da aplicação (RN03, disponibilidade). */
public class MutableClock extends Clock {

    private final ZoneId zone;
    private volatile Instant instant;

    public MutableClock(LocalDateTime now, ZoneId zone) {
        this.zone = zone;
        this.instant = now.atZone(zone).toInstant();
    }

    public void setNow(LocalDateTime now) {
        this.instant = now.atZone(zone).toInstant();
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId zone) {
        return new MutableClock(LocalDateTime.ofInstant(instant, this.zone), zone);
    }

    @Override
    public Instant instant() {
        return instant;
    }
}
