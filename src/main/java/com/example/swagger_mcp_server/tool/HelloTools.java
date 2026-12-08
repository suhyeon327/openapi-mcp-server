package com.example.swagger_mcp_server.tool;

import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Component;

@Component
public class HelloTools {

    @McpTool(
            name = "hello",
            description = "사용자에게 인사 메시지를 반환합니다."
    )
    public String hello(
            @McpToolParam(
                    description = "인사할 사용자의 이름",
                    required = true
            )
            String name
    ) {
        return "안녕하세요, " + name + "! Swagger MCP 서버가 정상적으로 동작하고 있습니다.";
    }
}
