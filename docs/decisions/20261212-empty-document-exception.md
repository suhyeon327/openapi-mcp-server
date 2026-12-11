# 빈 OpenAPI 문서와 paths 누락을 빈 목록 대신 예외로 처리

# 1. 배경 및 문제 상황

- **결정이 필요했던 상황**
  - `OpenApiLoader`가 가져온 문서를 `OpenApiParser`가 해석할 때, 문서가 비었거나 `paths` 항목이 없는 경우를 어떻게 처리할지 정해야 했다.
  - 이런 문서는 주로 설정이 잘못됐을 때 들어온다. 예를 들어 `OPENAPI_URL`이 Swagger 문서가 아닌 주소를 가리키거나, 서버가 빈 응답을 돌려주는 경우다.
- **기존 방식의 문제점**: 잘못된 입력 예외 처리 테스트(`OpenApiParserInvalidInputTest`)로 확인한 기존 동작은 아래와 같았다.
  - 빈 문자열이나 공백 문서: `readTree`가 MissingNode를 돌려줘서 예외 없이 빈 목록을 반환했다.
  - `paths`가 없거나 객체가 아닌 문서(`{"openapi":"3.0.1"}`, `{"paths":[]}`, 최상위가 배열이나 문자열): 빈 목록을 반환했다.
  - 그 결과 `list_apis`는 `등록된 API가 없습니다.`를, `get_api_detail` 계열은 `해당 API를 찾을 수 없습니다: ...`를 돌려줬다. 두 응답 모두 정상 결과(`isError: false`)였다.
  - MCP 클라이언트(Claude Code)는 정상 결과를 사실로 받아들인다. 그래서 설정 오류가 "이 서비스에는 API가 없다"는 결론으로 바뀌어 사용자에게 전달될 수 있었다.
  - null 문서만 `readTree`에서 예외가 나서 `OpenAPI JSON 파싱에 실패했습니다.`로 감싸졌다. 같은 "빈 문서"인데 처리가 달랐다.
- **제약 조건**
  - `"paths": {}`처럼 API가 하나도 없는 정상 문서는 그대로 정상 결과로 처리해야 한다.

# 2. 고려한 대안

| 대안 | 장점                                                                                 | 단점                                                                                           |
| --- |------------------------------------------------------------------------------------|----------------------------------------------------------------------------------------------|
| A. 기존 방식 유지 (빈 목록 반환) | 코드 변경이 없다. Tool 반환 형식이 그대로다.                                                       | 설정 오류와 "API 없음"을 구분할 수 없다. 클라이언트가 틀린 결론을 낼 수 있다.                                             |
| B. Tool에서 안내 문자열 반환 (예: "OpenAPI 문서가 비어 있습니다") | Tool이 항상 문자열을 반환하는 기존 형식을 유지한다. 메시지로 원인은 알릴 수 있다.                                  | 응답이 정상 결과(`isError: false`)로 가서 실패라는 신호가 약하다. 판단 로직이 Tool 계층으로 올라간다. |
| C. Parser에서 `IllegalArgumentException`으로 처리 | Tool 응답이 오류(`isError: true`)로 가서 클라이언트가 실패로 인식한다. 4개 조회 메서드에 같은 검증을 한 번에 적용할 수 있다. | 오류 경로에서 Tool 반환이 문자열 대신 오류 결과로 바뀐다. 오류 텍스트 형식이 Spring AI 구현에 좌우된다.                           |

# 3. **최종 결정 및 선택 이유**

#### 결정

대안 C를 선택했다.
- `OpenApiParser.readDocument()`에서 문서를 읽기 전후로 검증한다.
- null이나 공백 문서는 `EMPTY_DOCUMENT_MESSAGE`, `paths`가 객체가 아닌 문서는 `MISSING_PATHS_MESSAGE`로 `IllegalArgumentException`을 던진다.
- `"paths": {}`는 정상 문서로 보고 빈 목록을 반환한다.

