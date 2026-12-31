package com.campusflow.common.feign;

import feign.RequestInterceptor;
import feign.RequestTemplate;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Propagates the incoming request's Authorization header to every outgoing
 * OpenFeign call, so the target microservice authenticates the original user
 * and applies the same role and ownership rules (for example
 * attendance-service -> student-service/academic-service or
 * justification-service -> attendance-service). Without this interceptor the
 * Feign call would be anonymous and rejected with 401.
 */
@Component
public class FeignRequestInterceptor implements RequestInterceptor {

    @Override
    // Récupère la requête HTTP entrante et recopie son en-tête Authorization dans l'appel Feign sortant.
    // Le service appelé reçoit ainsi le jeton de l'utilisateur d'origine et applique les mêmes droits.
    public void apply(RequestTemplate template) {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            HttpServletRequest request = servletAttributes.getRequest();
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization != null && !authorization.isBlank()) {
                template.header(HttpHeaders.AUTHORIZATION, authorization);
            }
        }
    }
}
