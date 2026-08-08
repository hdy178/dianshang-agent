package com.macro.mall.agent.application;

import java.util.Objects;
import org.springframework.http.HttpStatus;

public final class AgentApplicationException extends RuntimeException {

    private final String code;
    private final HttpStatus status;

    private AgentApplicationException(String code, HttpStatus status) {
        super(Objects.requireNonNull(code, "code"));
        this.code = code;
        this.status = Objects.requireNonNull(status, "status");
    }

    public static AgentApplicationException badRequest(String code) {
        return new AgentApplicationException(code, HttpStatus.BAD_REQUEST);
    }

    public static AgentApplicationException unauthorized(String code) {
        return new AgentApplicationException(code, HttpStatus.UNAUTHORIZED);
    }

    public static AgentApplicationException notFound(String code) {
        return new AgentApplicationException(code, HttpStatus.NOT_FOUND);
    }

    public static AgentApplicationException conflict(String code) {
        return new AgentApplicationException(code, HttpStatus.CONFLICT);
    }

    public static AgentApplicationException badGateway(String code) {
        return new AgentApplicationException(code, HttpStatus.BAD_GATEWAY);
    }

    public static AgentApplicationException serviceUnavailable(String code) {
        return new AgentApplicationException(code, HttpStatus.SERVICE_UNAVAILABLE);
    }

    public String code() {
        return code;
    }

    public HttpStatus status() {
        return status;
    }
}
