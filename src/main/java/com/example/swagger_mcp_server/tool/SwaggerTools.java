package com.example.swagger_mcp_server.tool;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import com.example.swagger_mcp_server.service.OpenApiLoader;
import com.example.swagger_mcp_server.service.OpenApiParser;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.stereotype.Component;

import java.util.List;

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
}