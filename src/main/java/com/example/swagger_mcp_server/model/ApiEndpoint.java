package com.example.swagger_mcp_server.model;

import java.util.List;

public record ApiEndpoint(
        String method,
        String path,
        String summary,
        String description,
        List<String> tags
) {
}