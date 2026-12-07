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
    private val defaultTimeout = properties.providerTimeout
    private val client = HttpClient.newBuilder().connectTimeout(defaultTimeout).followRedirects(HttpClient.Redirect.NEVER).build()

    override fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        receive(base, params, headers, LimitedBodySubscriber(maxBytes, output))
        return output.toByteArray()
    }

    override fun getTo(
        base: String,
        params: Map<String, *>,
        maxBytes: Int,
        destination: OutputStream,
        timeout: Duration?,
    ) {
        receive(base, params, emptyMap(), LimitedBodySubscriber(maxBytes, destination), timeout ?: defaultTimeout)
    }

    private fun receive(
        base: String,
        params: Map<String, *>,
        headers: Map<String, String>,
        body: LimitedBodySubscriber,
        timeout: Duration = defaultTimeout,
    ) {
        val query = params.entries.joinToString("&") { "${encode(it.key)}=${encode(it.value.toString())}" }
        var pending: CompletableFuture<HttpResponse<Unit>>? = null
        try {
            val request = HttpRequest.newBuilder(URI.create("$base?$query")).timeout(timeout).GET()
            headers.forEach { (name, value) -> request.header(name, value) }
            pending = client.sendAsync(request.build()) { info -> checkStatus(info.statusCode()); body }
            pending.get(timeout.toNanos(), TimeUnit.NANOSECONDS)
        } catch (_: TimeoutException) {
            body.cancel(); pending?.cancel(true)
            throw timedOut()
        } catch (_: InterruptedException) {
            body.cancel(); pending?.cancel(true)
            Thread.currentThread().interrupt()
            throw ApiException(503, "provider_interrupted", "The connection to the data provider was interrupted.")
        } catch (error: ExecutionException) {
            body.cancel()
            var cause = error.cause
            while (cause is CompletionException && cause.cause != null) cause = cause.cause
            if (cause is ApiException) throw cause
            if (cause is HttpTimeoutException) throw timedOut()
            throw ApiException(503, "provider_network_error", "Check the connection to the data provider.")
        }
    }

    private fun checkStatus(status: Int) {
        if (status == 401 || status == 403) throw ApiException(502, "provider_auth_error", "Check the data provider API key and permissions.")
        if (status == 429) throw ApiException(503, "provider_quota", "The data provider request limit was reached.")
        if (status !in 200..299) {
            throw ApiException(502, "provider_error", "The data provider returned an error. Try again later.", upstreamStatus = status)
        }
    }

    private fun timedOut() = ApiException(504, "provider_timeout", "The data provider timed out.")
    private fun encode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8)
}
