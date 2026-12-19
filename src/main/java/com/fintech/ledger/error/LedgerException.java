package com.fintech.ledger.error;

import org.springframework.http.HttpStatus;

/** A business rule was broken (not found, not enough money, etc.). Carries the HTTP status to return. */
public class LedgerException extends RuntimeException {

    private final HttpStatus status;

    public LedgerException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public static LedgerException notFound(String message) {
        return new LedgerException(HttpStatus.NOT_FOUND, message);
    }

    public static LedgerException conflict(String message) {
        return new LedgerException(HttpStatus.CONFLICT, message);
    }

    public static LedgerException unprocessable(String message) {
        return new LedgerException(HttpStatus.UNPROCESSABLE_ENTITY, message);
    }
}
