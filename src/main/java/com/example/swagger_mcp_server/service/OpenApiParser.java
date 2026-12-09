package com.example.swagger_mcp_server.service;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

// OpenAPI JSON 파싱
@Service
public class OpenApiParser {

    private static final Set<String> HTTP_METHODS = Set.of(
            "get", "post", "put", "patch", "delete", "options", "head", "trace"
    );

    private final JsonMapper jsonMapper;

    public OpenApiParser(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<ApiEndpoint> parse(String openApiJson) {
        try {
            JsonNode root = jsonMapper.readTree(openApiJson);
            JsonNode paths = root.path("paths");

            List<ApiEndpoint> endpoints = new ArrayList<>();

            // API 경로 순회
            paths.properties().forEach(pathEntry -> {
                String path = pathEntry.getKey();   // 경로 추출
                JsonNode pathItem = pathEntry.getValue();   // 상세 정보 추출

                // HTTP 메서드 순회
                HTTP_METHODS.forEach(method -> {
                    JsonNode operation = pathItem.path(method);

                    if (!operation.isObject()) {
                        return;
                    }

                    List<String> tags = new ArrayList<>();
                    operation.path("tags").forEach(
                            tag -> tags.add(tag.asString())
                    );

                    // 최종 API 정보 생성
                    endpoints.add(new ApiEndpoint(
                            method.toUpperCase(),
                            path,
                            operation.path("summary").asString(""),
                            operation.path("description").asString(""),
                            tags
                    ));
                });
            });

            return endpoints;

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "OpenAPI JSON 파싱에 실패했습니다.", e
            );
        }
    }

    // 상세 조회
    public String getApiDetail(
            String openApiJson,
            String method,
            String path
    ) {
        try {
            JsonNode root = jsonMapper.readTree(openApiJson);

            JsonNode operation = root
                    .path("paths")
                    .path(path)
                    .path(method.toLowerCase());

            if (!operation.isObject()) {
                return "해당 API를 찾을 수 없습니다: "
                        + method.toUpperCase() + " " + path;
            }

            return operation.toPrettyString();

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "API 상세 정보 조회에 실패했습니다.", e
            );
        }
    }

}