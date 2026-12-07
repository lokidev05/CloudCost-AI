package com.cloudcost.aiusage;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiIngestionInterceptorTest {
    @Test void unsetTokenDisablesAiRoutes() throws Exception {
        var interceptor=new AiIngestionInterceptor("");
        var request=new MockHttpServletRequest("GET","/api/v1/ai/sources");
        var response=new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(request,response,new Object()));
        assertEquals(503,response.getStatus());
        assertTrue(response.getContentAsString().contains("AI_INGESTION_NOT_CONFIGURED"));
    }
    @Test void tokenAuthenticationUsesFixedLengthDigestsAndAcceptsBearerSchemeCaseInsensitively() throws Exception {
        String token="unit-test-token-longer-than-thirty-two-characters";
        var interceptor=new AiIngestionInterceptor(digest(token));
        var wrongRequest=new MockHttpServletRequest("GET","/api/v1/ai/sources");
        wrongRequest.addHeader("Authorization","Bearer x");
        var denied=new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(wrongRequest,denied,new Object()));
        assertEquals(401,denied.getStatus());

        var validRequest=new MockHttpServletRequest("GET","/api/v1/ai/sources");
        validRequest.addHeader("Authorization","bearer "+token);
        assertTrue(interceptor.preHandle(validRequest,new MockHttpServletResponse(),new Object()));
    }
    @Test void rejectsPlaintextOrMalformedConfiguredVerifier() {
        assertThrows(IllegalStateException.class,()->new AiIngestionInterceptor("plaintext-config-is-not-a-sha256-verifier"));
    }
    private static String digest(String token) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
    }
}
