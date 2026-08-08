package com.macro.mall.agent.api;

import com.macro.mall.agent.api.dto.AgentApiModels.AgentErrorResponse;
import com.macro.mall.agent.application.AgentApplicationException;
import jakarta.validation.ConstraintViolationException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.support.WebExchangeBindException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.server.ServerWebInputException;

@RestControllerAdvice(assignableTypes = {
        AgentActionController.class,
        AgentConversationController.class,
        AgentFeedbackController.class,
        AgentPreferenceController.class
})
public class AgentExceptionHandler {

    @ExceptionHandler(AgentApplicationException.class)
    public ResponseEntity<AgentErrorResponse> application(AgentApplicationException error) {
        return response(error.status(), error.code(), safeMessage(error.status()));
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<AgentErrorResponse> authentication(AuthenticationException ignored) {
        return response(HttpStatus.UNAUTHORIZED, "AUTHENTICATION_REQUIRED",
                "Authentication is required");
    }

    @ExceptionHandler({WebExchangeBindException.class, ConstraintViolationException.class,
            ServerWebInputException.class, HandlerMethodValidationException.class,
            MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<AgentErrorResponse> badRequest(Exception ignored) {
        return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "The request is invalid");
    }

    @ExceptionHandler(Throwable.class)
    public ResponseEntity<AgentErrorResponse> unexpected(Throwable ignored) {
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "The request could not be completed");
    }

    private static ResponseEntity<AgentErrorResponse> response(HttpStatus status, String code,
                                                                String message) {
        return ResponseEntity.status(status).body(new AgentErrorResponse(code, message,
                UUID.randomUUID().toString()));
    }

    private static String safeMessage(HttpStatus status) {
        return switch (status) {
            case BAD_REQUEST -> "The request is invalid";
            case UNAUTHORIZED -> "Authentication is required";
            case NOT_FOUND -> "The requested resource was not found";
            case CONFLICT -> "The request conflicts with the current resource state";
            case BAD_GATEWAY, SERVICE_UNAVAILABLE -> "The service is temporarily unavailable";
            default -> "The request could not be completed";
        };
    }
}
