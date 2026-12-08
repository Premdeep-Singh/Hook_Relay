package com.hookrelay.exception;

public class RelayDisabledException extends RuntimeException {
    public RelayDisabledException(String message) {
        super(message);
    }
}
