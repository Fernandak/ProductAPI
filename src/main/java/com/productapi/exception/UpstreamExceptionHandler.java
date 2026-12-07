package com.productapi.exception;

import feign.FeignException;
import feign.RetryableException;
import feign.codec.DecodeException;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class UpstreamExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(UpstreamExceptionHandler.class);

    @ExceptionHandler(RetryableException.class)
    ResponseEntity<ProblemDetail> transportError(RetryableException error) {
        for (Throwable cause = error.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof SocketTimeoutException || cause instanceof java.net.http.HttpTimeoutException) {
                return response(HttpStatus.GATEWAY_TIMEOUT, "Upstream timeout");
            }
            if (cause == cause.getCause()) break;
        }
        return response(HttpStatus.SERVICE_UNAVAILABLE, "Upstream unavailable");
    }

    @ExceptionHandler({DecodeException.class, InvalidUpstreamResponseException.class})
    ResponseEntity<ProblemDetail> invalidResponse() {
        return response(HttpStatus.BAD_GATEWAY, "Invalid upstream response");
    }

    @ExceptionHandler(FeignException.class)
    ResponseEntity<ProblemDetail> upstreamError(FeignException error) {
        return switch (error.status()) {
            case 400, 422 -> response(HttpStatus.BAD_REQUEST, "Invalid product request");
            case 404 -> response(HttpStatus.NOT_FOUND, "Product not found");
            case 409 -> response(HttpStatus.CONFLICT, "Product conflict");
            case 429, 503 -> response(HttpStatus.SERVICE_UNAVAILABLE, "Upstream unavailable");
            default -> response(HttpStatus.BAD_GATEWAY, "Upstream request failed");
        };
    }

    private ResponseEntity<ProblemDetail> response(HttpStatus status, String message) {
        LOG.warn("product.upstream.failure status={}", status.value());
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        return ResponseEntity.status(status).body(problem);
    }
}
