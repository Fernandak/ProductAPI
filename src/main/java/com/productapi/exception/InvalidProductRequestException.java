package com.productapi.exception;

public final class InvalidProductRequestException extends RuntimeException {
    public InvalidProductRequestException() {
        super("Invalid product request");
    }
}
