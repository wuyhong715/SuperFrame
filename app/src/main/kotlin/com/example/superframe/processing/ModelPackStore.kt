package com.example.superframe.processing

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

/**
 * Keeps model files outside the APK. Download metadata is pinned in P0ModelDownloadCatalog and
 * model files are installed only after archive and FlatBuffer validation.
 */
class ModelPackStore(private val context: Context) {
    private val directory = File(context.filesDir, "models/p0").apply { mkdirs() }
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun activeModel(): InstalledModel? {
        val selected = P0ModelCatalog.parse(preferences.getString(KEY_ACTIVE_MODEL, null))
        val candidate = selected ?: P0ModelCatalog.all.firstOrNull { spec ->
            File(directory, spec.fileName).isFile
        }
        return candidate?.let { spec ->
            File(directory, spec.fileName).takeIf { it.isFile && it.length() > 0L }
                ?.let { file -> InstalledModel(spec, file) }
        }
    }

    fun status(): String = activeModel()?.let { "${it.spec.displayName} · ${it.file.length() / 1024 / 1024} MB" }
        ?: "未安装 P0 模型包"

    /** Installs a user-provided model atomically after an optional SHA-256 check. */
    fun installFromUri(
        uri: Uri,
        spec: P0ModelSpec,
        expectedSha256: String? = null,
    ): InstalledModel {
        val target = File(directory, spec.fileName)
        val temporary = File(directory, "${spec.fileName}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        context.contentResolver.openInputStream(uri)?.use { input ->
            temporary.outputStream().use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    digest.update(buffer, 0, read)
                    output.write(buffer, 0, read)
                }
            }
        } ?: error("无法读取模型文件")

        try {
            validateLiteRtPack(temporary)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }

        val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        if (expectedSha256 != null && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
            temporary.delete()
            error("模型校验失败")
        }
        runCatching {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.recoverCatching {
            Files.move(
                temporary.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse { throw IllegalStateException("模型文件替换失败", it) }
        preferences.edit().putString(KEY_ACTIVE_MODEL, spec.id.value).apply()
        return InstalledModel(spec, target)
    }

    fun selectModel(spec: P0ModelSpec): Boolean {
        val file = File(directory, spec.fileName)
        if (!file.isFile || file.length() <= 0L) return false
        preferences.edit().putString(KEY_ACTIVE_MODEL, spec.id.value).apply()
        return true
    }

    /** Downloads a pinned Qualcomm AI Hub archive and installs its TFLite entry atomically. */
    fun download(
        spec: P0ModelSpec,
        onProgress: (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): InstalledModel {
        val downloadSpec = P0ModelDownloadCatalog.get(spec.id)
        require(downloadSpec.url.startsWith("https://")) { "模型下载地址必须使用 HTTPS" }
        val archive = File(directory, ".${spec.fileName}.zip.tmp")
        val temporary = File(directory, ".${spec.fileName}.tmp")
        val connection = (URL(downloadSpec.url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 15_000
            readTimeout = 60_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/zip, application/octet-stream")
        }
        try {
            check(connection.responseCode in 200..299) {
                "模型下载失败，HTTP ${connection.responseCode}"
            }
            check(connection.url.protocol == "https" && connection.url.host == ALLOWED_DOWNLOAD_HOST) {
                "模型下载重定向到不受信任地址"
            }
            val totalBytes = connection.contentLengthLong
            check(totalBytes in 1..MAX_ARCHIVE_BYTES) { "模型压缩包大小异常" }
            val digest = MessageDigest.getInstance("SHA-256")
            connection.inputStream.use { input ->
                FileOutputStream(archive).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        downloaded += read
                        onProgress(downloaded, totalBytes)
                    }
                }
            }
            val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            check(actualSha256.equals(downloadSpec.archiveSha256, ignoreCase = true)) {
                "模型压缩包校验失败"
            }
            extractModel(archive, temporary, downloadSpec.archiveEntry)
            validateLiteRtPack(temporary)
            moveIntoPlace(temporary, File(directory, spec.fileName))
            preferences.edit().putString(KEY_ACTIVE_MODEL, spec.id.value).apply()
            return InstalledModel(spec, File(directory, spec.fileName))
        } finally {
            connection.disconnect()
            archive.delete()
            temporary.delete()
        }
    }

    private fun extractModel(archive: File, target: File, expectedEntry: String) {
        var found = false
        ZipInputStream(FileInputStream(archive)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name
                check(!name.startsWith("/") && !name.contains("../") && !name.contains("\\")) {
                    "模型压缩包包含不安全路径"
                }
                if (!entry.isDirectory && name == expectedEntry) {
                    FileOutputStream(target).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var extracted = 0L
                        while (true) {
                            val read = zip.read(buffer)
                            if (read <= 0) break
                            extracted += read
                            check(extracted <= MAX_MODEL_BYTES) { "模型文件大小异常" }
                            output.write(buffer, 0, read)
                        }
                    }
                    found = true
                    break
                }
                zip.closeEntry()
            }
        }
        check(found && target.isFile && target.length() > 0L) { "压缩包中没有目标模型文件" }
    }

    private fun moveIntoPlace(source: File, target: File) {
        runCatching {
            Files.move(
                source.toPath(),
                target.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.recoverCatching {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }.getOrElse { throw IllegalStateException("模型文件替换失败", it) }
    }

    private fun validateLiteRtPack(file: File) {
        FileInputStream(file).use { input ->
            val header = ByteArray(8)
            var offset = 0
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read <= 0) break
                offset += read
            }
            check(offset == header.size && header.copyOfRange(4, 8).contentEquals("TFL3".toByteArray())) {
                "文件不是有效的 LiteRT TFLite 部署包"
            }
        }
    }

    companion object {
        private const val PREFERENCES_NAME = "superframe_models"
        private const val KEY_ACTIVE_MODEL = "active_p0_model"
        private const val MAX_ARCHIVE_BYTES = 20L * 1024 * 1024
        private const val MAX_MODEL_BYTES = 10L * 1024 * 1024
        private const val ALLOWED_DOWNLOAD_HOST = "qaihub-public-assets.s3.us-west-2.amazonaws.com"
    }
}
