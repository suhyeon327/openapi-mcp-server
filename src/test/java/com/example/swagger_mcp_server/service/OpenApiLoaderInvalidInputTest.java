package com.example.swagger_mcp_server.service;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OpenApiLoader 에 잘못된 URL 이나 비정상 응답이 들어왔을 때의 예외 처리 테스트.
 * JDK 내장 HttpServer 로 로컬 서버를 띄워 외부 의존 없이 실행한다.
 */
@DisplayName("OpenApiLoader 잘못된 입력 예외 처리")
class OpenApiLoaderInvalidInputTest {

    private HttpServer server;

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest(name = "[{index}] HTTP {0}")
    @ValueSource(ints = {201, 204, 301, 401, 404, 500, 503})
    @DisplayName("200 이 아닌 응답은 상태 코드를 담아 IllegalStateException 을 던진다")
    void nonOkStatus(int status) throws IOException {
        String url = startServer(status, "{}");

        assertThatThrownBy(() -> new OpenApiLoader(url).load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OpenAPI 문서 조회 실패. HTTP Status: " + status);
    }

    @Test
    @DisplayName("200 응답이면 본문을 그대로 반환한다 (빈 본문 포함)")
    void okWithEmptyBody() throws IOException {
        String url = startServer(200, "");

        assertThat(new OpenApiLoader(url).load()).isEmpty();
    }

    @Test
    @DisplayName("연결할 수 없는 서버면 IOException 을 원인으로 IllegalStateException 을 던진다")
    void connectionRefused() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }

        assertThatThrownBy(() -> new OpenApiLoader("http://localhost:" + closedPort + "/v3/api-docs").load())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OpenAPI 문서를 가져오지 못했습니다.")
                .hasCauseInstanceOf(IOException.class);
    }

    @ParameterizedTest(name = "[{index}] \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {
            "not a url",                     // 공백 포함
            "localhost:8080/v3/api-docs",    // 스킴 누락
            "ftp://localhost/v3/api-docs"    // 지원하지 않는 스킴
    })
    @DisplayName("URL 형식이 잘못되면 다른 조회 실패와 같은 IllegalStateException 으로 감싼다")
    void malformedUrl(String url) {
        OpenApiLoader loader = new OpenApiLoader(url);

        assertThatThrownBy(loader::load)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("OpenAPI 문서 URL 형식이 올바르지 않습니다: " + url)
                .hasCauseInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("요청 중 인터럽트되면 IllegalStateException 을 던지고 인터럽트 상태를 복구한다")
    void interrupted() throws IOException {
        String url = startServer(200, "{}");
        OpenApiLoader loader = new OpenApiLoader(url);

        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(loader::load)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessage("OpenAPI 문서 조회가 중단되었습니다.");
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted(); // 다른 테스트에 영향이 없도록 인터럽트 상태 해제
        }
    }

    private String startServer(int status, String body) throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/v3/api-docs", exchange -> {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            boolean noBody = bytes.length == 0 || status == 204;
            exchange.sendResponseHeaders(status, noBody ? -1 : bytes.length);
            if (!noBody) {
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
            exchange.close();
        });
        server.start();
        return "http://localhost:" + server.getAddress().getPort() + "/v3/api-docs";
    }
}
