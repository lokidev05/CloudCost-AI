package com.cloudcost.aiusage;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class AiAnalyticsAccessInterceptor implements HandlerInterceptor {
    private final byte[] configuredDigest;
    private final boolean tokenConfigured;

    public AiAnalyticsAccessInterceptor(@Value("${cloudcost.ai-usage.analytics-token-sha256:}") String digest) {
        String configured = digest == null ? "" : digest.trim();
        if (!configured.isBlank() && !configured.matches("(?i)[0-9a-f]{64}")) {
            throw new IllegalStateException("AI_ANALYTICS_TOKEN_SHA256 must be a 64-character SHA-256 hex digest.");
        }
        tokenConfigured = !configured.isBlank();
        configuredDigest = tokenConfigured ? java.util.HexFormat.of().parseHex(configured) : sha256("");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!tokenConfigured) {
            return reject(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                "AI_ANALYTICS_NOT_CONFIGURED", "AI analytics access is not configured.");
        }
        String header = request.getHeader("Authorization");
        String supplied = header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)
            ? header.substring(7) : "";
        boolean valid = supplied.length() >= 32 && MessageDigest.isEqual(configuredDigest, sha256(supplied));
        if (!valid) {
            response.setHeader("WWW-Authenticate", "Bearer");
            return reject(response, HttpServletResponse.SC_UNAUTHORIZED,
                "AI_ANALYTICS_UNAUTHORIZED", "A valid read-only analytics bearer token is required.");
        }
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String code, String message) throws Exception {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"code\":\"" + code + "\",\"error\":\"" + message + "\"}");
        return false;
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 is unavailable.", ex);
        }
    }
}
