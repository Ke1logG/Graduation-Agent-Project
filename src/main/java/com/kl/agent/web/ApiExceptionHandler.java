package com.kl.agent.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.kl.agent.engine.InvalidPlanException;

/**
 * REST 异常到 HTTP 状态的映射。
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    // 非法计划
    @ExceptionHandler(InvalidPlanException.class)
    public ResponseEntity<ApiError> invalidPlan(InvalidPlanException e) {
        return ResponseEntity.badRequest().body(new ApiError(
                "INVALID_PLAN", "计划校验失败", e.errors()));
    }

    // 参数校验失败
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> invalidRequest(MethodArgumentNotValidException e) {
        List<String> details = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .toList();
        return ResponseEntity.badRequest().body(new ApiError(
                "VALIDATION_ERROR", "请求参数不合法", details));
    }

    // 其他非法请求
    @ExceptionHandler({IllegalArgumentException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<ApiError> badRequest(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiError("BAD_REQUEST", e.getMessage(), List.of()));
    }
}
