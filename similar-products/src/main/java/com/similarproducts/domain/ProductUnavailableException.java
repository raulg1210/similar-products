package com.similarproducts.domain;

/** The detail of one product could not be obtained. */
public class ProductUnavailableException extends RuntimeException {

    public enum Reason { NOT_FOUND, TIMEOUT, ERROR }

    private final Reason reason;

    public ProductUnavailableException(String productId, Reason reason, Throwable cause) {
        super("Product unavailable: " + productId + " (" + reason + ")", cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
