package com.bmb.banking.transaction.exception;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;

public class InsufficientBalanceException extends ApiException {
    public InsufficientBalanceException(String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, message, "INSUFFICIENT_BALANCE");
    }
}
