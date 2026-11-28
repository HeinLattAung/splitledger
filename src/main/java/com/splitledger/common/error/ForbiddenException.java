package com.splitledger.common.error;

/** The caller is authenticated but not allowed to act on this resource. Maps to HTTP 403. */
public class ForbiddenException extends RuntimeException {

    public ForbiddenException(String message) {
        super(message);
    }
}
