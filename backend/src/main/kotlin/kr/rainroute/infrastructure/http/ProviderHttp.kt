package kr.rainroute.infrastructure.http

import java.io.OutputStream

fun interface ProviderHttp {
    fun get(base: String, params: Map<String, *>, headers: Map<String, String>, maxBytes: Int): ByteArray

    fun getTo(base: String, params: Map<String, *>, maxBytes: Int, destination: OutputStream) {
        destination.write(get(base, params, emptyMap(), maxBytes))
    }
}
