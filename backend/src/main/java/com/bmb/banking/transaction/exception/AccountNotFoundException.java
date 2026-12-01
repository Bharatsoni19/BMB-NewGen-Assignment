package com.bmb.banking.transaction.exception;

import com.bmb.banking.api.ApiException;
import org.springframework.http.HttpStatus;

public class AccountNotFoundException extends ApiException {
    public AccountNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message, "ACCOUNT_NOT_FOUND");
    }
}
