package com.bmb.banking.transaction.exception;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;

public class DuplicateTransactionException extends ApiException {
    public DuplicateTransactionException(String message) {
        super(HttpStatus.CONFLICT, message, "DUPLICATE_TRANSACTION");
    }
}
