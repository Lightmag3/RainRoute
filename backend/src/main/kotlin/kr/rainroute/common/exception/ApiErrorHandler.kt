package kr.rainroute.common.exception

import jakarta.servlet.http.HttpServletRequest
import java.util.UUID
import org.springframework.http.CacheControl
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.HttpMediaTypeNotSupportedException
import org.springframework.web.HttpRequestMethodNotSupportedException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException
import org.springframework.web.servlet.resource.NoResourceFoundException

@RestControllerAdvice
class ApiErrorHandler {
    @ExceptionHandler(ApiException::class)
    fun domain(error: ApiException, request: HttpServletRequest) =
        response(error.status, error.code, error.message.orEmpty(), request)

    @ExceptionHandler(MethodArgumentNotValidException::class, HandlerMethodValidationException::class)
    fun validation(request: HttpServletRequest) =
        response(422, "invalid_input", "Check the required fields and input ranges.", request)

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun json(request: HttpServletRequest) = response(400, "malformed_json", "Check the JSON fields and data types.", request)

    @ExceptionHandler(MissingServletRequestParameterException::class, MethodArgumentTypeMismatchException::class)
    fun query(request: HttpServletRequest) = response(400, "invalid_query", "Check the query parameters.", request)

    @ExceptionHandler(NoResourceFoundException::class)
    fun missing(request: HttpServletRequest) = response(404, "not_found", "The requested resource was not found.", request)

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun media(request: HttpServletRequest) = response(415, "unsupported_media_type", "Check the Content-Type header.", request)

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun method(request: HttpServletRequest) = response(405, "method_not_allowed", "Unsupported HTTP method.", request)

    @ExceptionHandler(Exception::class)
    fun unknown(request: HttpServletRequest) = response(500, "internal_error", "The server could not process the request.", request)

    private fun response(status: Int, code: String, detail: String, request: HttpServletRequest): ResponseEntity<Map<String, Any>> {
        val id = UUID.randomUUID().toString()
        val body = mapOf<String, Any>(
            "type" to "urn:rainroute:problem:$code", "status" to status, "code" to code,
            "detail" to detail, "instance" to request.requestURI, "request_id" to id, "errors" to emptyList<String>(),
        )
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_PROBLEM_JSON)
            .cacheControl(CacheControl.noStore()).header("X-Request-Id", id).body(body)
    }
}
