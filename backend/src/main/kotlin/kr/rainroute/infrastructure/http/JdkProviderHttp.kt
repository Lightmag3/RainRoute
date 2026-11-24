package kr.rainroute.infrastructure.http

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpTimeoutException
import java.time.Duration
import java.util.concurrent.*
import kr.rainroute.common.config.ApiProperties
import kr.rainroute.common.exception.ApiException
import org.springframework.stereotype.Component

@Component
class JdkProviderHttp(properties: ApiProperties) : ProviderHttp {
    private val timeout = Duration.ofSeconds(properties.requestTimeoutSeconds.coerceIn(1, 120).toLong())
    private val client = HttpClient.newBuilder().connectTimeout(timeout).followRedirects(HttpClient.Redirect.NEVER).build()

    override fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        receive(base, params, headers, LimitedBodySubscriber(maxBytes, output))
        return output.toByteArray()
    }

    override fun getTo(base: String, params: Map<String, *>, maxBytes: Int, destination: OutputStream) {
        receive(base, params, emptyMap(), LimitedBodySubscriber(maxBytes, destination))
    }

    private fun receive(
        base: String,
        params: Map<String, *>,
        headers: Map<String, String>,
        body: LimitedBodySubscriber,
    ) {
        val query = params.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value.toString())}" }
        var pending: CompletableFuture<HttpResponse<Unit>>? = null
        try {
            val request = HttpRequest.newBuilder(URI.create("$base?$query")).timeout(timeout).GET()
            headers.forEach { (name, value) -> request.header(name, value) }
            pending = client.sendAsync(request.build()) { info -> checkStatus(info.statusCode()); body }
            pending.get(timeout.toMillis(), TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            body.cancel(); pending?.cancel(true)
            throw timedOut()
        } catch (_: InterruptedException) {
            body.cancel(); pending?.cancel(true)
            Thread.currentThread().interrupt()
            throw ApiException(503, "provider_interrupted", "제공자 연결이 중단되었습니다.")
        } catch (error: ExecutionException) {
            body.cancel()
            var cause = error.cause
            while (cause is CompletionException && cause.cause != null) cause = cause.cause
            if (cause is ApiException) throw cause
            if (cause is HttpTimeoutException) throw timedOut()
            throw ApiException(503, "provider_network_error", "네트워크 연결 상태를 확인해 주세요.")
        }
    }

    private fun checkStatus(status: Int) {
        if (status == 401 || status == 403) throw ApiException(502, "provider_auth_error", "제공자 API 키와 사용 권한을 확인해 주세요.")
        if (status == 429) throw ApiException(503, "provider_quota", "제공자 API 호출 한도를 초과했습니다.")
        if (status !in 200..299) throw ApiException(502, "provider_error", "제공자 응답 오류입니다. 잠시 후 다시 시도해 주세요.")
    }

    private fun timedOut() = ApiException(504, "provider_timeout", "제공자 응답이 지연되고 있습니다.")
    private fun encode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8)
}
