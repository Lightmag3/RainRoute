package kr.rainroute.common.config

import jakarta.servlet.FilterChain
import jakarta.servlet.ReadListener
import jakarta.servlet.ServletInputStream
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletRequestWrapper
import jakarta.servlet.http.HttpServletResponse
import java.io.BufferedReader
import java.io.ByteArrayInputStream
import java.io.InputStreamReader
import org.springframework.stereotype.Component
import org.springframework.web.filter.OncePerRequestFilter
import tools.jackson.databind.ObjectMapper

@Component
class RequestBodyFilter(private val json: ObjectMapper) : OncePerRequestFilter() {
    override fun doFilterInternal(request: HttpServletRequest, response: HttpServletResponse, chain: FilterChain) {
        response.setHeader("Cache-Control", "no-store")
        if (request.method !in setOf("POST", "PUT", "PATCH")) {
            chain.doFilter(request, response)
            return
        }
        val body = request.inputStream.readNBytes(8_000_001)
        if (body.size > 8_000_000) {
            response.status = 413
            response.contentType = "application/problem+json"
            response.characterEncoding = "UTF-8"
            response.outputStream.write(json.writeValueAsBytes(mapOf(
                "status" to 413, "code" to "body_too_large", "detail" to "The request must not exceed 8 MB.",
            )))
            return
        }
        chain.doFilter(BodyRequest(request, body), response)
    }

    private class BodyRequest(request: HttpServletRequest, private val body: ByteArray) : HttpServletRequestWrapper(request) {
        override fun getInputStream(): ServletInputStream {
            val stream = ByteArrayInputStream(body)
            return object : ServletInputStream() {
                override fun read(): Int = stream.read()
                override fun read(bytes: ByteArray, offset: Int, length: Int): Int = stream.read(bytes, offset, length)
                override fun isFinished(): Boolean = stream.available() == 0
                override fun isReady(): Boolean = true
                override fun setReadListener(listener: ReadListener) { throw UnsupportedOperationException() }
            }
        }

        override fun getReader(): BufferedReader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8))
    }
}
