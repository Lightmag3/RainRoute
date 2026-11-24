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
        response(422, "invalid_input", "필수 항목과 입력 범위를 확인해 주세요.", request)

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun json(request: HttpServletRequest) = response(400, "malformed_json", "JSON 필드와 자료형을 확인해 주세요.", request)

    @ExceptionHandler(MissingServletRequestParameterException::class, MethodArgumentTypeMismatchException::class)
    fun query(request: HttpServletRequest) = response(400, "invalid_query", "검색 파라미터를 확인해 주세요.", request)

    @ExceptionHandler(NoResourceFoundException::class)
    fun missing(request: HttpServletRequest) = response(404, "not_found", "요청한 경로가 없습니다.", request)

    @ExceptionHandler(HttpMediaTypeNotSupportedException::class)
    fun media(request: HttpServletRequest) = response(415, "unsupported_media_type", "Content-Type을 확인해 주세요.", request)

    @ExceptionHandler(HttpRequestMethodNotSupportedException::class)
    fun method(request: HttpServletRequest) = response(405, "method_not_allowed", "지원하지 않는 HTTP 메서드입니다.", request)

    @ExceptionHandler(Exception::class)
    fun unknown(request: HttpServletRequest) = response(500, "internal_error", "서버 처리 중 오류가 발생했습니다.", request)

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
