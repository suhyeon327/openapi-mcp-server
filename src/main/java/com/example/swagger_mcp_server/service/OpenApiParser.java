package com.example.swagger_mcp_server.service;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import org.springframework.stereotype.Service;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonPointer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

// OpenAPI JSON 파싱
@Service
public class OpenApiParser {

    public static final String EMPTY_DOCUMENT_MESSAGE =
            "OpenAPI 문서가 비어 있습니다. OpenAPI 문서 URL 설정을 확인해주세요.";
    public static final String MISSING_PATHS_MESSAGE =
            "OpenAPI 문서에 paths 항목이 없습니다. OpenAPI 문서 URL이 올바른지 확인해주세요.";
    public static final String MISSING_METHOD_MESSAGE = "HTTP Method를 입력해주세요.";
    public static final String MISSING_PATH_MESSAGE = "API 경로를 입력해주세요.";

    private static final Set<String> HTTP_METHODS = Set.of(
            "get", "post", "put", "patch", "delete", "options", "head", "trace"
    );

    private final JsonMapper jsonMapper;

    public OpenApiParser(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public List<ApiEndpoint> parse(String openApiJson) {
        JsonNode root = readDocument(openApiJson, "OpenAPI JSON 파싱에 실패했습니다.");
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
    }

    // 상세 조회
    public String resolveApiDetail(
            String openApiJson,
            String method,
            String path
    ) {
        validateMethodAndPath(method, path);
        JsonNode root = readDocument(openApiJson, "API 참조 해석에 실패했습니다.");

        JsonNode operation = findOperation(root, method, path);

        if (!operation.isObject()) {
            return notFoundMessage(method, path);
        }

        return resolveRefs(operation, root, new HashSet<>()).toPrettyString();
    }

    // Request Schema 조회
    public String getRequestSchema(
            String openApiJson,
            String method,
            String path
    ) {
        validateMethodAndPath(method, path);
        JsonNode root = readDocument(openApiJson, "Request Schema 조회에 실패했습니다.");

        JsonNode operation = findOperation(root, method, path);

        if (!operation.isObject()) {
            return notFoundMessage(method, path);
        }

        JsonNode requestBody = operation.path("requestBody");

        if (!requestBody.isObject()) {
            return "요청 본문이 정의되어 있지 않습니다.";
        }

        return resolveRefs(requestBody, root, new HashSet<>()).toPrettyString();
    }

    // Response Schema 조회
    public String getResponseSchema(
            String openApiJson,
            String method,
            String path
    ) {
        validateMethodAndPath(method, path);
        JsonNode root = readDocument(openApiJson, "Response Schema 조회에 실패했습니다.");

        JsonNode operation = findOperation(root, method, path);

        if (!operation.isObject()) {
            return notFoundMessage(method, path);
        }

        JsonNode responses = operation.path("responses");

        if (!responses.isObject()) {
            return "응답 정보가 정의되어 있지 않습니다.";
        }

        return resolveRefs(responses, root, new HashSet<>()).toPrettyString();
    }

    // 문서를 읽고 OpenAPI 문서로 볼 수 있는지 검증
    private JsonNode readDocument(String openApiJson, String parseFailMessage) {
        if (openApiJson == null || openApiJson.isBlank()) {
            throw new IllegalArgumentException(EMPTY_DOCUMENT_MESSAGE);
        }

        JsonNode root;
        try {
            root = jsonMapper.readTree(openApiJson);
        } catch (JacksonException e) {
            throw new IllegalArgumentException(parseFailMessage, e);
        }

        // paths가 없으면 OpenAPI 문서가 아닌 것을 받은 것으로 봄 (빈 paths 객체는 정상)
        if (!root.path("paths").isObject()) {
            throw new IllegalArgumentException(MISSING_PATHS_MESSAGE);
        }

        return root;
    }

    private static void validateMethodAndPath(String method, String path) {
        if (method == null || method.isBlank()) {
            throw new IllegalArgumentException(MISSING_METHOD_MESSAGE);
        }
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException(MISSING_PATH_MESSAGE);
        }
    }

    private static JsonNode findOperation(JsonNode root, String method, String path) {
        return root
                .path("paths")
                .path(path)
                .path(method.toLowerCase());
    }

    private static String notFoundMessage(String method, String path) {
        return "해당 API를 찾을 수 없습니다: " + method.toUpperCase() + " " + path;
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