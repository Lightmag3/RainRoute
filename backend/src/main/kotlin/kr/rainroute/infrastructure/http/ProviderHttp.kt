package kr.rainroute.infrastructure.http

import java.io.OutputStream
import java.time.Duration

fun interface ProviderHttp {
    fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray

    fun getTo(
        base: String,
        params: Map<String, *>,
        maxBytes: Int,
        destination: OutputStream,
        timeout: Duration? = null,
    ) {
        destination.write(get(base, params, emptyMap(), maxBytes))
    }
}
