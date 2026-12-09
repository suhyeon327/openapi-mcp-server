package com.example.swagger_mcp_server.tool;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import com.example.swagger_mcp_server.service.OpenApiLoader;
import com.example.swagger_mcp_server.service.OpenApiParser;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.stream.Collectors;

@Component
public class SwaggerTools {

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
    public String listApis() {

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
    }

    // 키워드 기반 API 검색
    @McpTool(
            name = "search_api",
            description = "키워드로 MedFlow의 API를 검색합니다. API 경로, HTTP Method, 요약, 설명, 태그를 검색합니다."
    )
    public String searchApi(
            @McpToolParam(
                    description = "검색할 키워드",
                    required = true
            )
            String keyword
    ) {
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
    }

    // API 전체 상세 명세
    @McpTool(
            name = "get_api_detail",
            description = "HTTP Method와 API 경로를 이용해 MedFlow API의 상세 명세를 조회합니다. 파라미터, 요청 본문, 응답 정보를 반환합니다."
    )
    public String getApiDetail(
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
        String openApiJson = openApiLoader.load();

        return openApiParser.resolveApiDetail(
                openApiJson,
                method,
                path
        );
    }

    // 요청 DTO 및 파라미터
    @McpTool(
            name = "get_request_schema",
            description = "특정 API의 Request Body와 요청 DTO 구조를 조회합니다."
    )
    public String getRequestSchema(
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
        String openApiJson = openApiLoader.load();

        return openApiParser.getRequestSchema(
                openApiJson,
                method,
                path
        );
    }

    // 응답 상태 코드 및 DTO
    @McpTool(
            name = "get_response_schema",
            description = "특정 API의 응답 상태 코드와 Response DTO 구조를 조회합니다."
    )
    public String getResponseSchema(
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
        String openApiJson = openApiLoader.load();

        return openApiParser.getResponseSchema(
                openApiJson,
                method,
                path
        );
    }
}