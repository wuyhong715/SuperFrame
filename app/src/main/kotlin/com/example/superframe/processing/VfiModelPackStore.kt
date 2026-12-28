package com.example.superframe.processing

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

class VfiModelPackStore(private val context: Context) {
    private val directory = File(context.filesDir, "models/vfi").apply { mkdirs() }
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun activeModel(): InstalledVfiModel? {
        val selected = VfiModelCatalog.parse(preferences.getString(KEY_ACTIVE_MODEL, null))
        val candidate = selected ?: VfiModelCatalog.all.firstOrNull { spec ->
            File(directory, spec.fileName).isFile
        }
        return candidate?.let { spec ->
            File(directory, spec.fileName).takeIf { it.isFile && it.length() > 0L }
                ?.let { file -> InstalledVfiModel(spec, file) }
        }
    }

    fun status(): String = activeModel()?.let {
        "${it.spec.displayName} · ${it.file.length() / 1024 / 1024} MB"
    } ?: "未安装 VFI 部署包"

    fun installFromUri(
        uri: Uri,
        spec: VfiModelSpec,
        expectedSha256: String? = null,
    ): InstalledVfiModel {
        val displayName = context.contentResolver.query(uri, arrayOf("_display_name"), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        if (displayName != null && !displayName.lowercase().endsWith(".tflite")) {
            error("VFI 只能导入经过转换的 .tflite 部署包，原始 .pkl 不可直接使用")
        }
        val target = File(directory, spec.fileName)
        val temporary = File(directory, "${spec.fileName}.tmp")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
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
            } ?: error("无法读取 VFI 模型文件")

            validateLiteRtPack(temporary)

            val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (expectedSha256 != null && !actualSha256.equals(expectedSha256, ignoreCase = true)) {
                error("VFI 模型校验失败")
            }
            runCatching {
                Files.move(
                    temporary.toPath(),
                    target.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }.recoverCatching {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }.getOrElse { throw IllegalStateException("VFI 模型文件替换失败", it) }
            preferences.edit().putString(KEY_ACTIVE_MODEL, spec.id.value).apply()
            return InstalledVfiModel(spec, target)
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    fun selectModel(spec: VfiModelSpec): Boolean {
        val file = File(directory, spec.fileName)
        if (!file.isFile || file.length() <= 0L) return false
        preferences.edit().putString(KEY_ACTIVE_MODEL, spec.id.value).apply()
        return true
    }

    private fun validateLiteRtPack(file: File) {
        // FlatBuffer TensorFlow Lite models carry the TFL3 identifier at byte offset 4. This
        // rejects accidentally selected RIFE/IFRNet .pkl checkpoints before they reach LiteRT.
        FileInputStream(file).use { input ->
            val header = ByteArray(8)
            var offset = 0
            while (offset < header.size) {
                val read = input.read(header, offset, header.size - offset)
                if (read <= 0) break
                offset += read
            }
            check(offset == header.size && header.copyOfRange(4, 8).contentEquals("TFL3".toByteArray())) {
                "文件不是有效的 LiteRT TFLite 部署包，原始 checkpoint 不能直接导入"
            }
        }
    }

    companion object {
        private const val PREFERENCES_NAME = "superframe_vfi_models"
        private const val KEY_ACTIVE_MODEL = "active_vfi_model"
    }
}
