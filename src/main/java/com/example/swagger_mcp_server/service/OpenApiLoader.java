package com.example.swagger_mcp_server.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

// OpenAPI 문서 가져오는 역할
@Service
public class OpenApiLoader {

    private final HttpClient httpClient;   // HTTP 요청을 보내는 클라이언트
    private final String openApiUrl;

    public OpenApiLoader(
            @Value("${swagger.openapi.url}") String openApiUrl
    ) {
        this.httpClient = HttpClient.newHttpClient();
        this.openApiUrl = openApiUrl;
    }

    public String load() {
        HttpRequest request = buildRequest();

        try {
            HttpResponse<String> response = httpClient.send(
                    request,
                    HttpResponse.BodyHandlers.ofString()
            );

            if (response.statusCode() != 200) {
                throw new IllegalStateException(
                        "OpenAPI 문서 조회 실패. HTTP Status: "
                                + response.statusCode()
                );
            }

            return response.body();

        } catch (IOException e) {
            throw new IllegalStateException(
                    "OpenAPI 문서를 가져오지 못했습니다.", e
            );
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "OpenAPI 문서 조회가 중단되었습니다.", e
            );
        }
    }

    private HttpRequest buildRequest() {
        try {
            return HttpRequest.newBuilder()
                    .uri(URI.create(openApiUrl))
                    .header("Accept", "application/json")
                    .GET()
                    .build();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalStateException(
                    "OpenAPI 문서 URL 형식이 올바르지 않습니다: " + openApiUrl, e
            );
        }
    }
}