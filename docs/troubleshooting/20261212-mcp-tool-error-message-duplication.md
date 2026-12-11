# MCP Tool 오류 응답에 메시지가 중복되거나 null이 붙고, 예외가 로그에 남지 않음

#### 1. 문제

* **증상**: MCP Tool에서 예외가 나면 클라이언트(Claude Code)는 `isError: true` 결과를 받는다. 이때 텍스트가 두 줄로 붙어서 전달됐다. 실제로 받은 원본 응답은 아래와 같다.
  * **입력 누락** (`get_api_detail`, method `" "`):
    ```
    "HTTP Method를 입력해주세요.\r\nHTTP Method를 입력해주세요."
    ```
  * **연결 불가** (`OPENAPI_URL=http://127.0.0.1:1/...`):
    ```
    "OpenAPI 문서를 가져오지 못했습니다.\r\nnull"
    ```
  * **HTML 응답** (JSON 파싱 실패):
    ```
    "OpenAPI JSON 파싱에 실패했습니다.\r\nUnexpected character ('<' (code 60)): ... at [Source: REDACTED ...; byte offset: #UNKNOWN]"
    ```
* **예외 미기록**: 예외가 서버 로그(`./logs/mcp-server.log`)에 남지 않았다. 위 3가지 상황을 재현한 뒤 로그를 확인했더니 ERROR/WARN이 0건이었다.
* **재현 방법**: 빌드한 jar를 STDIO로 직접 실행하고, `initialize` → `notifications/initialized` → `tools/call`을 JSON-RPC로 보내 원본 응답을 확인했다.

#### 2. 원인

* **오류 텍스트 조합 방식**
  * Spring AI 2.1.0 `spring-ai-mcp-annotations`의 `AbstractSyncMcpToolMethodCallback.createSyncErrorResult()`가 Tool 예외를 아래처럼 오류 결과로 바꾼다. sources jar로 확인했다.
    ```java
    Throwable rootCause = findCauseUsingPlainJava(e);
    return CallToolResult.builder()
        .isError(true)
        .addTextContent(e.getMessage() + System.lineSeparator() + rootCause.getMessage())
        .build();
    ```
  * `findCauseUsingPlainJava()`는 cause를 끝까지 따라가 가장 안쪽 예외를 돌려준다. cause가 없으면 예외 자기 자신을 돌려준다.
* **증상별 원인**
  * **메시지 중복**: cause가 없는 예외(`MISSING_METHOD_MESSAGE` 등)는 root cause가 자기 자신이라 같은 메시지가 두 번 붙는다.
  * **`null`**: 연결 실패의 cause 사슬은 `ConnectException` → `ClosedChannelException`이고, 둘 다 메시지가 `null`이다. 그래서 두 번째 줄이 문자열 `"null"`이 된다. 사슬 구성은 수정 후 서버 로그의 스택 트레이스로 확인했다.
  * **Jackson 원문**: 파싱 실패는 root cause가 Jackson 예외라서, 여러 줄짜리 영어 메시지가 그대로 붙는다.
  * **예외 미기록**: `SyncMcpToolMethodCallback.apply()`는 `RuntimeException`을 잡아 `createSyncErrorResult()`로 바꾸기만 하고 로그를 남기지 않는다.
* **예외 쪽으로는 고칠 수 없는 이유**
  * 텍스트 형식이 Spring AI 안에 고정돼 있다.
  * cause를 넣으면 root cause 메시지가 붙고, 빼면 중복된다.

#### 3. 해결 및 판단

* **적용한 방법**: Tool 메서드가 `CallToolResult`를 직접 반환하게 했다.
  * `SwaggerTools`의 5개 Tool 반환 타입을 `String`에서 `CallToolResult`로 바꿨다.
  * 각 본문은 `execute(toolName, Supplier<String>)`로 감쌌다.
  * Spring AI는 반환값이 이미 `CallToolResult`면 그대로 보낸다 (`convertValueToCallToolResult()`의 `instanceof CallToolResult` 분기).
  * 반환값이 `String`일 때도 `addTextContent(String)`만 하므로, 성공 응답은 바뀌지 않는다.
* **`execute()`가 하는 일**
  * 성공하면 반환 문자열을 텍스트로 담는다. `isError`는 `false`다.
  * `RuntimeException`이 나면 `log.error("MCP Tool 실행 실패: {}", toolName, e)`로 스택 트레이스까지 남긴다.
  * 그다음 `isError: true` 결과를 직접 만든다.
* **오류 텍스트 규칙 (`toErrorMessage()`)**
  * cause가 없으면 예외 메시지 한 줄만 쓴다.
  * cause가 있으면 `메시지 (원인: ...)` 한 줄로 쓴다. 원인은 cause 사슬에서 메시지가 있는 첫 원인의 첫 줄이다.
  * 사슬 전체에 메시지가 없으면 직접 원인의 클래스 이름을 쓴다(`ConnectException`). 처음에는 가장 안쪽 원인을 썼는데, 연결 실패가 `ClosedChannelException`으로 나와서 알아보기 어려웠다. 그래서 바꿨다.
  * 예외 메시지 자체가 없으면 `UNKNOWN_ERROR_MESSAGE`(`MCP Tool 실행 중 오류가 발생했습니다.`)와 예외 클래스 이름을 쓴다.
