package com.example.swagger_mcp_server.tool;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.swagger_mcp_server.service.OpenApiLoader;
import com.example.swagger_mcp_server.service.OpenApiParser;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.nio.channels.ClosedChannelException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * SwaggerTools 에 잘못된 입력이 들어오거나 조회가 실패했을 때의 결과 테스트.
 * OpenApiLoader 는 Mock 으로 대체하고, OpenApiParser 는 실제 객체를 사용한다.
 */
@DisplayName("SwaggerTools 잘못된 입력 예외 처리")
class SwaggerToolsInvalidInputTest {

    private static final String SPEC = """
            { "paths": { "/users": { "get": { "summary": "회원 목록", "tags": ["member"] } } } }
            """;

    private OpenApiLoader openApiLoader;
    private SwaggerTools swaggerTools;

    @BeforeEach
    void setUp() {
        openApiLoader = mock(OpenApiLoader.class);
        swaggerTools = new SwaggerTools(
                openApiLoader,
                new OpenApiParser(JsonMapper.builder().build())
        );
    }

    @Nested
    @DisplayName("정상 결과")
    class SuccessResult {

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        @DisplayName("search_api: keyword 가 null·공백이면 문서를 불러오지 않고 안내 메시지를 반환한다")
        void searchWithMissingKeyword(String keyword) {
            CallToolResult result = swaggerTools.searchApi(keyword);

            assertSuccess(result, "검색할 키워드를 입력해주세요.");
            verifyNoInteractions(openApiLoader);
        }

        @Test
        @DisplayName("search_api: 정상 keyword 는 그대로 검색한다")
        void searchWithValidKeyword() {
            when(openApiLoader.load()).thenReturn(SPEC);

            CallToolResult result = swaggerTools.searchApi("MEMBER");

            assertThat(result.isError()).isFalse();
            assertThat(text(result)).contains("[GET] /users");
        }

        @Test
        @DisplayName("list_apis: paths 가 빈 객체인 정상 문서는 '등록된 API가 없습니다' 를 반환한다")
        void listWithEmptyPaths() {
            when(openApiLoader.load()).thenReturn("{ \"paths\": {} }");

            assertSuccess(swaggerTools.listApis(), "등록된 API가 없습니다.");
        }
    }

    @Nested
    @DisplayName("오류 결과")
    class ErrorResult {

        @Test
        @DisplayName("list_apis: paths 가 없는 문서는 '등록된 API가 없습니다' 로 숨기지 않고 오류 결과를 반환한다")
        void listWithDocumentWithoutPaths() {
            when(openApiLoader.load()).thenReturn("{ \"openapi\": \"3.0.1\" }");

            assertError(swaggerTools.listApis(), OpenApiParser.MISSING_PATHS_MESSAGE);
        }

        @Test
        @DisplayName("list_apis: 빈 문서는 오류 결과를 반환한다")
        void listWithEmptyDocument() {
            when(openApiLoader.load()).thenReturn("");

            assertError(swaggerTools.listApis(), OpenApiParser.EMPTY_DOCUMENT_MESSAGE);
        }

        @Test
        @DisplayName("원인 예외가 없으면 메시지를 한 번만 담는다 (중복 없음)")
        void noDuplicatedMessage() {
            when(openApiLoader.load()).thenReturn(SPEC);

            assertError(swaggerTools.getApiDetail("   ", "/users"), OpenApiParser.MISSING_METHOD_MESSAGE);
            assertError(swaggerTools.getRequestSchema("GET", "   "), OpenApiParser.MISSING_PATH_MESSAGE);
            assertError(swaggerTools.getResponseSchema("GET", null), OpenApiParser.MISSING_PATH_MESSAGE);
        }

        @Test
        @DisplayName("원인 예외의 메시지가 없으면 'null' 대신 원인 예외 클래스 이름을 붙인다")
        void causeWithoutMessage() {
            when(openApiLoader.load()).thenThrow(new IllegalStateException(
                    "OpenAPI 문서를 가져오지 못했습니다.", new ConnectException()
            ));

            CallToolResult result = swaggerTools.listApis();

            assertError(result, "OpenAPI 문서를 가져오지 못했습니다. (원인: ConnectException)");
            assertThat(text(result)).doesNotContain("null");
        }

