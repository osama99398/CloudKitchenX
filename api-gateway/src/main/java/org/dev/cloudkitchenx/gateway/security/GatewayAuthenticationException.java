package org.dev.cloudkitchenx.gateway.security;

import org.springframework.http.HttpStatus;

public class GatewayAuthenticationException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public GatewayAuthenticationException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}

