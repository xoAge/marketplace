package io.github.xoage.marketplace.inventory.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(InventoryException.class)
    ProblemDetail onInventory(InventoryException ex, HttpServletRequest request) {
        return problem(ex.code(), ex.getMessage(), request.getRequestURI());
    }

    /** Всё непредвиденное: детали в лог, клиенту общий текст */
    @ExceptionHandler(Exception.class)
    ProblemDetail onUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Необработанная ошибка {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(ErrorCode.INTERNAL_ERROR, "Внутренняя ошибка сервера", request.getRequestURI());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail pd = ex.getBody();
        pd.setDetail("Некорректные поля запроса");
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(), "message", String.valueOf(e.getDefaultMessage())))
                .toList();
        pd.setProperty("errors", errors);
        return handleExceptionInternal(ex, pd, headers, status, request);
    }

    /** Единая точка для ошибок фреймворка: все 400 получают code = VALIDATION_FAILED */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body,
                                                             HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {
        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (statusCode.value() == 400 && response.getBody() instanceof ProblemDetail pd) {
            apply(pd, ErrorCode.VALIDATION_FAILED);
        }
        return response;
    }

    private static ProblemDetail problem(ErrorCode code, String detail, String instance) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(code.status(), detail);
        pd.setInstance(URI.create(instance));
        apply(pd, code);
        return pd;
    }

    private static void apply(ProblemDetail pd, ErrorCode code) {
        pd.setType(URI.create("urn:problem:" + code.name().toLowerCase(Locale.ROOT).replace('_', '-')));
        pd.setTitle(code.title());
        pd.setProperty("code", code.name());
    }
}