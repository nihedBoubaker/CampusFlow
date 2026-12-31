package com.campusflow.gateway.security;

import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.MalformedJwtException;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class JwtAuthenticationGatewayFilterTest {

    private final JwtService jwtService = mock(JwtService.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final JwtAuthenticationGatewayFilter filter = new JwtAuthenticationGatewayFilter(jwtService, objectMapper);

    private static final class CapturingChain implements GatewayFilterChain {
        final AtomicBoolean called = new AtomicBoolean(false);
        final AtomicReference<ServerWebExchange> exchange = new AtomicReference<>();

        @Override
        public Mono<Void> filter(ServerWebExchange exchange) {
            called.set(true);
            this.exchange.set(exchange);
            return Mono.empty();
        }
    }

    @Test
    void publicAuthEndpointsBypassAuthentication() {
        for (String path : new String[]{"/api/auth/login", "/api/auth/register", "/api/auth/validate"}) {
            CapturingChain chain = new CapturingChain();
            MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post(path).build());

            filter.filter(exchange, chain).block();

            assertTrue(chain.called.get(), "chain must be called for public path " + path);
            verify(jwtService, never()).parseToken(org.mockito.ArgumentMatchers.anyString());
        }
    }

    @Test
    void actuatorAndOptionsRequestsBypassAuthentication() {
        CapturingChain healthChain = new CapturingChain();
        MockServerWebExchange healthExchange = MockServerWebExchange.from(MockServerHttpRequest.get("/actuator/health").build());
        filter.filter(healthExchange, healthChain).block();
        assertTrue(healthChain.called.get());

        CapturingChain optionsChain = new CapturingChain();
        MockServerWebExchange optionsExchange = MockServerWebExchange.from(
                MockServerHttpRequest.method(HttpMethod.OPTIONS, "/api/students").build());
        filter.filter(optionsExchange, optionsChain).block();
        assertTrue(optionsChain.called.get());
    }

    @Test
    void missingAuthorizationHeaderReturnsJson401AndStopsChain() {
        CapturingChain chain = new CapturingChain();
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/students").build());

        filter.filter(exchange, chain).block();

        assertFalse(chain.called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertEquals(MediaType.APPLICATION_JSON, exchange.getResponse().getHeaders().getContentType());
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("\"status\":401"));
        assertTrue(body.contains("Missing or invalid Authorization header"));
        assertTrue(body.contains("\"path\":\"/api/students\""));
    }

    @Test
    void nonBearerAuthorizationHeaderIsRejected() {
        CapturingChain chain = new CapturingChain();
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/students")
                .header(HttpHeaders.AUTHORIZATION, "Basic abc")
                .build());

        filter.filter(exchange, chain).block();

        assertFalse(chain.called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        assertTrue(exchange.getResponse().getBodyAsString().block().contains("Missing or invalid Authorization header"));
    }

    @Test
    void invalidTokenReturnsJson401AndStopsChain() {
        when(jwtService.parseToken("bad-token")).thenThrow(new MalformedJwtException("bad"));
        CapturingChain chain = new CapturingChain();
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/students")
                .header(HttpHeaders.AUTHORIZATION, "Bearer bad-token")
                .build());

        filter.filter(exchange, chain).block();

        assertFalse(chain.called.get());
        assertEquals(HttpStatus.UNAUTHORIZED, exchange.getResponse().getStatusCode());
        MediaType contentType = exchange.getResponse().getHeaders().getContentType();
        assertNotNull(contentType);
        assertTrue(contentType.isCompatibleWith(MediaType.APPLICATION_JSON));
        String body = exchange.getResponse().getBodyAsString().block();
        assertNotNull(body);
        assertTrue(body.contains("Invalid or expired JWT token"));
    }

    @Test
    void validTokenForwardsUserHeadersAndContinuesChain() {
        when(jwtService.parseToken("good-token")).thenReturn(
                new AuthenticatedUser(4L, "alice.dupont@campusflow.com", "STUDENT", 1L, null));
        CapturingChain chain = new CapturingChain();
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/students")
                .header(HttpHeaders.AUTHORIZATION, "Bearer good-token")
                .build());

        filter.filter(exchange, chain).block();

        assertTrue(chain.called.get());
        HttpHeaders headers = chain.exchange.get().getRequest().getHeaders();
        assertEquals("4", headers.getFirst("X-User-Id"));
        assertEquals("alice.dupont@campusflow.com", headers.getFirst("X-User-Email"));
        assertEquals("STUDENT", headers.getFirst("X-User-Role"));
        assertNull(exchange.getResponse().getStatusCode());
        verify(jwtService).parseToken("good-token");
    }

    @Test
    void filterHasHighestPrecedenceOrder() {
        assertEquals(-100, filter.getOrder());
    }
}
