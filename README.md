# OpenAPI MCP Server

**OpenAPI 명세를 MCP 도구로 제공하여 Claude Code에서 자연어로 API를 탐색할 수 있도록 지원하는 서버**

OpenAPI JSON 명세를 조회하고 분석하여 API 목록, 검색 상세 정보, Request/Response Schema를 MCP Tool로 제공합니다.

Claude Code와 연동하여 자연어 질문만으로 API 엔드포인트와 DTO 구조를 탐색할 수 있도록 구현했습니다.

## 1. 프로젝트 소개

기존에는 Swagger UI에서 API를 탐색할 때 엔드포인트를 직접 찾고 상세 정보를 열어 Request DTO와 Response DTO 구조를 확인해야 했습니다.

특히 API가 많아질수록 관련 엔드포인트를 찾고 요청/응답 구조를 파악하는 과정이 번거로웠습니다.

이러한 불편을 개선하기 위해 OpenAPI 명세를 조회하고 분석하는 기능을 MCP 도구로 구현했습니다.

Claude Code에서 자연어로 API를 질문하면 MCP 서버가 관련 OpenAPI 정보를 조회하고 Claude Code가 이를 바탕으로 API 구조와 동작을 설명합니다.

### 주요 목표

- 자연어 기반 API 탐색 지원
- API 상세 정보 및 Request/Response Schema 조회
- `$ref` 참조를 해석하여 실제 DTO 구조 확인
- Claude Code와 연동 가능한 MCP 서버 구현

## 2. 주요 기능

| MCP Tool              | 설명                                     |
| --------------------- | -------------------------------------- |
| `list_apis`           | 전체 API 목록 조회                           |
| `search_api`          | 경로, HTTP Method, 설명, 태그 등을 기준으로 API 검색 |
| `get_api_detail`      | 특정 API의 상세 명세 조회                       |
| `get_request_schema`  | Request Body 및 요청 Schema 조회            |
| `get_response_schema` | 응답 상태 코드 및 Response Schema 조회          |

### `$ref` 재귀 해석

OpenAPI 명세에서는 DTO 구조를 `$ref`로 참조하는 경우가 많습니다.

기본 명세에서는 참조 경로만 확인할 수 있어 실제 Request/Response DTO 구조를 파악하려면 별도의 Schema 탐색이 필요합니다.

이를 개선하기 위해 다음 기능을 구현했습니다.

- JSON Pointer를 이용한 참조 대상 탐색
- 중첩된 `$ref` 재귀 해석
- 배열 내부의 참조 구조 처리
- 순환 참조 방지를 위한 방문 참조 추적

## 3. 시스템 아키텍처

```mermaid
flowchart LR
    A[Claude Code] <-->|MCP / STDIO| B[Swagger MCP Server]
    B --> C[OpenApiLoader]
    C -->|HTTP GET| D[MedFlow /v3/api-docs]
    B --> E[OpenApiParser]
    E --> F[JSON Parsing]
    F --> G[API Search / Schema Resolution]
    G --> B
```

### 동작 과정

1. Claude Code가 MCP Client로서 MCP 서버를 실행합니다.
2. MCP 서버는 STDIO 방식으로 Claude Code와 통신합니다.
3. 사용자의 자연어 요청에 따라 적절한 MCP Tool이 호출됩니다.
4. MCP 서버는 OpenAPI 명세를 조회하고 필요한 정보를 추출합니다.
5. 추출된 정보를 Claude Code에 반환합니다.
6. Claude Code는 반환된 명세를 바탕으로 사용자에게 답변합니다.

## 4. 기술 스택

| 구분                | 기술                   |
| ----------------- | -------------------- |
| Language          | Java 21              |
| Framework         | Spring Boot          |
| MCP               | Spring AI MCP Server |
| Build             | Gradle               |
| API Specification | OpenAPI              |
| JSON Parsing      | Jackson              |
| Communication     | MCP over STDIO       |

## 5. 프로젝트 구조

```text
src/main/java/com/example/swagger-mcp-server
├── SwaggerMcpServerApplication.java
├── model
│   └── ApiEndpoint.java
├── service
│   ├── OpenApiLoader.java
│   └── OpenApiParser.java
└── tool
    ├── HelloTools.java
    └── SwaggerTools.java
```

| 구성 요소           | 역할                             |
| --------------- | ------------------------------ |
| `OpenApiLoader` | OpenAPI 명세를 HTTP로 조회           |
| `OpenApiParser` | JSON 파싱, API 정보 추출 및 `$ref` 해석 |
| `ApiEndpoint`   | API 엔드포인트 정보 관리                |
| `SwaggerTools`  | API 탐색 및 Schema 조회 MCP Tool 제공 |

## 6. 실행 환경

### 사전 요구 사항

- Java 21
- Gradle
- Claude Code
- OpenAPI 명세를 제공하는 Spring Boot 애플리케이션

### 환경 변수

| 변수            | 설명                  | 기본값                                 |
| ------------- | ------------------- | ----------------------------------- |
| `OPENAPI_URL` | OpenAPI JSON 명세 URL | `http://localhost:8080/v3/api-docs` |

### 빌드

```bash
./gradlew build
```

### Claude Code MCP 등록

```bash
claude mcp add swagger-api -- java -jar "/path/to/swagger-mcp-server.jar"
```

등록 후 Claude Code에서 `/mcp` 명령어로 연결 상태를 확인할 수 있습니다.

## 7. 사용 예시

Claude Code에서 다음과 같이 질문할 수 있습니다.

**질문**

> 문진 작성 API가 어떻게 동작하는지 알려줘. 요청 파라미터와 Request DTO, Response DTO의 필드 및 타입, 응답 상태 코드까지 정리해 줘.

**처리 과정**

1. `search_api`로 문진 작성 API 검색
2. `get_api_detail`로 API 상세 정보 조회
3. `get_request_schema`로 요청 구조 조회
4. `get_response_schema`로 응답 구조 조회
5. 조회 결과를 종합하여 API 구조 설명

## 8. 테스트 및 검증

다음 항목을 중심으로 기능을 검증합니다.

- API 목록 및 키워드 검색 결과 확인
- API 상세 명세 조회 확인
- Request/Response Schema 조회 확인
- 중첩 `$ref` 재귀 해석 확인
- 순환 참조 처리 확인
- 실제 Controller 및 DTO와 OpenAPI 명세의 일치 여부 확인
- Claude Code에서 자연어 질문을 통한 MCP Tool 호출 확인

## 9. 개선 과제

### 정확성
- API별 보안 정보 조회 및 적용 기준 개선
- `$ref` 형제 속성 및 순환 참조 처리 개선

### 성능 및 사용성
- OpenAPI 명세 캐싱 및 갱신 정책 도입
- 검색 정확도 개선 및 검색 조건 확장
- Parameter 및 다양한 Schema 유형 조회 기능 보완

### 확장성
- 외부 `$ref` 참조 지원
- 의미 기반 검색 및 실제 소스 코드 분석 연계
- 원격 MCP Transport 지원 검토