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

    companion object {
        private const val PREFERENCES_NAME = "superframe_models"
        private const val KEY_ACTIVE_MODEL = "active_p0_model"
    }
}
