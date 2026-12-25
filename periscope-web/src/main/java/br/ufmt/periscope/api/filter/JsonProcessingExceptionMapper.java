package br.ufmt.periscope.api.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import jakarta.annotation.Priority;
import jakarta.ws.rs.Priorities;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.ext.ExceptionMapper;
import jakarta.ws.rs.ext.Provider;

/**
 * Maps Jackson parse/mapping failures to HTTP 400 (never 500 / stacktrace).
 */
@Provider
@Priority(Priorities.USER)
public class JsonProcessingExceptionMapper implements ExceptionMapper<JsonProcessingException> {

    @Override
    public Response toResponse(JsonProcessingException exception) {
        return ApiExceptionMapper.invalidJsonResponse(exception);
    }
}
