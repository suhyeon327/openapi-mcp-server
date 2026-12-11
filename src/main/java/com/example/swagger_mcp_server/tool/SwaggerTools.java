package com.example.swagger_mcp_server.tool;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import com.example.swagger_mcp_server.service.OpenApiLoader;
import com.example.swagger_mcp_server.service.OpenApiParser;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Component
public class SwaggerTools {

    static final String UNKNOWN_ERROR_MESSAGE = "MCP Tool 실행 중 오류가 발생했습니다.";

    private static final Logger log = LoggerFactory.getLogger(SwaggerTools.class);

    private final OpenApiLoader openApiLoader;
    private final OpenApiParser openApiParser;

    public SwaggerTools(
            OpenApiLoader openApiLoader,
            OpenApiParser openApiParser
    ) {
        this.openApiLoader = openApiLoader;
        this.openApiParser = openApiParser;
    }

    // 전체 API 목록
    @McpTool(
            name = "list_apis",
            description = "MedFlow의 OpenAPI 문서에서 전체 API 목록을 조회합니다."
    )
    public CallToolResult listApis() {
        return execute("list_apis", () -> {
            String openApiJson = openApiLoader.load();

            List<ApiEndpoint> endpoints =
                    openApiParser.parse(openApiJson);

            if (endpoints.isEmpty()) {
                return "등록된 API가 없습니다.";
            }

            StringBuilder result = new StringBuilder();

            for (ApiEndpoint endpoint : endpoints) {
                result.append("[").append(endpoint.method()).append("] ")
                        .append(endpoint.path()).append("\n")
                        .append("Summary: ").append(endpoint.summary()).append("\n")
                        .append("Description: ").append(endpoint.description()).append("\n")
                        .append("Tags: ").append(endpoint.tags()).append("\n\n");
            }

            return result.toString();
        });
    }

    // 키워드 기반 API 검색
    @McpTool(
            name = "search_api",
            description = "키워드로 MedFlow의 API를 검색합니다. API 경로, HTTP Method, 요약, 설명, 태그를 검색합니다."
    )
    public CallToolResult searchApi(
            @McpToolParam(
                    description = "검색할 키워드",
                    required = true
            )
            String keyword
    ) {
        return execute("search_api", () -> {
            if (keyword == null || keyword.isBlank()) {
                return "검색할 키워드를 입력해주세요.";
            }

            String openApiJson = openApiLoader.load();

            List<ApiEndpoint> endpoints =
                    openApiParser.parse(openApiJson);

            String searchKeyword = keyword.toLowerCase();

            List<ApiEndpoint> matchedEndpoints = endpoints.stream()
                    .filter(endpoint ->
                            endpoint.path().toLowerCase().contains(searchKeyword)
                                    || endpoint.method().toLowerCase().contains(searchKeyword)
                                    || endpoint.summary().toLowerCase().contains(searchKeyword)
                                    || endpoint.description().toLowerCase().contains(searchKeyword)
                                    || endpoint.tags().stream()
                                    .anyMatch(tag -> tag.toLowerCase().contains(searchKeyword))
                    )
                    .toList();

            if (matchedEndpoints.isEmpty()) {
                return "'" + keyword + "'에 해당하는 API를 찾을 수 없습니다.";
            }

            return matchedEndpoints.stream()
                    .map(endpoint ->
                            "[" + endpoint.method() + "] " + endpoint.path()
                                    + "\nSummary: " + endpoint.summary()
                                    + "\nTags: " + endpoint.tags()
                    )
                    .collect(Collectors.joining("\n\n"));
        });
    }

    // API 전체 상세 명세
    @McpTool(
            name = "get_api_detail",
            description = "HTTP Method와 API 경로를 이용해 MedFlow API의 상세 명세를 조회합니다. 파라미터, 요청 본문, 응답 정보를 반환합니다."
    )
    public CallToolResult getApiDetail(
            @McpToolParam(
                    description = "HTTP Method (GET, POST, PUT, PATCH, DELETE 등)",
                    required = true
            )
            String method,

            @McpToolParam(
                    description = "조회할 API 경로 (예: /api/members)",
                    required = true
            )
            String path
    ) {
        return execute("get_api_detail", () -> {
            String openApiJson = openApiLoader.load();

            return openApiParser.resolveApiDetail(
                    openApiJson,
                    method,
                    path
            );
        });
    }

    // 요청 DTO 및 파라미터
    @McpTool(
            name = "get_request_schema",
            description = "특정 API의 Request Body와 요청 DTO 구조를 조회합니다."
    )
    public CallToolResult getRequestSchema(
            @McpToolParam(
                    description = "HTTP Method (GET, POST, PUT, PATCH, DELETE 등)",
                    required = true
            )
            String method,

            @McpToolParam(
                    description = "조회할 API 경로",
                    required = true
            )
            String path
    ) {
        return execute("get_request_schema", () -> {
            String openApiJson = openApiLoader.load();

            return openApiParser.getRequestSchema(
                    openApiJson,
                    method,
                    path
            );
        });
    }

    // 응답 상태 코드 및 DTO
    @McpTool(
            name = "get_response_schema",
            description = "특정 API의 응답 상태 코드와 Response DTO 구조를 조회합니다."
    )
    public CallToolResult getResponseSchema(
            @McpToolParam(
                    description = "HTTP Method (GET, POST, PUT, PATCH, DELETE 등)",
                    required = true
            )
            String method,

            @McpToolParam(
                    description = "조회할 API 경로",
                    required = true
            )
            String path
    ) {
        return execute("get_response_schema", () -> {
            String openApiJson = openApiLoader.load();

            return openApiParser.getResponseSchema(
                    openApiJson,
                    method,
                    path
            );
        });
    }

    // Tool 실행 결과를 직접 만들어 Spring AI 의 오류 텍스트 조합(메시지 + 최상위 원인 메시지)을 거치지 않게 한다
    private CallToolResult execute(String toolName, Supplier<String> action) {
        try {
            return CallToolResult.builder()
                    .addTextContent(action.get())
                    .build();
        } catch (RuntimeException e) {
            // Spring AI 는 Tool 예외를 로그로 남기지 않으므로 여기서 기록한다
            log.error("MCP Tool 실행 실패: {}", toolName, e);

            return CallToolResult.builder()
                    .isError(true)
                    .addTextContent(toErrorMessage(e))
                    .build();
        }
    }

    // 예외 메시지 한 줄에 원인을 덧붙인다.
    // 원인 사슬에서 메시지가 있는 첫 원인의 첫 줄을 쓰고, 메시지가 하나도 없으면 직접 원인의 클래스 이름을 쓴다
    static String toErrorMessage(Throwable e) {
        Throwable directCause = e.getCause();

        if (directCause == null || directCause == e) {
            return hasText(e.getMessage())
                    ? e.getMessage()
                    : UNKNOWN_ERROR_MESSAGE + " (" + e.getClass().getSimpleName() + ")";
        }

        String message = hasText(e.getMessage()) ? e.getMessage() : UNKNOWN_ERROR_MESSAGE;
        String causeMessage = directCause.getClass().getSimpleName();

        for (Throwable cause = directCause; cause != null; cause = cause.getCause()) {
            if (hasText(cause.getMessage())) {
                causeMessage = cause.getMessage().lines().findFirst().orElse("").strip();
                break;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }

        return message + " (원인: " + causeMessage + ")";
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
