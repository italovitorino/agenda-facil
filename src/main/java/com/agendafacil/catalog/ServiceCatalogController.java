package com.agendafacil.catalog;

import java.util.List;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * RF01: consulta do catálogo de serviços. É uma leitura direta e sem regra de negócio,
 * por isso não há uma camada de serviço intermediária.
 */
@RestController
@RequestMapping("/services")
@Tag(name = "Serviços", description = "RF01 - Catálogo de serviços disponíveis")
public class ServiceCatalogController {

    private final ServiceOfferingRepository repository;

    public ServiceCatalogController(ServiceOfferingRepository repository) {
        this.repository = repository;
    }

    @GetMapping
    @Operation(summary = "Lista os serviços disponíveis (nome, descrição, preço e duração)")
    public List<ServiceOfferingResponse> list() {
        return repository.findAll(Sort.by("id")).stream()
                .map(ServiceOfferingResponse::from)
                .toList();
    }
}
