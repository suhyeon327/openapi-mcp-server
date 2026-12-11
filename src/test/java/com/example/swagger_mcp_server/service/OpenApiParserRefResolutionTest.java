package com.example.swagger_mcp_server.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * OpenApiParser 의 $ref 해석 경계 조건 테스트.
 * Spring 컨텍스트 없이 OpenApiParser 만 직접 생성해 독립적으로 실행한다.
 */
@DisplayName("OpenApiParser $ref 해석 경계 조건")
class OpenApiParserRefResolutionTest {

    private static final String SCHEMA_POINTER = "/content/application~1json/schema";

    private JsonMapper jsonMapper;
    private OpenApiParser parser;

    @BeforeEach
    void setUp() {
        jsonMapper = JsonMapper.builder().build();
        parser = new OpenApiParser(jsonMapper);
    }

    @Nested
    @DisplayName("중첩 DTO")
    class NestedDto {

        @Test
        @DisplayName("3단계 중첩 DTO(Order → Customer → Address)를 끝까지 펼친다")
        void resolvesDeeplyNestedDto() {
            String schemas = """
                    {
                      "Order":    { "type": "object", "properties": {
                                    "id": { "type": "integer" },
                                    "customer": { "$ref": "#/components/schemas/Customer" } } },
                      "Customer": { "type": "object", "properties": {
                                    "name": { "type": "string" },
                                    "address": { "$ref": "#/components/schemas/Address" } } },
                      "Address":  { "type": "object", "properties": {
                                    "city": { "type": "string" } } }
                    }
                    """;

            JsonNode schema = requestSchema(schemas, ref("Order"));

            assertThat(schema.at("/properties/id/type").asString()).isEqualTo("integer");
            assertThat(schema.at("/properties/customer/properties/name/type").asString())
                    .isEqualTo("string");
            assertThat(schema.at("/properties/customer/properties/address/properties/city/type").asString())
                    .isEqualTo("string");
            assertThat(schema.findValues("$ref")).isEmpty();
        }

        @Test
        @DisplayName("같은 DTO를 형제 필드에서 여러 번 참조해도 순환으로 오인하지 않고 모두 펼친다")
        void resolvesSameDtoReferencedBySiblings() {
            String schemas = """
                    {
                      "Order":   { "type": "object", "properties": {
                                   "shippingAddress": { "$ref": "#/components/schemas/Address" },
                                   "billingAddress":  { "$ref": "#/components/schemas/Address" } } },
                      "Address": { "type": "object", "properties": {
                                   "city": { "type": "string" } } }
                    }
                    """;

            JsonNode schema = requestSchema(schemas, ref("Order"));

            assertThat(schema.at("/properties/shippingAddress/properties/city/type").asString())
                    .isEqualTo("string");
            assertThat(schema.at("/properties/billingAddress/properties/city/type").asString())
                    .isEqualTo("string");
            assertThat(schema.findValues("$ref")).isEmpty();
        }

        @Test
        @DisplayName("참조가 다른 참조를 가리키는 체인(A → B → C)을 최종 대상까지 따라간다")
        void followsReferenceChain() {
            String schemas = """
                    {
                      "A": { "$ref": "#/components/schemas/B" },
                      "B": { "$ref": "#/components/schemas/C" },
                      "C": { "type": "object", "properties": { "value": { "type": "string" } } }
                    }
                    """;

            JsonNode schema = requestSchema(schemas, ref("A"));

            assertThat(schema.at("/properties/value/type").asString()).isEqualTo("string");
            assertThat(schema.findValues("$ref")).isEmpty();
        }
    }

    @Nested
    @DisplayName("배열 내부 참조")
    class ArrayReference {

        @Test
        @DisplayName("배열 items 의 DTO 참조를 펼친다 (List<OrderItem>)")
        void resolvesArrayItemsRef() {
            String schemas = """
                    {
                      "Order":     { "type": "object", "properties": {
                                     "items": { "type": "array",
                                                "items": { "$ref": "#/components/schemas/OrderItem" } } } },
                      "OrderItem": { "type": "object", "properties": {
                                     "quantity": { "type": "integer" } } }
                    }
                    """;

            JsonNode schema = requestSchema(schemas, ref("Order"));

            assertThat(schema.at("/properties/items/type").asString()).isEqualTo("array");
            assertThat(schema.at("/properties/items/items/properties/quantity/type").asString())
                    .isEqualTo("integer");
            assertThat(schema.findValues("$ref")).isEmpty();
        }

