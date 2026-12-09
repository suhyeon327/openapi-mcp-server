package com.example.swagger_mcp_server.service;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import org.springframework.stereotype.Service;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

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
    public String resolveApiDetail(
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

            JsonNode resolved = resolveRefs(
                    operation,
                    root,
                    new HashSet<>()
            );

            return resolved.toPrettyString();

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "API 참조 해석에 실패했습니다.", e
            );
        }
    }

    // Request Schema 조회
    public String getRequestSchema(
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

            JsonNode requestBody = operation.path("requestBody");

            if (!requestBody.isObject()) {
                return "요청 본문이 정의되어 있지 않습니다.";
            }

            JsonNode resolved = resolveRefs(
                    requestBody,
                    root,
                    new HashSet<>()
            );

            return resolved.toPrettyString();

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Request Schema 조회에 실패했습니다.", e
            );
        }
    }

    // Response Schema 조회
    public String getResponseSchema(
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

            JsonNode responses = operation.path("responses");

            if (!responses.isObject()) {
                return "응답 정보가 정의되어 있지 않습니다.";
            }

            JsonNode resolved = resolveRefs(
                    responses,
                    root,
                    new HashSet<>()
            );

            return resolved.toPrettyString();

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Response Schema 조회에 실패했습니다.", e
            );
        }
    }

    private JsonNode resolveRefs(
            JsonNode node,
            JsonNode root,
            Set<String> resolvingRefs
    ) {
        if (node.isObject()) {

            JsonNode refNode = node.get("$ref");

            if (refNode != null && refNode.isTextual()) {
                String ref = refNode.asString();

                if (!ref.startsWith("#/")) {
                    return node;
                }

                // 순환 참조 확인
                if (resolvingRefs.contains(ref)) {
                    return node;
                }

                // 실제 참조 대상 찾기
                JsonNode target = root.at(
                        JsonPointer.compile(ref.substring(1))
                );

                if (target.isMissingNode()) {
                    return node;
                }

                // 현재까지 처리한 참조 경로 기록
                Set<String> nextRefs = new HashSet<>(resolvingRefs);
                nextRefs.add(ref);

                return resolveRefs(target, root, nextRefs);
            }

            ObjectNode result = jsonMapper.createObjectNode();   // 새로운 빈 JSON 객체 생성

            Iterator<Map.Entry<String, JsonNode>> fields =
                    node.properties().iterator();

            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> field = fields.next();

                result.set(
                        field.getKey(),
                        resolveRefs(field.getValue(), root, resolvingRefs)
                );
            }

            return result;
        }

        if (node.isArray()) {
            ArrayNode result = jsonMapper.createArrayNode();

            for (JsonNode item : node) {
                result.add(resolveRefs(item, root, resolvingRefs));
            }

            return result;
        }

        return node;
    }
}