package io.github.sophanitkeo.editingapp.garmin

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/** One HTTP request. Bodies are small or empty: the Garmin API takes none. */
class HttpRequest(
    val method: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    /** The most response bytes to accept; more is an error. */
    val maxResponseBytes: Int = DEFAULT_MAX_RESPONSE_BYTES,
) {
    companion object {
        const val DEFAULT_MAX_RESPONSE_BYTES: Int = 4 * 1024 * 1024
    }
}

class HttpResponse(
    val code: Int,
    val body: ByteArray,
    /** Where a redirect points, if the response is one. */
    val location: String? = null,
) {
    val isSuccess: Boolean get() = code in 200..299
    val isRedirect: Boolean get() = code in 300..399 && location != null

    fun text(): String = body.toString(Charsets.UTF_8)
}

/** Sends HTTP requests. Never follows redirects itself, so credentials never go anywhere they weren't meant for. */
fun interface HttpTransport {
    /** Throws [IOException] when there's no answer, such as offline, and [ResponseTooBigException] past the limit. */
    fun execute(request: HttpRequest): HttpResponse
}

class ResponseTooBigException(limit: Int) : IOException("The response is bigger than $limit bytes")

/** [HttpTransport] over the platform's [HttpURLConnection], which uses HTTPS with the system's certificates. */
class UrlConnectionTransport(
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 60_000,
) : HttpTransport {

    override fun execute(request: HttpRequest): HttpResponse {
        val connection = URL(request.url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = request.method
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            request.headers.forEach { (name, value) -> connection.setRequestProperty(name, value) }
            if (request.method == "POST") {
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(0)
                connection.outputStream.close()
            }
            val code = connection.responseCode
            val stream = if (code >= 400) connection.errorStream else connection.inputStream
            val body = stream?.use { readLimited(it, request.maxResponseBytes) } ?: ByteArray(0)
            return HttpResponse(code, body, connection.getHeaderField("Location"))
        } finally {
            connection.disconnect()
        }
    }

    private fun readLimited(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            if (out.size() + count > limit) throw ResponseTooBigException(limit)
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }
}
