package com.mormi.backend.common;

import jakarta.servlet.http.HttpServletRequest;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.TypeMismatchException;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<Map<String, Object>> handleApi(ApiException exception) {
        return ResponseEntity.status(exception.getStatus())
                .body(Map.of("code", exception.getCode(), "message", exception.getMessage()));
    }

    /** 422: 필드별 오류를 돌려준다. 프런트는 입력을 보존하고 개발용 코드만 기록한다. */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, Object>> handleValidation(MethodArgumentNotValidException exception) {
        Map<String, String> fields = new LinkedHashMap<>();
        exception.getBindingResult().getFieldErrors()
                .forEach(error -> fields.putIfAbsent(error.getField(), error.getDefaultMessage()));
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
                .body(Map.of("code", "validation_failed", "message", "입력값을 확인해 주세요.", "fields", fields));
    }

    /**
     * 400: 본문 자체를 읽지 못한 경우. 깨진 JSON, 타입 불일치, 필수 원시 필드 누락이 여기로 온다.
     *
     * <p>클라이언트 잘못이므로 500 으로 보고하지 않는다. 예외 메시지에는 파서 위치와 DTO 클래스명이
     * 섞여 있어 그대로 내보내지 않고 고정 문구만 돌려준다.
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Map<String, Object>> handleUnreadableBody(HttpMessageNotReadableException exception) {
        return ResponseEntity.badRequest()
                .body(Map.of("code", "invalid_request", "message", "요청 본문을 읽을 수 없습니다."));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleIllegalArgument(IllegalArgumentException exception) {
        return ResponseEntity.badRequest()
                .body(Map.of("code", "invalid_request", "message", String.valueOf(exception.getMessage())));
    }

    /** 400: 경로 변수·쿼리 값의 타입이 맞지 않는 경우(예: 숫자 자리에 "abc"). ErrorResponse 를 구현하지 않아 따로 둔다. */
    @ExceptionHandler(TypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> handleTypeMismatch(TypeMismatchException exception) {
        return ResponseEntity.badRequest()
                .body(Map.of("code", "invalid_request", "message", "요청 값을 확인해 주세요."));
    }

    /**
     * 위에서 처리하지 않은 예외.
     *
     * <p>Spring 이 클라이언트 오류로 분류하는 표준 예외(없는 경로 404, 허용하지 않는 메서드 405, 지원하지 않는
     * 형식 415, 필수 파라미터 누락 400 등)는 {@link ErrorResponse} 로 자기 상태 코드를 갖고 있다. 이를 500 으로
     * 덮으면 봇이 찌르는 없는 경로까지 서버 오류로 집계되어 에러율 지표와 알림이 오염된다. 그래서 그 상태 코드를
     * 그대로 돌려주고, 진짜 예상하지 못한 예외만 500 으로 기록한다.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(Exception exception, HttpServletRequest request) {
        if (exception instanceof ErrorResponse errorResponse) {
            HttpStatusCode status = errorResponse.getStatusCode();
            return ResponseEntity.status(status)
                    .headers(errorResponse.getHeaders())
                    .body(Map.of("code", clientErrorCode(status), "message", clientErrorMessage(status)));
        }

        // 응답에는 내부 정보 대신 의미 없는 번호만 준다. 제보받은 번호로 아래 로그를 찾는다.
        String errorId = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        // 쿼리 문자열에는 개인정보가 섞일 수 있어 메서드와 경로만 남긴다.
        log.error("Unhandled exception [error_id={}]: {} {}",
                errorId, request.getMethod(), request.getRequestURI(), exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Map.of(
                        "code", "internal_error",
                        "message", "잠시 후 다시 시도해 주세요.",
                        "error_id", errorId));
    }

    private static String clientErrorCode(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> "not_found";
            case 405 -> "method_not_allowed";
            case 406 -> "not_acceptable";
            case 415 -> "unsupported_media_type";
            case 400 -> "invalid_request";
            default -> status.is5xxServerError() ? "internal_error" : "request_error";
        };
    }

    private static String clientErrorMessage(HttpStatusCode status) {
        return switch (status.value()) {
            case 404 -> "요청한 주소를 찾을 수 없습니다.";
            case 405 -> "허용하지 않는 요청 방식입니다.";
            case 406, 415 -> "지원하지 않는 요청 형식입니다.";
            default -> status.is5xxServerError() ? "잠시 후 다시 시도해 주세요." : "요청을 확인해 주세요.";
        };
    }
}
