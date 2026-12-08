package com.agendafacil.catalog;

import java.math.BigDecimal;

public record ServiceOfferingResponse(Long id, String name, String description, BigDecimal price, int durationMinutes) {

    public static ServiceOfferingResponse from(ServiceOffering service) {
        return new ServiceOfferingResponse(service.getId(), service.getName(), service.getDescription(),
                service.getPrice(), service.getDurationMinutes());
    }
}
