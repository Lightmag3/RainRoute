package kr.rainroute.infrastructure.http

import java.io.IOException
import java.io.OutputStream
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionStage
import java.util.concurrent.Flow
import kr.rainroute.common.exception.ApiException

internal class LimitedBodySubscriber(
    private val limit: Int,
    private val destination: OutputStream,
) : HttpResponse.BodySubscriber<Unit> {
    private val body = CompletableFuture<Unit>()
    private val chunk = ByteArray(16_384)
    private var received = 0
    @Volatile private var subscription: Flow.Subscription? = null

    init { require(limit >= 0) { "Response limit must be nonnegative" } }

    override fun getBody(): CompletionStage<Unit> = body

    override fun onSubscribe(value: Flow.Subscription) {
        subscription = value
        if (body.isDone) value.cancel() else value.request(1)
    }

    override fun onNext(buffers: List<ByteBuffer>) {
        if (body.isDone) { subscription?.cancel(); return }
        try {
            for (buffer in buffers) {
                val length = buffer.remaining()
                if (length > limit - received) {
                    throw ApiException(502, "provider_response_size", "The data provider returned an invalid response size.")
                }
                while (buffer.hasRemaining()) {
                    val size = minOf(buffer.remaining(), chunk.size)
                    buffer.get(chunk, 0, size)
                    destination.write(chunk, 0, size)
                }
                received += length
            }
        } catch (error: ApiException) {
            fail(error)
            return
        } catch (error: IOException) {
            fail(error)
            return
        }
        subscription?.request(1)
    }

    private fun fail(error: Exception) {
        body.completeExceptionally(error)
        subscription?.cancel()
    }

    override fun onError(failure: Throwable) { body.completeExceptionally(failure) }
    override fun onComplete() { body.complete(Unit) }

    fun cancel() {
        body.cancel(false)
        subscription?.cancel()
    }
}
