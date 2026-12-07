package com.cloudcost.aiusage;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

@Component
public class AiIngestionInterceptor implements HandlerInterceptor {
    private final byte[] configuredTokenDigest;
    private final boolean tokenConfigured;
    public AiIngestionInterceptor(@Value("${cloudcost.ai-usage.ingestion-token-sha256:}") String configuredTokenDigest) {
        String digest=configuredTokenDigest == null ? "" : configuredTokenDigest.trim();
        if (!digest.isBlank() && !digest.matches("(?i)[0-9a-f]{64}"))
            throw new IllegalStateException("AI_INGESTION_TOKEN_SHA256 must be a 64-character SHA-256 hex digest.");
        this.tokenConfigured=!digest.isBlank();
        try { this.configuredTokenDigest=digest.isBlank() ? sha256("") : java.util.HexFormat.of().parseHex(digest); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is unavailable.",ex); }
    }
    @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!request.getRequestURI().startsWith(request.getContextPath()+"/api/v1/ai/")) return true;
        if (!tokenConfigured) {
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Cache-Control","no-store");
            response.getWriter().write("{\"code\":\"AI_INGESTION_NOT_CONFIGURED\",\"error\":\"AI ingestion is not configured.\"}");
            return false;
        }
        String header=request.getHeader("Authorization");
        String supplied=header != null && header.regionMatches(true,0,"Bearer ",0,7) ? header.substring(7) : "";
        byte[] suppliedDigest=sha256(supplied);
        boolean valid=MessageDigest.isEqual(configuredTokenDigest,suppliedDigest) && supplied.length()>=32;
        if (!valid) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_JSON_VALUE);
            response.setHeader("Cache-Control","no-store");
            response.setHeader("WWW-Authenticate","Bearer");
            response.getWriter().write("{\"code\":\"AI_INGESTION_UNAUTHORIZED\",\"error\":\"A valid bearer token is required.\"}");
            return false;
        }
        return true;
    }
    private static byte[] sha256(String value) throws NoSuchAlgorithmException {
        return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
    }
}
