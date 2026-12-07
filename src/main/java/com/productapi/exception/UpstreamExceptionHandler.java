package com.productapi.exception;

import feign.FeignException;
import io.micrometer.core.instrument.MeterRegistry;
import feign.RetryableException;
import feign.codec.DecodeException;
import java.net.SocketTimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class UpstreamExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(UpstreamExceptionHandler.class);
    private final MeterRegistry meters;

    public UpstreamExceptionHandler(MeterRegistry meters) { this.meters = meters; }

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

    @ExceptionHandler(InvalidProductRequestException.class)
    ResponseEntity<ProblemDetail> invalidRequest() {
        return ResponseEntity.badRequest().body(ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid product request"));
    }

    private ResponseEntity<ProblemDetail> response(HttpStatus status, String message) {
        boolean mutation = false;
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            String method = attrs.getRequest().getMethod();
            mutation = "POST".equals(method) || "PUT".equals(method) || "DELETE".equals(method);
        }
        boolean unknown = mutation && status.is5xxServerError();
        meters.counter("product.upstream.failures", "status", Integer.toString(status.value()),
                "mutation_outcome_unknown", Boolean.toString(unknown)).increment();
        LOG.warn("product.upstream.failure status={} mutationOutcomeUnknown={}", status.value(), unknown);
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, message);
        if (unknown) problem.setProperty("mutationOutcome", "UNKNOWN");
        return ResponseEntity.status(status).body(problem);
    }
}
