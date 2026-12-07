package com.productapi.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Enumeration;

/** Single deployment-scoped write credential; never forwarded upstream. */
@Component
public class MutationAuthorizationFilter extends OncePerRequestFilter {
    private final byte[] expected;
    private final boolean enabled;

    public MutationAuthorizationFilter(@Value("${productapi.write-token:}") String token) {
        enabled = token.matches("[A-Za-z0-9_-]{32,256}");
        expected = ("Bearer " + token).getBytes(StandardCharsets.US_ASCII);
        if (!token.isEmpty() && !enabled) throw new IllegalArgumentException("Invalid ProductAPI write-token configuration");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) {
            chain.doFilter(request, response);
            return;
        }
        if (!enabled) {
            reject(response, 503);
            return;
        }
        Enumeration<String> headers = request.getHeaders("Authorization");
        String value = headers.hasMoreElements() ? headers.nextElement() : "";
        if (headers.hasMoreElements() || value.length() > 263 ||
                !MessageDigest.isEqual(expected, value.getBytes(StandardCharsets.UTF_8))) {
            response.setHeader("WWW-Authenticate", "Bearer");
            reject(response, 401);
            return;
        }
        chain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, int status) throws IOException {
        response.setStatus(status);
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/problem+json");
        response.getWriter().write(status == 401
                ? "{\"status\":401,\"detail\":\"Write authentication required\"}"
                : "{\"status\":503,\"detail\":\"Product writes are disabled\"}");
    }
}
