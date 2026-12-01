package com.bmb.banking.transaction.exception;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;

public class InvalidTransactionException extends ApiException {
    public InvalidTransactionException(String message) {
        this(message, "INVALID_TRANSACTION");
    }

    public InvalidTransactionException(String message, String errorCategory) {
        super(HttpStatus.BAD_REQUEST, message, errorCategory);
    }
}
