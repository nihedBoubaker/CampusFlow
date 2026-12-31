package com.campusflow.common.feign;

import com.campusflow.common.exception.RemoteBadRequestException;
import com.campusflow.common.exception.RemoteConflictException;
import com.campusflow.common.exception.RemoteForbiddenException;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.exception.RemoteServiceUnavailableException;
import com.campusflow.common.exception.RemoteUnauthorizedException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.springframework.stereotype.Component;

@Component
public class CampusflowFeignErrorDecoder implements ErrorDecoder {

    private final ObjectMapper objectMapper;

    public CampusflowFeignErrorDecoder(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    // Traduit le code HTTP renvoyé par un service distant en exception métier locale (Remote*Exception).
    // GlobalExceptionHandler transforme ensuite ces exceptions en réponse ApiError cohérente pour le client.
    public Exception decode(String methodKey, Response response) {
        int status = response.status();
        String message = extractMessage(response, methodKey);
        return switch (status) {
            case 400 -> new RemoteBadRequestException(message);
            case 401 -> new RemoteUnauthorizedException(message);
            case 403 -> new RemoteForbiddenException(message);
            case 404 -> new RemoteResourceNotFoundException(message);
            case 409 -> new RemoteConflictException(message);
            default -> {
                if (status >= 400 && status < 500) {
                    yield new RemoteBadRequestException(message);
                }
                yield new RemoteServiceUnavailableException("Downstream service call failed (" + methodKey + "): " + message);
            }
        };
    }

    // Récupère le champ "message" du corps JSON d'erreur distant, avec un repli si le corps est vide ou illisible.
    private String extractMessage(Response response, String methodKey) {
        String fallback = "Remote call '" + methodKey + "' failed with status " + response.status();
        if (response.body() == null) {
            return fallback;
        }
        try (var reader = response.body().asReader(java.nio.charset.StandardCharsets.UTF_8)) {
            String body = readerToString(reader);
            if (body.isBlank()) {
                return fallback;
            }
            try {
                JsonNode node = objectMapper.readTree(body);
                if (node.hasNonNull("message")) {
                    return node.get("message").asText();
                }
                return node.toString();
            } catch (Exception ignored) {
                return body.length() > 300 ? body.substring(0, 300) : body;
            }
        } catch (Exception ex) {
            return fallback;
        }
    }

    private String readerToString(java.io.Reader reader) throws java.io.IOException {
        StringBuilder builder = new StringBuilder();
        char[] buffer = new char[1024];
        int read;
        while ((read = reader.read(buffer)) != -1) {
            builder.append(buffer, 0, read);
        }
        return builder.toString();
    }
}
