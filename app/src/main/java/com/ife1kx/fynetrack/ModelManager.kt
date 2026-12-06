package com.ife1kx.fynetrack

import android.content.Context
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

sealed class ModelState {
    data object Checking : ModelState()
    data object NotDownloaded : ModelState()
    data class Downloading(val progress: Float, val downloaded: Long, val total: Long) : ModelState()
    data object Verifying : ModelState()
    data object Ready : ModelState()
    data class Failed(val message: String) : ModelState()
}

class ModelManager(context: Context) {
    private val modelFile = File(context.filesDir, "models/qwen3-0.6b-q8_0.gguf")
    @Volatile private var cancelled = false
    val localModelPath: String get() = modelFile.absolutePath
    private val expectedBytes = 639_446_688L
    private val sha256 = "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031"
    private val url = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q8_0.gguf"

    fun currentState(): ModelState = if (modelFile.exists()) ModelState.Checking else ModelState.NotDownloaded

    suspend fun verifyExisting(): ModelState = withContext(Dispatchers.IO) {
        if (!modelFile.exists()) return@withContext ModelState.NotDownloaded
        if (modelFile.length() != expectedBytes) {
            modelFile.delete()
            return@withContext ModelState.NotDownloaded
        }
        val digest = sha256(modelFile)
        if (digest.equals(sha256, true)) ModelState.Ready else {
            modelFile.delete()
            ModelState.NotDownloaded
        }
    }

    fun cancel() {
        cancelled = true
    }

    fun delete() {
        cancelled = true
        runCatching { modelFile.delete() }
        runCatching { File(modelFile.parentFile, "${modelFile.name}.part").delete() }
    }

    suspend fun download(onProgress: (ModelState) -> Unit) = withContext(Dispatchers.IO) {
        cancelled = false
        modelFile.parentFile?.mkdirs()
        val temp = File(modelFile.parentFile, "${modelFile.name}.part")
        var connection: HttpURLConnection? = null
        try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 60_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "FyneTrack-Android")
            }
            connection.connect()
            if (connection.responseCode !in 200..299) error("Сервер вернул HTTP ${connection.responseCode}")
            val contentLength = connection.getHeaderFieldLong("Content-Length", -1L)
            if (contentLength > 0 && contentLength != expectedBytes) {
                error("Сервер вернул неожиданный размер модели: $contentLength байт")
            }
            connection.inputStream.use { input ->
                temp.outputStream().buffered(1024 * 1024).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var downloaded = 0L
                    while (true) {
                        if (cancelled) throw InterruptedException("Загрузка отменена")
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        withContext(Dispatchers.Main) {
                            onProgress(ModelState.Downloading(
                                (downloaded.toFloat() / expectedBytes).coerceIn(0f, 1f),
                                downloaded,
                                expectedBytes
                            ))
                        }
                    }
                }
            }
            if (temp.length() != expectedBytes) error("Размер модели не совпал: ${temp.length()} байт")
            withContext(Dispatchers.Main) { onProgress(ModelState.Verifying) }
            val actual = sha256(temp)
            if (!actual.equals(sha256, true)) error("SHA-256 модели не совпал. Файл удалён.")
            if (!temp.renameTo(modelFile)) {
                temp.copyTo(modelFile, overwrite = true)
                temp.delete()
            }
            withContext(Dispatchers.Main) { onProgress(ModelState.Ready) }
        } catch (e: InterruptedException) {
            temp.delete()
            withContext(Dispatchers.Main) { onProgress(ModelState.NotDownloaded) }
        } catch (e: Exception) {
            temp.delete()
            withContext(Dispatchers.Main) {
                onProgress(ModelState.Failed(e.message ?: "Не удалось загрузить модель"))
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}

/** Runtime-gated JNI bridge. The expense tracker remains installable on Android 8+ and non-ARM64 devices. */
class LocalQwenEngine {
    companion object {
        fun isSupportedDevice(): Boolean =
            Build.VERSION.SDK_INT >= 29 && Build.SUPPORTED_ABIS.any { it.equals("arm64-v8a", true) }

        fun isAvailable(): Boolean {
            if (!isSupportedDevice()) return false
            return runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }.isSuccess
        }
    }

    suspend fun generate(modelPath: String, prompt: String): String = withContext(Dispatchers.IO) {
        check(isSupportedDevice()) { "Локальный Qwen требует Android 10 или новее и устройство ARM64." }
        val engineClass = runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }.getOrElse {
            error("Нативный движок llama.kt не подключён. Выполните scripts/setup-llama.sh и пересоберите приложение.")
        }
        val engine = engineClass.getDeclaredConstructor().newInstance()
        try {
            val load = engineClass.methods.firstOrNull { it.name == "load" && it.parameterCount == 13 }
                ?: error("Несовместимая версия llama.kt: не найден LlamaEngine.load")
            load.invoke(engine, modelPath, 0, 2048, 0, null, null, null, null, 0, 0, null, null, null)

            val messageClass = Class.forName("com.tensai.llamakt.ChatMessage")
            val message = messageClass.getConstructor(String::class.java, String::class.java)
                .newInstance("user", prompt)
            val format = engineClass.methods.firstOrNull { it.name == "formatChat" && it.parameterCount == 2 }
                ?: error("Несовместимая версия llama.kt: не найден formatChat")
            val formatted = format.invoke(engine, listOf(message), false) as? String
                ?: error("Не удалось подготовить prompt")

            val paramsClass = Class.forName("com.tensai.llamakt.SamplingParams")
            val paramsConstructor = paramsClass.constructors.firstOrNull { it.parameterCount == 10 }
                ?: error("Несовместимая версия llama.kt: не найден SamplingParams")
            val params = paramsConstructor.newInstance(
                384, 0.25f, 40, 0.90f, 0.05f, emptyList<String>(), 0, 1.12f, 64, true
            )

            val callbackClass = Class.forName("com.tensai.llamakt.TokenCallback")
            val output = StringBuilder()
            val callback = java.lang.reflect.Proxy.newProxyInstance(
                callbackClass.classLoader,
                arrayOf(callbackClass)
            ) { _, method, args ->
                if (method.name == "onToken" && args?.isNotEmpty() == true) {
                    output.append(args[0]?.toString().orEmpty())
                }
                null
            }
            val completion = engineClass.methods.firstOrNull { it.name == "completion" && it.parameterCount == 4 }
                ?: error("Несовместимая версия llama.kt: не найден completion")
            engineClass.methods.firstOrNull { it.name == "resetInterrupt" && it.parameterCount == 0 }
                ?.invoke(engine)
            completion.invoke(engine, formatted, params, callback, null)

            output.toString().trim().ifBlank { error("Модель не вернула текст отчёта") }
        } finally {
            engineClass.methods.firstOrNull { it.name == "free" && it.parameterCount == 0 }?.invoke(engine)
        }
    }
}
