package community.goods.core.update

import android.content.Context
import android.content.pm.PackageManager
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class AndroidRelease(val code: Long, val name: String, val sha256: String, val size: Long)

class UpdateRepository(context: Context, baseUrl: String, private val installedCode: Long) {
    private val app = context.applicationContext
    private val endpoint = URI(baseUrl)
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()
    private val maxApkSize = 256L * 1024 * 1024

    suspend fun latest(host: String): AndroidRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url(host, "updates/android")).build()
        client.newCall(request).apply { timeout().timeout(8, TimeUnit.SECONDS) }.execute().use { response ->
            if (response.code() == 204) return@withContext null
            if (!response.isSuccessful) throw IOException("Update metadata unavailable")
            val body = response.body() ?: throw IOException("Update metadata is empty")
            val json = JSONObject(body.source().readByteArrayAtMost(4096).decodeToString())
            val code = json.getLong("version_code")
            if (code <= installedCode) return@withContext null
            val name = json.getString("version_name")
            val hash = json.getString("sha256")
            val size = json.getLong("size")
            if (!hash.matches(Regex("[0-9a-f]{64}")) || size !in 1..maxApkSize || name.length !in 1..100) {
                throw IOException("Invalid update metadata")
            }
            AndroidRelease(code, name, hash, size)
        }
    }

    suspend fun download(host: String, release: AndroidRelease): File = withContext(Dispatchers.IO) {
        val destination = File(app.cacheDir, "apk-updates").also { it.mkdirs() }
        val apk = File(destination, "goods-${release.code}-${release.sha256}.apk")
        if (apk.isFile && validDigest(apk, release)) {
            val accepted = runCatching { validatePackage(apk, release) }.isSuccess
            if (accepted) return@withContext apk
        }
        val partial = File.createTempFile("download-", ".apk", destination)
        try {
            val request = Request.Builder()
                .url(url(host, "updates/android/${release.code}/${release.sha256}.apk"))
                .build()
            client.newCall(request).apply { timeout().timeout(120, TimeUnit.SECONDS) }.execute().use { response ->
                if (!response.isSuccessful) throw IOException("Download unavailable")
                val body = response.body() ?: throw IOException("Download is empty")
                val declared = body.contentLength()
                if (declared >= 0 && declared != release.size) throw IOException("Incorrect update size")
                partial.outputStream().buffered().use { output ->
                    val input = body.byteStream()
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > release.size) throw IOException("Update exceeded expected size")
                        output.write(buffer, 0, read)
                    }
                }
            }
            if (!validDigest(partial, release)) throw IOException("Update file checksum did not match")
            validatePackage(partial, release)
            ensureActive()
            if (!partial.renameTo(apk)) throw IOException("Unable to save update")
            apk
        } finally {
            partial.delete()
        }
    }

    private fun url(host: String, path: String): String =
        URI(endpoint.scheme, null, host, endpoint.port, endpoint.path + path, null, null).toString()

    private fun validDigest(file: File, release: AndroidRelease): Boolean {
        if (file.length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val buffer = ByteArray(65536)
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == release.sha256
    }

    @Suppress("DEPRECATION")
    private fun validatePackage(file: File, release: AndroidRelease) {
        val manager = app.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = manager.getPackageArchiveInfo(file.absolutePath, flags)
            ?: throw IOException("Unable to read update package")
        val installed = manager.getPackageInfo(app.packageName, flags)
        val expected = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        val actual = archive.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        if (archive.packageName != app.packageName || archive.longVersionCode != release.code ||
            expected.isEmpty() || actual != expected
        ) {
            throw IOException("Update package identity did not match")
        }
    }

    private fun okio.BufferedSource.readByteArrayAtMost(limit: Long): ByteArray {
        if (request(limit + 1)) throw IOException("Update metadata is oversized")
        return readByteArray()
    }
}
