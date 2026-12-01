package com.bmb.banking.api;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String errorCategory;

    public ApiException(HttpStatus status, String message) {
        this(status, message, "API_ERROR");
    }

    public ApiException(HttpStatus status, String message, String errorCategory) {
        super(message);
        this.status = status;
        this.errorCategory = errorCategory;
    }

    public HttpStatus status() {
        return status;
    }

    public String errorCategory() {
        return errorCategory;
    }
}
