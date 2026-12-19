package dev.maharshpatel.pframe.core.net

import dev.maharshpatel.pframe.core.log.Log
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

/**
 * Logs each request's method, path (never host, query or headers), status and duration
 * (F00 section 7). Failures are logged with the exception class only.
 */
class LoggingInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val path = request.url.encodedPath
        val start = System.nanoTime()
        try {
            val response = chain.proceed(request)
            Log.d(TAG, "${request.method} $path -> ${response.code} (${elapsedMs(start)} ms)")
            return response
        } catch (e: IOException) {
            Log.d(TAG, "${request.method} $path failed: ${e.javaClass.simpleName} (${elapsedMs(start)} ms)")
            throw e
        }
    }

    private fun elapsedMs(start: Long): Long = (System.nanoTime() - start) / 1_000_000

    private companion object {
        const val TAG = "Http"
    }
}