#### **선택 이유**

- **정상 결과와 처리 실패를 구분하기 위해서다.**
  - "API가 없다"는 정상 결과이고, "문서를 해석할 수 없다"는 처리 실패다.
  - 대안 A와 B는 둘 다 정상 결과로 내보내서, 클라이언트가 설정 오류를 사실로 받아들일 위험이 남는다.
- **예외가 클라이언트에 실제로 실패로 전달되는 것을 확인했다.**
  - jar를 직접 실행해 JSON-RPC 응답을 확인했다.
  - Tool에서 던진 예외는 프로토콜 오류로 빠지지 않고 `isError: true` 결과에 한글 메시지가 담겨 전달됐다.
  - 그래서 대안 C로 바꿔도 원인 메시지가 사라지지 않는다.
- **계층 역할에 맞는다.**
  - 문서 형식 판단은 `OpenApiParser`의 역할이다. 대안 B처럼 Tool 계층에 두면 Tool이 두꺼워진다.
- **빈 `paths` 객체는 예외에서 뺐다.** API가 0개인 정상 문서까지 실패로 처리하지 않기 위해서다.

관련 코드: `src/main/java/com/example/swagger_mcp_server/service/OpenApiParser.java`

```java
// 문서를 읽고 OpenAPI 문서로 볼 수 있는지 검증
private JsonNode readDocument(String openApiJson, String parseFailMessage) {
    if (openApiJson == null || openApiJson.isBlank()) {
        throw new IllegalArgumentException(EMPTY_DOCUMENT_MESSAGE);
    }
    ...
    // paths가 없으면 OpenAPI 문서가 아닌 것을 받은 것으로 봄 (빈 paths 객체는 정상)
    if (!root.path("paths").isObject()) {
        throw new IllegalArgumentException(MISSING_PATHS_MESSAGE);
    }
    return root;
}
```

# 4. 적용 결과 및 한계

#### **적용 결과**

- **달라진 동작**
  - `parse`, `resolveApiDetail`, `getRequestSchema`, `getResponseSchema` 모두 빈 문서와 `paths` 누락에 대해 같은 예외를 던진다.
  - `list_apis`는 이 경우 더 이상 `등록된 API가 없습니다.`를 반환하지 않는다. 이 문구는 `"paths": {}`인 정상 문서에서만 나온다.
  - null 문서도 다른 빈 문서와 같은 `EMPTY_DOCUMENT_MESSAGE`로 처리된다.
- **테스트**
  - `OpenApiParserInvalidInputTest`
    - null·빈 문서는 빈 목록으로 숨기지 않고 '문서가 비어 있습니다' 예외를 던진다 (4건)
    - paths가 없거나 객체가 아니면 OpenAPI 문서가 아니므로 예외를 던진다 (6건)
    - paths가 빈 객체면 정상 문서로 보고 빈 목록을 반환한다 (1건)
  - `SwaggerToolsInvalidInputTest`: `list_apis`에서 paths가 없는 문서와 빈 문서는 오류 결과(`isError: true`)를 반환하고, 빈 paths 객체는 `등록된 API가 없습니다.`를 반환한다 (3건)
  - `./gradlew build` 성공. 전체 테스트 104건 통과.

#### **한계 및 후속 고려 사항**

- 적용 후 오류 텍스트가 중복되거나 null이 붙고, 예외가 로그에 남지 않는 문제가 드러나서 후속 수정으로 해결했다. → docs/troubleshooting/20261212-mcp-tool-error-message-duplication.md
- **`paths` 존재 여부만으로 OpenAPI 문서인지 판단한다.**
  - `openapi`나 `swagger` 버전 필드는 확인하지 않는다.
  - `paths` 객체만 있는 다른 JSON도 정상 문서로 통과한다.
  - Swagger 2.0 문서 지원이 필요해지거나 문서 검증을 강화해야 하면 다시 검토한다.
