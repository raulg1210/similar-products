package com.similarproducts.api;

import com.similarproducts.domain.CatalogUnavailableException;
import com.similarproducts.domain.ProductNotFoundException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ErrorHandler {

    private static final Logger log = LoggerFactory.getLogger(ErrorHandler.class);

    @ExceptionHandler(ProductNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    void productNotFound() {
    }

    @ExceptionHandler(CatalogUnavailableException.class)
    @ResponseStatus(HttpStatus.BAD_GATEWAY)
    void catalogUnavailable(CatalogUnavailableException e) {
        log.atWarn()
                .addKeyValue("cause", String.valueOf(e.getCause()))
                .log(e.getMessage());
    }
}
