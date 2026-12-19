package com.osraworm.data.download

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/**
 * Resumable file downloader for large model files.
 *
 * How resume works: bytes already fetched sit in `<name>.part`. Every new
 * attempt sends a `Range: bytes=<size>-` header, so the server continues
 * from where the connection died. If the server ignores the range (HTTP 200
 * instead of 206), the partial file is discarded and the download restarts.
 * Network drops retry automatically with backoff, up to [maxAttempts].
 *
 * Progress is reported as (downloadedBytes, totalBytes); totalBytes is -1
 * when the server does not send a length.
 */
class ModelDownloader(
    private val maxAttempts: Int = 8,
) {

    companion object {
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000
        private const val BUFFER_SIZE = 256 * 1024
    }

    /**
     * Downloads [url] into [dest], resuming any previous partial attempt.
     * Suspends until the file is complete; safe to call again after failure.
     */
    suspend fun download(
        url: String,
        dest: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            dest.parentFile?.mkdirs()
            val part = File(dest.parentFile, dest.name + ".part")
            var attempt = 0
            while (true) {
                attempt++
                try {
                    downloadOnce(url, dest, part, onProgress)
                    break
                } catch (e: IOException) {
                    Log.w("ModelDownloader", "attempt $attempt failed: ${e.message}")
                    if (attempt >= maxAttempts) throw e
                    delay(2_000L * attempt)   // linear backoff: the network may come back
                }
            }
        }
    }

    private fun downloadOnce(
        url: String,
        dest: File,
        part: File,
        onProgress: (Long, Long) -> Unit,
    ) {
        val existing = if (part.exists()) part.length() else 0L
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.instanceFollowRedirects = true
            if (existing > 0) conn.setRequestProperty("Range", "bytes=$existing-")
            conn.connect()

            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                throw IOException("HTTP $code for $url")
            }

            // 200 after a Range request means the server ignored the range.
            val resumeFrom = if (code == HttpURLConnection.HTTP_PARTIAL) existing else 0L
            if (resumeFrom == 0L && part.exists()) part.delete()

            val total = if (conn.contentLength >= 0) conn.contentLength + resumeFrom else -1L
            if (resumeFrom > 0) Log.i("ModelDownloader", "resuming from byte $resumeFrom")

            FileOutputStream(part, resumeFrom > 0).use { out ->
                conn.inputStream.use { input ->
                    val buffer = ByteArray(BUFFER_SIZE)
                    var downloaded = resumeFrom
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        out.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, total)
                    }
                }
            }

            // Sanity check before we call it done.
            if (total > 0 && part.length() != total) {
                throw IOException("incomplete download: ${part.length()} of $total bytes")
            }
            if (!part.renameTo(dest)) {
                // renameTo can fail across mount points; fall back to a copy.
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        } finally {
            conn.disconnect()
        }
    }
}
