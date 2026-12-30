package com.similarproducts.domain;

/** It is not possible to know which products are similar to the requested one. */
public class CatalogUnavailableException extends RuntimeException {

    public CatalogUnavailableException(String productId, Throwable cause) {
        super("Similar products unavailable for: " + productId, cause);
    }
}