        @Test
        @DisplayName("2차원 배열(List<List<Tag>>)의 가장 안쪽 참조까지 펼친다")
        void resolvesNestedArrayItemsRef() {
            String schemas = """
                    {
                      "Tag": { "type": "object", "properties": { "name": { "type": "string" } } }
                    }
                    """;
            String body = """
                    { "type": "array",
                      "items": { "type": "array",
                                 "items": { "$ref": "#/components/schemas/Tag" } } }
                    """;

            JsonNode schema = requestSchema(schemas, body);

            assertThat(schema.at("/items/items/properties/name/type").asString()).isEqualTo("string");
            assertThat(schema.findValues("$ref")).isEmpty();
        }

        @Test
        @DisplayName("allOf / oneOf 처럼 JSON 배열 원소로 들어있는 참조를 펼친다")
        void resolvesRefsInsideCompositionArrays() {
            String schemas = """
                    {
                      "Base":  { "type": "object", "properties": { "id":   { "type": "integer" } } },
                      "Cat":   { "type": "object", "properties": { "meow": { "type": "boolean" } } },
                      "Dog":   { "type": "object", "properties": { "bark": { "type": "boolean" } } },
                      "Pet":   { "allOf": [
                                   { "$ref": "#/components/schemas/Base" },
                                   { "oneOf": [
                                       { "$ref": "#/components/schemas/Cat" },
                                       { "$ref": "#/components/schemas/Dog" } ] } ] }
                    }
                    """;

            JsonNode schema = requestSchema(schemas, ref("Pet"));

            assertThat(schema.at("/allOf/0/properties/id/type").asString()).isEqualTo("integer");
            assertThat(schema.at("/allOf/1/oneOf/0/properties/meow/type").asString()).isEqualTo("boolean");
            assertThat(schema.at("/allOf/1/oneOf/1/properties/bark/type").asString()).isEqualTo("boolean");
            assertThat(schema.findValues("$ref")).isEmpty();
        }

        @Test
        @DisplayName("응답 스키마가 DTO 배열일 때도 items 참조를 펼친다")
        void resolvesArrayRefInResponse() {
            String spec = """
                    {
                      "openapi": "3.0.1",
                      "paths": { "/users": { "get": { "responses": { "200": {
                        "description": "ok",
                        "content": { "application/json": { "schema": {
                          "type": "array", "items": { "$ref": "#/components/schemas/User" } } } } } } } } },
                      "components": { "schemas": {
                        "User": { "type": "object", "properties": { "email": { "type": "string" } } } } }
                    }
                    """;

            JsonNode responses = jsonMapper.readTree(parser.getResponseSchema(spec, "GET", "/users"));
            JsonNode schema = responses.at("/200" + SCHEMA_POINTER);

            assertThat(schema.at("/items/properties/email/type").asString()).isEqualTo("string");
            assertThat(responses.findValues("$ref")).isEmpty();
        }
    }

    @Nested
    @DisplayName("순환 참조")
    class CircularReference {

        @Test
        @DisplayName("자기 자신을 필드로 참조하는 DTO는 한 번 펼친 뒤 내부 참조를 $ref 로 남긴다")
        void stopsAtDirectSelfReference() {
            String schemas = """
                    {
                      "Category": { "type": "object", "properties": {
                                    "name":   { "type": "string" },
                                    "parent": { "$ref": "#/components/schemas/Category" } } }
                    }
                    """;

            JsonNode schema = resolveWithin(schemas, ref("Category"));

            assertThat(schema.at("/properties/name/type").asString()).isEqualTo("string");
            assertThat(schema.at("/properties/parent/$ref").asString())
                    .isEqualTo("#/components/schemas/Category");
        }

