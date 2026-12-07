package com.productapi.exception;

public class InvalidUpstreamResponseException extends RuntimeException {
    public InvalidUpstreamResponseException() {
        super("Invalid upstream response");
    }
}
