package com.campusflow.gateway.security;

import com.campusflow.common.jwt.AuthenticatedUser;
import com.campusflow.common.jwt.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.JwtException;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

/**
 * Global edge filter of gateway-service. Every non-public request must carry a
 * valid Bearer JWT before being routed to a microservice discovered through
 * Eureka (lb://...). It also forwards the decoded identity as X-User-* headers
 * for traceability; business services still verify the token themselves.
 */
@Component
public class JwtAuthenticationGatewayFilter implements GlobalFilter, Ordered {

    private static final List<String> PUBLIC_PATHS = List.of(
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/validate"
    );

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    public JwtAuthenticationGatewayFilter(JwtService jwtService, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.objectMapper = objectMapper;
    }

    @Override
    // Première barrière de sécurité : laisse passer les requêtes publiques et OPTIONS, puis exige un jeton valide.
    // En cas de succès, l'identité décodée est ajoutée en en-têtes X-User-* avant le routage vers le service cible.
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        String path = request.getURI().getPath();

        if (HttpMethod.OPTIONS.equals(request.getMethod()) || isPublicPath(path)) {
            return chain.filter(exchange);
        }

        String header = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (header == null || !header.startsWith("Bearer ")) {
            return unauthorized(exchange, "Missing or invalid Authorization header: a Bearer JWT token is required");
        }

        try {
            // Vérification locale du jeton avec le secret partagé (aucun appel à auth-service) ; une erreur donne un 401 JSON.
            AuthenticatedUser user = jwtService.parseToken(header.substring(7));
            ServerHttpRequest mutatedRequest = request.mutate()
                    .headers(headers -> {
                        headers.set("X-User-Id", String.valueOf(user.userId()));
                        headers.set("X-User-Email", user.email());
                        headers.set("X-User-Role", user.role());
                    })
                    .build();
            return chain.filter(exchange.mutate().request(mutatedRequest).build());
        } catch (JwtException | IllegalArgumentException ex) {
            return unauthorized(exchange, "Invalid or expired JWT token");
        }
    }

    // Chemins accessibles sans jeton : connexion, inscription, validation et sondes Actuator.
    private boolean isPublicPath(String path) {
        return PUBLIC_PATHS.stream().anyMatch(path::equals) || path.startsWith("/actuator");
    }

    // Écrit un corps d'erreur JSON (statut, message, chemin) sur la réponse réactive en 401.
    private Mono<Void> unauthorized(ServerWebExchange exchange, String message) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.UNAUTHORIZED);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        GatewayError error = new GatewayError(Instant.now(), HttpStatus.UNAUTHORIZED.value(), "Unauthorized", message,
                exchange.getRequest().getURI().getPath());
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(error);
        } catch (Exception ex) {
            bytes = "{}".getBytes(StandardCharsets.UTF_8);
        }
        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    @Override
    public int getOrder() {
        // Ordre négatif élevé : le filtre s'exécute avant les filtres de routage de la passerelle.
        return -100;
    }

    private record GatewayError(Instant timestamp, int status, String error, String message, String path) {
    }
}
