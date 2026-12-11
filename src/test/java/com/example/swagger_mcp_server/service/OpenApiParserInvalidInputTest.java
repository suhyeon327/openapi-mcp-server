package com.example.swagger_mcp_server.service;

import com.example.swagger_mcp_server.model.ApiEndpoint;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OpenApiParser 에 잘못된 입력이 들어왔을 때의 예외 처리 테스트.
 * Spring 컨텍스트 없이 OpenApiParser 만 직접 생성해 독립적으로 실행한다.
 */
@DisplayName("OpenApiParser 잘못된 입력 예외 처리")
class OpenApiParserInvalidInputTest {

    private static final String NOT_FOUND = "해당 API를 찾을 수 없습니다";

    /** GET /users (요청 본문 없음), POST /users (요청 본문·응답 있음) 를 가진 정상 명세 */
    private static final String VALID_SPEC = """
            {
              "openapi": "3.0.1",
              "paths": {
                "/users": {
                  "get":  { "summary": "회원 목록", "responses": { "200": { "description": "ok" } } },
                  "post": { "summary": "회원 등록",
                            "requestBody": { "content": { "application/json": {
                                "schema": { "type": "object" } } } },
                            "responses": { "201": { "description": "created" } } }
                }
              }
            }
            """;

    private JsonMapper jsonMapper;
    private OpenApiParser parser;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        parser = new OpenApiParser(jsonMapper);
    }

    @Nested
    @DisplayName("JSON 이 아닌 OpenAPI 문서")
    class MalformedDocument {

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {
                "{ \"paths\": { ",                         // 중간에 끊긴 JSON
                "<html><body>Login required</body></html>", // 인증 페이지 등 HTML 응답
                "{ paths: {} }",                           // 따옴표 없는 키
                "{ \"paths\": {} } trailing"               // JSON 뒤 쓰레기 값
        })
        @DisplayName("parse: IllegalArgumentException 으로 감싸고 원인 예외를 보존한다")
        void parseWrapsMalformedJson(String invalidJson) {
            assertThatThrownBy(() -> parser.parse(invalidJson))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("OpenAPI JSON 파싱에 실패했습니다.")
                    .hasCauseInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("resolveApiDetail: 기능별 메시지로 IllegalArgumentException 을 던진다")
        void resolveApiDetailWrapsMalformedJson() {
            assertThatThrownBy(() -> parser.resolveApiDetail("{ broken", "GET", "/users"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("API 참조 해석에 실패했습니다.")
                    .hasCauseInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("getRequestSchema: 기능별 메시지로 IllegalArgumentException 을 던진다")
        void getRequestSchemaWrapsMalformedJson() {
            assertThatThrownBy(() -> parser.getRequestSchema("{ broken", "POST", "/users"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Request Schema 조회에 실패했습니다.")
                    .hasCauseInstanceOf(Exception.class);
        }

        @Test
        @DisplayName("getResponseSchema: 기능별 메시지로 IllegalArgumentException 을 던진다")
        void getResponseSchemaWrapsMalformedJson() {
            assertThatThrownBy(() -> parser.getResponseSchema("{ broken", "GET", "/users"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("Response Schema 조회에 실패했습니다.")
                    .hasCauseInstanceOf(Exception.class);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n"})
        @DisplayName("null·빈 문서는 빈 목록으로 숨기지 않고 '문서가 비어 있습니다' 예외를 던진다")
        void emptyDocument(String empty) {
            assertThatThrownBy(() -> parser.parse(empty))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(OpenApiParser.EMPTY_DOCUMENT_MESSAGE);
            assertThatThrownBy(() -> parser.resolveApiDetail(empty, "GET", "/users"))
                    .hasMessage(OpenApiParser.EMPTY_DOCUMENT_MESSAGE);
            assertThatThrownBy(() -> parser.getRequestSchema(empty, "POST", "/users"))
                    .hasMessage(OpenApiParser.EMPTY_DOCUMENT_MESSAGE);
            assertThatThrownBy(() -> parser.getResponseSchema(empty, "GET", "/users"))
                    .hasMessage(OpenApiParser.EMPTY_DOCUMENT_MESSAGE);
        }
    }

    @Nested
    @DisplayName("구조가 비정상적인 OpenAPI 문서")
    class AbnormalStructure {

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {
                "{ \"openapi\": \"3.0.1\" }",           // paths 없음
                "{ \"paths\": null }",                  // paths 가 null
                "{ \"paths\": [] }",                    // paths 가 배열
                "{ \"paths\": \"/users\" }",            // paths 가 문자열
                "[]",                                   // 최상위가 배열
                "\"just a string\""                     // 최상위가 문자열
        })
        @DisplayName("paths 가 없거나 객체가 아니면 OpenAPI 문서가 아니므로 예외를 던진다")
        void missingOrInvalidPaths(String spec) {
            assertThatThrownBy(() -> parser.parse(spec))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(OpenApiParser.MISSING_PATHS_MESSAGE);
            assertThatThrownBy(() -> parser.resolveApiDetail(spec, "GET", "/users"))
                    .hasMessage(OpenApiParser.MISSING_PATHS_MESSAGE);
            assertThatThrownBy(() -> parser.getRequestSchema(spec, "POST", "/users"))
                    .hasMessage(OpenApiParser.MISSING_PATHS_MESSAGE);
            assertThatThrownBy(() -> parser.getResponseSchema(spec, "GET", "/users"))
                    .hasMessage(OpenApiParser.MISSING_PATHS_MESSAGE);
        }

        @Test
        @DisplayName("paths 가 빈 객체면 정상 문서로 보고 빈 목록을 반환한다")
        void emptyPathsObject() {
            String spec = "{ \"openapi\": \"3.0.1\", \"paths\": {} }";

            assertThat(parser.parse(spec)).isEmpty();
            assertThat(parser.resolveApiDetail(spec, "GET", "/users")).startsWith(NOT_FOUND);
        }

        @Test
        @DisplayName("operation 이 객체가 아니면 해당 메서드는 건너뛴다")
        void skipsNonObjectOperation() {
            String spec = """
                    { "paths": { "/users": {
                        "get":    "not an object",
                        "put":    null,
                        "delete": [],
                        "post":   { "summary": "회원 등록" } } } }
                    """;

            List<ApiEndpoint> endpoints = parser.parse(spec);

            assertThat(endpoints).extracting(ApiEndpoint::method).containsExactly("POST");
            assertThat(parser.resolveApiDetail(spec, "GET", "/users")).startsWith(NOT_FOUND);
        }

        @Test
        @DisplayName("path item 의 HTTP 메서드가 아닌 키(parameters, summary, x-확장)는 무시한다")
        void ignoresNonHttpMethodKeys() {
            String spec = """
                    { "paths": { "/users": {
                        "summary": "공통 설명",
                        "parameters": [ { "name": "id", "in": "query" } ],
                        "x-internal": { "owner": "team" },
                        "get": { "summary": "회원 목록" } } } }
                    """;

            assertThat(parser.parse(spec))
                    .extracting(ApiEndpoint::method)
                    .containsExactly("GET");
        }

        @Test
        @DisplayName("summary, description, tags 가 없으면 빈 값으로 채운다")
        void fillsDefaultsForMissingFields() {
            String spec = """
                    { "paths": { "/health": { "get": {} } } }
                    """;

            ApiEndpoint endpoint = parser.parse(spec).getFirst();

            assertThat(endpoint.summary()).isEmpty();
            assertThat(endpoint.description()).isEmpty();
            assertThat(endpoint.tags()).isEmpty();
        }
    }

    @Nested
    @DisplayName("잘못된 method / path 입력")
    class InvalidMethodOrPath {

        @Test
        @DisplayName("존재하지 않는 경로는 세 조회 기능 모두 '찾을 수 없습니다' 메시지를 반환한다")
        void unknownPath() {
            assertThat(parser.resolveApiDetail(VALID_SPEC, "GET", "/unknown"))
                    .isEqualTo(NOT_FOUND + ": GET /unknown");
            assertThat(parser.getRequestSchema(VALID_SPEC, "GET", "/unknown"))
                    .isEqualTo(NOT_FOUND + ": GET /unknown");
            assertThat(parser.getResponseSchema(VALID_SPEC, "GET", "/unknown"))
                    .isEqualTo(NOT_FOUND + ": GET /unknown");
        }

        @Test
        @DisplayName("경로는 있지만 정의되지 않은 메서드는 '찾을 수 없습니다' 메시지를 반환한다")
        void undefinedMethodOnExistingPath() {
            assertThat(parser.resolveApiDetail(VALID_SPEC, "DELETE", "/users"))
                    .isEqualTo(NOT_FOUND + ": DELETE /users");
        }

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @ValueSource(strings = {"FETCH", "G E T"})
        @DisplayName("HTTP 메서드가 아닌 값은 '찾을 수 없습니다' 메시지를 반환한다")
        void invalidMethodName(String method) {
            assertThat(parser.resolveApiDetail(VALID_SPEC, method, "/users")).startsWith(NOT_FOUND);
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {"get", "Get", "GET"})
        @DisplayName("메서드 대소문자는 구분하지 않는다")
        void methodIsCaseInsensitive(String method) {
            assertThat(parser.resolveApiDetail(VALID_SPEC, method, "/users")).doesNotStartWith(NOT_FOUND);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @ValueSource(strings = {"/users/", "users", "/USERS", " /users"})
        @DisplayName("경로는 정확히 일치해야 하며 슬래시·대소문자·공백이 다르면 찾지 못한다")
        void pathMustMatchExactly(String path) {
            assertThat(parser.resolveApiDetail(VALID_SPEC, "GET", path)).startsWith(NOT_FOUND);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("method 가 null·공백이면 원인을 알 수 있는 메시지로 예외를 던진다")
        void missingMethod(String method) {
            assertThatThrownBy(() -> parser.resolveApiDetail(VALID_SPEC, method, "/users"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(OpenApiParser.MISSING_METHOD_MESSAGE)
                    .hasNoCause();
            assertThatThrownBy(() -> parser.getRequestSchema(VALID_SPEC, method, "/users"))
                    .hasMessage(OpenApiParser.MISSING_METHOD_MESSAGE);
            assertThatThrownBy(() -> parser.getResponseSchema(VALID_SPEC, method, "/users"))
                    .hasMessage(OpenApiParser.MISSING_METHOD_MESSAGE);
        }

        @ParameterizedTest(name = "[{index}] \"{0}\"")
        @NullAndEmptySource
        @ValueSource(strings = {"   "})
        @DisplayName("path 가 null·공백이면 원인을 알 수 있는 메시지로 예외를 던진다")
        void missingPath(String path) {
            assertThatThrownBy(() -> parser.resolveApiDetail(VALID_SPEC, "GET", path))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(OpenApiParser.MISSING_PATH_MESSAGE)
                    .hasNoCause();
            assertThatThrownBy(() -> parser.getRequestSchema(VALID_SPEC, "POST", path))
                    .hasMessage(OpenApiParser.MISSING_PATH_MESSAGE);
            assertThatThrownBy(() -> parser.getResponseSchema(VALID_SPEC, "GET", path))
                    .hasMessage(OpenApiParser.MISSING_PATH_MESSAGE);
        }

        @Test
        @DisplayName("method·path 검증이 문서 파싱보다 먼저 이뤄진다")
        void validatesInputBeforeDocument() {
            assertThatThrownBy(() -> parser.resolveApiDetail("{ broken", null, "/users"))
                    .hasMessage(OpenApiParser.MISSING_METHOD_MESSAGE);
        }
    }

    @Nested
    @DisplayName("요청 본문 / 응답 정보 누락")
    class MissingRequestOrResponse {

        @Test
        @DisplayName("requestBody 가 없으면 안내 메시지를 반환한다")
        void missingRequestBody() {
            assertThat(parser.getRequestSchema(VALID_SPEC, "GET", "/users"))
                    .isEqualTo("요청 본문이 정의되어 있지 않습니다.");
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {"\"text\"", "null", "[]", "123"})
        @DisplayName("requestBody 가 객체가 아니면 안내 메시지를 반환한다")
        void nonObjectRequestBody(String requestBody) {
            String spec = """
                    { "paths": { "/users": { "post": { "requestBody": %s } } } }
                    """.formatted(requestBody);

            assertThat(parser.getRequestSchema(spec, "POST", "/users"))
                    .isEqualTo("요청 본문이 정의되어 있지 않습니다.");
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {
                "{ \"paths\": { \"/users\": { \"get\": {} } } }",
                "{ \"paths\": { \"/users\": { \"get\": { \"responses\": [] } } } }",
                "{ \"paths\": { \"/users\": { \"get\": { \"responses\": null } } } }"
        })
        @DisplayName("responses 가 없거나 객체가 아니면 안내 메시지를 반환한다")
        void missingOrInvalidResponses(String spec) {
            assertThat(parser.getResponseSchema(spec, "GET", "/users"))
                    .isEqualTo("응답 정보가 정의되어 있지 않습니다.");
        }
    }

    @Nested
    @DisplayName("잘못된 $ref")
    class InvalidRef {

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {
                "#/components/schemas/NotExists",       // 존재하지 않는 스키마
                "#/components/requestBodies/Missing",   // 존재하지 않는 섹션
                "./common.json#/components/schemas/X",  // 외부 파일 참조
                "https://example.com/schemas/X.json",   // URL 참조
                "#",                                    // 문서 루트
                "components/schemas/User"               // '#' 없는 상대 경로
        })
        @DisplayName("해석할 수 없는 $ref 는 예외 없이 원본 그대로 남긴다")
        void keepsUnresolvableRef(String ref) {
            String spec = """
                    { "paths": { "/users": { "post": { "requestBody": { "content": {
                        "application/json": { "schema": { "$ref": "%s" } } } } } } },
                      "components": { "schemas": { "User": { "type": "object" } } } }
                    """.formatted(ref);

            JsonNode schema = requestSchema(spec);

            assertThat(schema.path("$ref").asString()).isEqualTo(ref);
        }

        @ParameterizedTest(name = "[{index}] {0}")
        @ValueSource(strings = {"123", "null", "true", "{ \"nested\": 1 }", "[]"})
        @DisplayName("$ref 값이 문자열이 아니면 일반 필드로 보고 그대로 복사한다")
        void nonStringRefValue(String refValue) {
            String spec = """
                    { "paths": { "/users": { "post": { "requestBody": { "content": {
                        "application/json": { "schema": { "$ref": %s, "type": "object" } } } } } } } }
                    """.formatted(refValue);

            JsonNode schema = requestSchema(spec);

            assertThat(schema.path("$ref")).isEqualTo(jsonMapper.readTree(refValue));
            assertThat(schema.path("type").asString()).isEqualTo("object");
        }

        @Test
        @DisplayName("components 자체가 없어도 예외 없이 $ref 를 남긴다")
        void missingComponents() {
            String spec = """
                    { "paths": { "/users": { "post": { "requestBody": { "content": {
                        "application/json": { "schema": { "$ref": "#/components/schemas/User" } } } } } } } }
                    """;

            assertThatCode(() -> requestSchema(spec)).doesNotThrowAnyException();
            assertThat(requestSchema(spec).path("$ref").asString()).isEqualTo("#/components/schemas/User");
        }

        @Test
        @DisplayName("스키마 이름의 '/', '~' 는 JSON Pointer 이스케이프(~1, ~0)로 참조할 수 있다")
        void resolvesEscapedPointer() {
            String spec = """
                    { "paths": { "/users": { "post": { "requestBody": { "content": {
                        "application/json": { "schema": { "$ref": "#/components/schemas/a~1b~0c" } } } } } } },
                      "components": { "schemas": { "a/b~c": { "type": "string" } } } }
                    """;

            JsonNode schema = requestSchema(spec);

            assertThat(schema.path("type").asString()).isEqualTo("string");
            assertThat(schema.has("$ref")).isFalse();
        }

        private JsonNode requestSchema(String spec) {
            String resolved = parser.getRequestSchema(spec, "POST", "/users");
            return jsonMapper.readTree(resolved).at("/content/application~1json/schema");
        }
    }
}
