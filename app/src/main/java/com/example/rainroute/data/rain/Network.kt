package com.example.rainroute.data.rain

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

// Blocking HTTP GET. Call it from Dispatchers.IO.
internal object Network {
    private const val MAX_BYTES = 32_000_000

    fun get(base: String, params: Map<String, String>, kakaoKey: String? = null): ByteArray {
        val query = params.entries.joinToString("&") {
            "${it.key}=${URLEncoder.encode(it.value, "UTF-8")}"
        }
        var connection: HttpURLConnection? = null
        try {
            connection = URL("$base?$query").openConnection() as HttpURLConnection
            connection.connectTimeout = 15000
            connection.readTimeout = 45000
            if (kakaoKey != null) {
                connection.setRequestProperty("Authorization", "KakaoAK $kakaoKey")
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                // The URL is left out on purpose: it can contain an API key.
                throw RainRouteException("${URL(base).host} 서버에서 오류가 발생했습니다 (HTTP $status).")
            }
            return connection.inputStream.use { stream ->
                val result = ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    val count = stream.read(buffer)
                    if (count < 0) break
                    if (result.size() + count > MAX_BYTES) {
                        throw RainRouteException("서버 응답이 너무 큽니다.")
                    }
                    result.write(buffer, 0, count)
                }
                result.toByteArray()
            }
        } catch (e: IOException) {
            throw RainRouteException("네트워크에 문제가 있습니다. 연결을 확인하고 다시 시도해 주세요.")
        } finally {
            connection?.disconnect()
        }
    }
}
