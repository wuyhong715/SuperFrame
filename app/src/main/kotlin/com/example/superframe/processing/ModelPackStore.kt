package com.example.superframe.processing

import android.content.Context
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Keeps model files outside the APK. A signed model catalog and download UI can be added without
 * changing the capture or inference interfaces.
 */
class ModelPackStore(private val context: Context) {
    private val directory = File(context.filesDir, "models").apply { mkdirs() }
    private val modelFile = File(directory, "superframe-sr-vfi.tflite")

    fun activeModel(): File? = modelFile.takeIf { it.isFile && it.length() > 0L }

    fun status(): String = activeModel()?.let { "已安装 · ${it.length() / 1024 / 1024} MB" }
        ?: "未安装模型包"

    /** Installs a user-provided model atomically after an optional SHA-256 check. */
    fun installFromUri(uri: Uri, expectedSha256: String? = null): File {
        val temporary = File(directory, "${modelFile.name}.tmp")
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

        val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        if (expectedSha256 != null && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
            temporary.delete()
            error("模型校验失败")
        }
        runCatching {
            Files.move(
                temporary.toPath(),
                modelFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.recoverCatching {
            Files.move(
                temporary.toPath(),
                modelFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }.getOrElse { throw IllegalStateException("模型文件替换失败", it) }
        return modelFile
    }
}
