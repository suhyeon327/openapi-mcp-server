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

}