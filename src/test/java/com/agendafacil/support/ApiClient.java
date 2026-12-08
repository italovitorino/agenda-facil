package com.agendafacil.support;

import java.util.Map;

import com.jayway.jsonpath.JsonPath;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

/**
 * Cliente HTTP real para a API em execução (porta aleatória). Não lança exceção em respostas 4xx/5xx:
 * os testes verificam o status e o corpo como um consumidor da API faria.
 */
public final class ApiClient {

    private final RestClient rest;

    public ApiClient(int port) {
        this.rest = RestClient.builder()
                .baseUrl("http://localhost:" + port)
                .defaultStatusHandler(status -> true, (request, response) -> { })
                .build();
    }

    public Response get(String path) {
        return Response.of(rest.get().uri(path).retrieve().toEntity(String.class));
    }

    public Response post(String path, Map<String, ?> body) {
        return Response.of(rest.post().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(body).retrieve().toEntity(String.class));
    }

    public Response patch(String path) {
        return Response.of(rest.patch().uri(path).retrieve().toEntity(String.class));
    }

    public record Response(int status, String body, HttpHeaders headers) {

        static Response of(ResponseEntity<String> entity) {
            return new Response(entity.getStatusCode().value(), entity.getBody(), entity.getHeaders());
        }

        public <T> T json(String jsonPath) {
            return JsonPath.read(body, jsonPath);
        }
    }
}