* **검토한 다른 방법**
  * **예외 메시지만 다듬기**: Spring AI의 조합 방식상 중복과 `null`을 동시에 없앨 수 없다. 로그 미기록도 해결되지 않는다.
  * **Spring AI 콜백이나 Provider를 직접 상속해 바꾸기**: 자동 설정 내부 클래스에 의존하게 되고, 버전이 바뀌면 깨질 위험이 크다.
  * **AOP로 예외를 가로채기**: `aspectjweaver` 의존성이 필요하다.

#### 4. 검증

* **단위 테스트**: `SwaggerToolsInvalidInputTest` (Loader는 Mock, Parser는 실제 객체, 14건)
  * cause가 없는 입력 누락 예외: 메시지를 정확히 한 번만 담는다.
  * `ConnectException`(메시지 없음): `(원인: ConnectException)`. `null`이 없다.
  * `ConnectException` → `ClosedChannelException` 사슬: 직접 원인인 `ConnectException`을 쓴다.
  * 직접 원인에 메시지가 없고 그 안쪽에 있으면: 그 메시지(`Connection reset`)를 쓴다.
  * HTML 응답: 원인이 한 줄로 붙고 줄바꿈이 없다.
  * 메시지 없는 예외: 기본 메시지와 클래스 이름을 쓴다.
  * 실패 시 logback `ListAppender`로 ERROR 로그 1건(Tool 이름과 예외 포함)을 확인했다. 성공 시에는 로그가 없다.
* **전체 테스트**: `./gradlew build` 성공, 104건 통과.
* **MCP 원본 응답 재확인** (수정 후 jar)
  * 입력 누락: `"HTTP Method를 입력해주세요."`
  * 연결 불가: `"OpenAPI 문서를 가져오지 못했습니다. (원인: ConnectException)"`
  * HTML 응답: `"OpenAPI JSON 파싱에 실패했습니다. (원인: Unexpected character ('<' (code 60)): expected a valid value (...))"`
  * 3가지 상황 모두 서버 로그에 `MCP Tool 실행 실패: {tool}` ERROR와 스택 트레이스가 남았다.
* **응답 호환성**
  * 변경 전후 jar에 같은 호출 11건(`tools/list`와 성공 응답 10건)을 보내 비교했다. 모두 같았다.
  * `list_apis`와 `search_api "문진"`은 항목 순서만 달랐다. 변경 전 jar를 두 번 실행해도 순서가 달랐으므로 이번 변경과는 무관하다. 그래서 이 두 건은 순서를 무시하고 비교했다.

측정 환경

* 실행 환경: 로컬 Windows 11, Intel Core i5-1135G7 @ 2.40GHz (4코어 8스레드), 메모리 8GB (사용 가능 7.7GB), Java 21.0.11
* DB: 해당 없음
* 데이터 규모: 로컬 MedFlow OpenAPI 문서 (API 41개)
* 측정 도구: Python으로 작성한 STDIO JSON-RPC 클라이언트 (일회성 확인용 스크립트, 저장소에 포함하지 않음)
* 측정 조건: 변경 전후 jar 각각 같은 호출 11건 1회 실행, 오류 상황 3가지 각 1회
* 측정 지표: 응답 JSON 동일 여부, `isError` 값, 오류 텍스트, 로그 기록 여부

#### 5. 결과

* **오류 텍스트**: 항상 한 줄로 전달된다. 메시지 중복과 `"null"`이 없어졌다.
* **로그**: Tool 실패가 서버 로그에 ERROR와 스택 트레이스로 남아서, 설정 오류나 연결 실패를 로그로 추적할 수 있다.
* **성공 응답과 `tools/list`**: 변경 전과 같다.
* **재발 방지**: `SwaggerToolsInvalidInputTest`에 오류 결과 형식과 로그 기록 테스트를 추가했다.
* **남은 한계**
  * 앞으로 Tool을 추가할 때도 `execute()`로 감싸야 같은 형식이 적용된다.
  * 파싱 실패의 원인 줄에는 Jackson 영어 메시지 첫 줄이 그대로 들어간다.

관련 코드

* `src/main/java/com/example/swagger_mcp_server/tool/SwaggerTools.java`
  * 수정 전:
    ```java
    public String getApiDetail(String method, String path) {
        String openApiJson = openApiLoader.load();
        return openApiParser.resolveApiDetail(openApiJson, method, path);
    }
    ```
  * 수정 후:
    ```java
    public CallToolResult getApiDetail(String method, String path) {
        return execute("get_api_detail", () -> {
            String openApiJson = openApiLoader.load();
            return openApiParser.resolveApiDetail(openApiJson, method, path);
        });
    }

    private CallToolResult execute(String toolName, Supplier<String> action) {
        try {
            return CallToolResult.builder().addTextContent(action.get()).build();
        } catch (RuntimeException e) {
            log.error("MCP Tool 실행 실패: {}", toolName, e);
            return CallToolResult.builder().isError(true).addTextContent(toErrorMessage(e)).build();
        }
    }
    ```
* `src/test/java/com/example/swagger_mcp_server/tool/SwaggerToolsInvalidInputTest.java`