        @Test
        @DisplayName("배열 items 를 통한 자기 참조(트리 구조)에서도 무한 확장하지 않는다")
        void stopsAtSelfReferenceThroughArray() {
            String schemas = """
                    {
                      "Category": { "type": "object", "properties": {
                                    "name":     { "type": "string" },
                                    "children": { "type": "array",
                                                  "items": { "$ref": "#/components/schemas/Category" } } } }
                    }
                    """;

            JsonNode schema = resolveWithin(schemas, ref("Category"));

            assertThat(schema.at("/properties/name/type").asString()).isEqualTo("string");
            assertThat(schema.at("/properties/children/items/$ref").asString())
                    .isEqualTo("#/components/schemas/Category");
        }

        @Test
        @DisplayName("두 DTO의 상호 참조(A ↔ B)는 A → B 까지 펼치고 B 안의 A 는 $ref 로 남긴다")
        void stopsAtMutualReference() {
            String schemas = """
                    {
                      "Member": { "type": "object", "properties": {
                                  "name": { "type": "string" },
                                  "team": { "$ref": "#/components/schemas/Team" } } },
                      "Team":   { "type": "object", "properties": {
                                  "title":  { "type": "string" },
                                  "leader": { "$ref": "#/components/schemas/Member" } } }
                    }
                    """;

            JsonNode schema = resolveWithin(schemas, ref("Member"));

            assertThat(schema.at("/properties/team/properties/title/type").asString()).isEqualTo("string");
            assertThat(schema.at("/properties/team/properties/leader/$ref").asString())
                    .isEqualTo("#/components/schemas/Member");
        }

        @Test
        @DisplayName("3개 이상을 거치는 간접 순환(A → B → C → A)도 종료된다")
        void stopsAtIndirectCycle() {
            String schemas = """
                    {
                      "A": { "type": "object", "properties": { "b": { "$ref": "#/components/schemas/B" } } },
                      "B": { "type": "object", "properties": { "c": { "$ref": "#/components/schemas/C" } } },
                      "C": { "type": "object", "properties": { "a": { "$ref": "#/components/schemas/A" } } }
                    }
                    """;

            JsonNode schema = resolveWithin(schemas, ref("A"));

            assertThat(schema.at("/properties/b/properties/c/properties/a/$ref").asString())
                    .isEqualTo("#/components/schemas/A");
            assertThat(schema.findValues("$ref")).hasSize(1);
        }

        @Test
        @DisplayName("참조만으로 이루어진 순환 체인(A → B → A)도 무한 루프 없이 종료된다")
        void stopsAtPureRefCycle() {
            String schemas = """
                    {
                      "A": { "$ref": "#/components/schemas/B" },
                      "B": { "$ref": "#/components/schemas/A" }
                    }
                    """;

            JsonNode schema = resolveWithin(schemas, ref("A"));

            assertThat(schema.at("/$ref").asString()).isEqualTo("#/components/schemas/A");
        }

        /** 순환 참조 테스트는 무한 재귀 시 StackOverflow 대신 빠르게 실패하도록 시간 제한을 둔다. */
        private JsonNode resolveWithin(String schemas, String body) {
            return assertTimeoutPreemptively(
                    Duration.ofSeconds(3),
                    () -> requestSchema(schemas, body)
            );
        }
    }

    // ---------- helpers ----------

    private static String ref(String schemaName) {
        return "{ \"$ref\": \"#/components/schemas/" + schemaName + "\" }";
    }

    /** POST /test 의 요청 본문 schema 로 body 를 두고, 해석된 schema 노드를 반환한다. */
    private JsonNode requestSchema(String schemas, String body) {
        String spec = """
                {
                  "openapi": "3.0.1",
                  "paths": { "/test": { "post": {
                    "requestBody": { "content": { "application/json": { "schema": %s } } },
                    "responses": { "200": { "description": "ok" } } } } },
                  "components": { "schemas": %s }
                }
                """.formatted(body, schemas);

        String resolved = parser.getRequestSchema(spec, "POST", "/test");
        return jsonMapper.readTree(resolved).at(SCHEMA_POINTER);
    }
}
