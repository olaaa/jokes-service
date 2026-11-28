package com.olga.jokesservice.advice;

import com.olga.jokesservice.exception.JokesUnavailableException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class JokesExceptionHandler {

    @ExceptionHandler(JokesUnavailableException.class)
    public ProblemDetail handleJokesUnavailableException(JokesUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }
}
