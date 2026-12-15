package com.mormi.backend.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 클라이언트 잘못(없는 경로, 잘못된 메서드·형식·값)이 500 으로 집계되지 않는지 확인한다.
 *
 * <p>모든 예외를 500 으로 바꾸던 때는 봇이 찌르는 없는 경로까지 서버 오류로 잡혀 에러율 지표가 오염됐다.
 * DB 가 필요 없도록 테스트용 컨트롤러와 이 핸들러만 올린다.
 */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void unknownPathIsNotFoundNotServerError() throws Exception {
        mockMvc.perform(get("/wp-admin"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    @Test
    void missingStaticResourceIsNotFound() throws Exception {
        // 실제 앱에서 없는 경로는 정적 리소스 처리기(/**)까지 내려가 이 예외가 된다.
        mockMvc.perform(get("/test/no-resource"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("not_found"));
    }

    @Test
    void wrongMethodIsMethodNotAllowedWithAllowHeader() throws Exception {
        mockMvc.perform(post("/test/items/1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", containsString("GET")))
                .andExpect(jsonPath("$.code").value("method_not_allowed"));
    }

    @Test
    void unsupportedContentTypeIsUnsupportedMediaType() throws Exception {
        mockMvc.perform(post("/test/items").contentType(MediaType.TEXT_PLAIN).content("hello"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.code").value("unsupported_media_type"));
    }

    @Test
    void missingRequiredParameterIsBadRequest() throws Exception {
        mockMvc.perform(get("/test/search"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_request"));
    }

    @Test
    void pathVariableTypeMismatchIsBadRequest() throws Exception {
        mockMvc.perform(get("/test/items/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_request"));
    }

    @Test
    void unexpectedExceptionIsServerErrorAndLogged(CapturedOutput output) throws Exception {
        String body = mockMvc.perform(get("/test/boom").queryParam("name", "secret"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.code").value("internal_error"))
                // 내부 예외 메시지는 응답으로 나가지 않는다.
                .andExpect(jsonPath("$.message").value("잠시 후 다시 시도해 주세요."))
                .andExpect(jsonPath("$.error_id").value(matchesPattern("[0-9a-f]{12}")))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String errorId = JsonPath.read(body, "$.error_id");

        assertThat(body).doesNotContain("boom detail");
        assertThat(output)
                // 응답의 번호로 이 로그 한 줄을 찾을 수 있어야 한다.
                .contains("Unhandled exception [error_id=" + errorId + "]: GET /test/boom")
                .contains("IllegalStateException: boom detail")
                // 쿼리 문자열은 로그에 남기지 않는다.
                .doesNotContain("name=secret");
    }

    @Test
    void eachServerErrorGetsItsOwnErrorId() throws Exception {
        String first = JsonPath.read(mockMvc.perform(get("/test/boom"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error_id");
        String second = JsonPath.read(mockMvc.perform(get("/test/boom"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8), "$.error_id");

        assertThat(first).isNotEqualTo(second);
    }

    @Test
    void clientErrorsAreNotLoggedAsUnhandled(CapturedOutput output) throws Exception {
        mockMvc.perform(get("/wp-admin")).andExpect(status().isNotFound());
        mockMvc.perform(post("/test/items/1")).andExpect(status().isMethodNotAllowed());

        assertThat(output).doesNotContain("Unhandled exception");
    }

    @RestController
    static class TestController {

        @GetMapping("/test/items/{id}")
        String item(@PathVariable Long id) {
            return "item " + id;
        }

        @PostMapping(value = "/test/items", consumes = MediaType.APPLICATION_JSON_VALUE)
        String create(@RequestBody String body) {
            return body;
        }

        @GetMapping("/test/search")
        String search(@RequestParam String q) {
            return q;
        }

        @GetMapping("/test/no-resource")
        String noResource() throws NoResourceFoundException {
            throw new NoResourceFoundException(HttpMethod.GET, "/test/no-resource", "test/no-resource");
        }

        @GetMapping("/test/boom")
        String boom() {
            throw new IllegalStateException("boom detail");
        }
    }
}
