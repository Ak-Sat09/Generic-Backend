package com.example.emailoutreach.template;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/** Errors from the outreach endpoints as {@link OutreachResponse}, kept apart from the other modules' handlers. */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackages = "com.example.emailoutreach")
class OutreachExceptionHandler {

    @ExceptionHandler(OutreachException.class)
    ResponseEntity<OutreachResponse> handle(OutreachException e) {
        return ResponseEntity.status(e.getStatus()).body(OutreachResponse.error(e.getMessage()));
    }

    @ExceptionHandler({MissingServletRequestParameterException.class, MissingServletRequestPartException.class})
    ResponseEntity<OutreachResponse> missing(Exception e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(OutreachResponse.error(e.getMessage()));
    }
}
