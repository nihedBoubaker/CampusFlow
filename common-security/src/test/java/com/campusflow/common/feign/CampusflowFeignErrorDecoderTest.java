package com.campusflow.common.feign;

import com.campusflow.common.exception.RemoteBadRequestException;
import com.campusflow.common.exception.RemoteConflictException;
import com.campusflow.common.exception.RemoteForbiddenException;
import com.campusflow.common.exception.RemoteResourceNotFoundException;
import com.campusflow.common.exception.RemoteServiceUnavailableException;
import com.campusflow.common.exception.RemoteUnauthorizedException;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.Request;
import feign.Response;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CampusflowFeignErrorDecoderTest {

    private final CampusflowFeignErrorDecoder decoder = new CampusflowFeignErrorDecoder(new ObjectMapper());

    private Response response(int status, String body) {
        Request request = Request.create(Request.HttpMethod.GET, "/api/resource", Map.of(), null, StandardCharsets.UTF_8, null);
        return Response.builder()
                .status(status)
                .reason("reason")
                .request(request)
                .headers(Map.of("Content-Type", List.of("application/json")))
                .body(body, StandardCharsets.UTF_8)
                .build();
    }

    @Test
    void mapsClientErrorsToRemoteExceptionsWithMessageFromJsonBody() {
        Exception badRequest = decoder.decode("StudentClient#get(Long)", response(400, "{\"message\":\"Group does not exist\"}"));
        assertInstanceOf(RemoteBadRequestException.class, badRequest);
        assertEquals("Group does not exist", badRequest.getMessage());

        Exception unauthorized = decoder.decode("StudentClient#get(Long)", response(401, "{\"message\":\"Authentication required\"}"));
        assertInstanceOf(RemoteUnauthorizedException.class, unauthorized);
        assertEquals("Authentication required", unauthorized.getMessage());

        Exception forbidden = decoder.decode("StudentClient#get(Long)", response(403, "{\"message\":\"Access denied\"}"));
        assertInstanceOf(RemoteForbiddenException.class, forbidden);
        assertEquals("Access denied", forbidden.getMessage());

        Exception notFound = decoder.decode("StudentClient#get(Long)", response(404, "{\"message\":\"Student not found with id 99\"}"));
        assertInstanceOf(RemoteResourceNotFoundException.class, notFound);
        assertEquals("Student not found with id 99", notFound.getMessage());

        Exception conflict = decoder.decode("StudentClient#create(StudentRequest)", response(409, "{\"message\":\"Email already in use\"}"));
        assertInstanceOf(RemoteConflictException.class, conflict);
        assertEquals("Email already in use", conflict.getMessage());
    }

    @Test
    void mapsOtherClientStatusesToRemoteBadRequest() {
        Exception exception = decoder.decode("StudentClient#get(Long)", response(418, "{\"message\":\"I am a teapot\"}"));
        assertInstanceOf(RemoteBadRequestException.class, exception);
        assertEquals("I am a teapot", exception.getMessage());
    }

    @Test
    void mapsServerErrorsToRemoteServiceUnavailable() {
        Exception exception = decoder.decode("AcademicClient#getSession(Long)", response(503, "{\"message\":\"Down\"}"));
        assertInstanceOf(RemoteServiceUnavailableException.class, exception);
        assertTrue(exception.getMessage().contains("AcademicClient#getSession(Long)"));
        assertTrue(exception.getMessage().contains("Down"));

        Exception internal = decoder.decode("AcademicClient#getSession(Long)", response(500, ""));
        assertInstanceOf(RemoteServiceUnavailableException.class, internal);
        assertTrue(internal.getMessage().contains("status 500"));
    }

    @Test
    void fallsBackToRawBodyWhenJsonHasNoMessage() {
        Exception exception = decoder.decode("StudentClient#get(Long)", response(400, "plain error text"));
        assertInstanceOf(RemoteBadRequestException.class, exception);
        assertEquals("plain error text", exception.getMessage());
    }

    @Test
    void fallsBackToGenericMessageWhenBodyIsEmptyOrMissing() {
        Exception blank = decoder.decode("StudentClient#get(Long)", response(404, ""));
        assertInstanceOf(RemoteResourceNotFoundException.class, blank);
        assertTrue(blank.getMessage().contains("Remote call 'StudentClient#get(Long)' failed with status 404"));

        Request request = Request.create(Request.HttpMethod.GET, "/api/resource", Map.of(), null, StandardCharsets.UTF_8, null);
        Response withoutBody = Response.builder()
                .status(404)
                .reason("Not Found")
                .request(request)
                .headers(Map.of())
                .build();
        Exception missing = decoder.decode("StudentClient#get(Long)", withoutBody);
        assertInstanceOf(RemoteResourceNotFoundException.class, missing);
        assertTrue(missing.getMessage().contains("status 404"));
    }
}
