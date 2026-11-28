package com.olga.jokesservice.exception;

public class JokesUnavailableException extends RuntimeException {
    public JokesUnavailableException(String errorMessage, Exception cause) {
        super(errorMessage, cause);
    }
}