        @Test
        @DisplayName("원인 사슬 전체에 메시지가 없으면 가장 안쪽이 아닌 직접 원인의 클래스 이름을 붙인다")
        void causeChainWithoutMessage() {
            ConnectException connectException = new ConnectException();
            connectException.initCause(new ClosedChannelException());
            when(openApiLoader.load()).thenThrow(new IllegalStateException(
                    "OpenAPI 문서를 가져오지 못했습니다.", connectException
            ));

            assertError(swaggerTools.listApis(), "OpenAPI 문서를 가져오지 못했습니다. (원인: ConnectException)");
        }

        @Test
        @DisplayName("직접 원인에 메시지가 없으면 원인 사슬에서 메시지가 있는 첫 원인을 붙인다")
        void firstCauseWithMessage() {
            when(openApiLoader.load()).thenThrow(new IllegalStateException(
                    "OpenAPI 문서를 가져오지 못했습니다.",
                    new RuntimeException((String) null, new IOException("Connection reset"))
            ));

            assertError(swaggerTools.listApis(), "OpenAPI 문서를 가져오지 못했습니다. (원인: Connection reset)");
        }

        @Test
        @DisplayName("원인 예외의 메시지가 여러 줄이면 첫 줄만 한 줄로 붙인다")
        void causeWithMultilineMessage() {
            when(openApiLoader.load()).thenReturn("<html><body>Login required</body></html>");

            CallToolResult result = swaggerTools.listApis();

            assertThat(result.isError()).isTrue();
            assertThat(text(result))
                    .startsWith("OpenAPI JSON 파싱에 실패했습니다. (원인: Unexpected character")
                    .endsWith(")")
                    .doesNotContain("\n", "\r");
        }

        @Test
        @DisplayName("메시지가 없는 예외는 기본 메시지와 예외 클래스 이름을 반환한다")
        void exceptionWithoutMessage() {
            when(openApiLoader.load()).thenThrow(new NullPointerException());

            assertError(
                    swaggerTools.listApis(),
                    SwaggerTools.UNKNOWN_ERROR_MESSAGE + " (NullPointerException)"
            );
        }
    }

    @Nested
    @DisplayName("오류 로그 기록")
    class ErrorLogging {

        private final Logger logger = (Logger) LoggerFactory.getLogger(SwaggerTools.class);
        private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

        @BeforeEach
        void attachAppender() {
            appender.start();
            logger.addAppender(appender);
        }

        @AfterEach
        void detachAppender() {
            logger.detachAppender(appender);
        }

        @Test
        @DisplayName("Tool 실행이 실패하면 Tool 이름과 예외를 ERROR 로그로 남긴다")
        void logsFailure() {
            IllegalStateException failure = new IllegalStateException(
                    "OpenAPI 문서를 가져오지 못했습니다.", new ConnectException()
            );
            when(openApiLoader.load()).thenThrow(failure);

            swaggerTools.getApiDetail("GET", "/users");

            assertThat(appender.list).hasSize(1);
            ILoggingEvent event = appender.list.getFirst();
            assertThat(event.getLevel()).isEqualTo(Level.ERROR);
            assertThat(event.getFormattedMessage()).contains("get_api_detail");
            assertThat(event.getThrowableProxy().getMessage()).isEqualTo(failure.getMessage());
        }

        @Test
        @DisplayName("정상 결과는 오류 로그를 남기지 않는다")
        void doesNotLogSuccess() {
            swaggerTools.searchApi(" ");

            assertThat(appender.list).isEmpty();
        }
    }

    // ---------- helpers ----------

    private static String text(CallToolResult result) {
        assertThat(result.content()).hasSize(1);
        return ((TextContent) result.content().getFirst()).text();
    }

    private static void assertSuccess(CallToolResult result, String expectedText) {
        assertThat(result.isError()).isFalse();
        assertThat(text(result)).isEqualTo(expectedText);
    }

    private static void assertError(CallToolResult result, String expectedText) {
        assertThat(result.isError()).isTrue();
        assertThat(text(result)).isEqualTo(expectedText);
    }
}
