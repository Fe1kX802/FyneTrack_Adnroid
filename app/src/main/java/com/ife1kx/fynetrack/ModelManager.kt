package com.ife1kx.fynetrack

import android.content.Context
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

    fun currentState(): ModelState = if (modelFile.exists() && modelFile.length() == expectedBytes) ModelState.Ready else ModelState.NotDownloaded
    suspend fun verifyExisting(): ModelState = withContext(Dispatchers.IO) {
        if (!modelFile.exists()) return@withContext ModelState.NotDownloaded
        if (modelFile.length() != expectedBytes) { modelFile.delete(); return@withContext ModelState.NotDownloaded }
        val digest = MessageDigest.getInstance("SHA-256")
        modelFile.inputStream().buffered().use { stream -> val buffer = ByteArray(1024 * 1024); while (true) { val n = stream.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (actual.equals(sha256, true)) ModelState.Ready else { modelFile.delete(); ModelState.NotDownloaded }
    }
    fun cancel() { cancelled = true }
    fun delete() { runCatching { modelFile.delete() } }

    suspend fun download(onProgress: (ModelState) -> Unit) = withContext(Dispatchers.IO) {
        cancelled = false
        modelFile.parentFile?.mkdirs()
        val temp = File(modelFile.parentFile, "${modelFile.name}.part")
        try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 20_000; readTimeout = 60_000; instanceFollowRedirects = true }
            connection.connect()
            if (connection.responseCode !in 200..299) error("Сервер вернул HTTP ${connection.responseCode}")
            val total = connection.getHeaderFieldLong("Content-Length", expectedBytes)
            connection.inputStream.use { input -> temp.outputStream().buffered(1024 * 1024).use { output ->
                val buffer = ByteArray(1024 * 1024); var downloaded = 0L
                while (true) {
                    if (cancelled) throw InterruptedException("Загрузка отменена")
                    val count = input.read(buffer); if (count < 0) break
                    output.write(buffer, 0, count); downloaded += count
                    withContext(Dispatchers.Main) { onProgress(ModelState.Downloading((downloaded.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f), downloaded, total)) }
                }
            } }
            if (temp.length() != expectedBytes) error("Размер модели не совпал: ${temp.length()} байт")
            withContext(Dispatchers.Main) { onProgress(ModelState.Verifying) }
            val digest = MessageDigest.getInstance("SHA-256")
            temp.inputStream().buffered().use { stream -> val b = ByteArray(1024 * 1024); while (true) { val n = stream.read(b); if (n < 0) break; digest.update(b, 0, n) } }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (!actual.equals(sha256, true)) error("SHA-256 модели не совпал. Файл удалён.")
            if (!temp.renameTo(modelFile)) { temp.copyTo(modelFile, overwrite = true); temp.delete() }
            withContext(Dispatchers.Main) { onProgress(ModelState.Ready) }
        } catch (e: InterruptedException) {
            temp.delete(); withContext(Dispatchers.Main) { onProgress(ModelState.NotDownloaded) }
        } catch (e: Exception) {
            temp.delete(); withContext(Dispatchers.Main) { onProgress(ModelState.Failed(e.message ?: "Не удалось загрузить модель")) }
        }
    }
}

/** Optional JNI engine bridge. It stays reflection-based so the expense tracker builds before native sources are fetched. */
class LocalQwenEngine {
    companion object {
        fun isAvailable(): Boolean = runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }.isSuccess
    }

    suspend fun generate(modelPath: String, prompt: String): String = withContext(Dispatchers.IO) {
        val engineClass = runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }.getOrElse {
            error("Нативный движок llama.kt ещё не подключён. Выполните scripts/setup-llama.sh, затем пересоберите проект.")
        }
        val engine = engineClass.getDeclaredConstructor().newInstance()
        try {
            val load = engineClass.methods.firstOrNull { it.name == "load" && it.parameterCount == 7 }
                ?: error("В установленной версии llama.kt не найден LlamaEngine.load")
            load.invoke(engine, modelPath, 0, 4096, 0, null, null, null)

            val messageClass = Class.forName("com.tensai.llamakt.ChatMessage")
            val message = messageClass.getConstructor(String::class.java, String::class.java).newInstance("user", prompt)
            val messages = listOf(message)
            val format = engineClass.methods.firstOrNull { it.name == "formatChat" && it.parameterCount == 2 }
                ?: error("В установленной версии llama.kt не найден formatChat")
            val formatted = format.invoke(engine, messages, false) as? String ?: error("Не удалось подготовить prompt")

            val paramsClass = Class.forName("com.tensai.llamakt.SamplingParams")
            val paramsConstructor = paramsClass.declaredConstructors.firstOrNull { it.parameterCount == 9 }
                ?: error("В установленной версии llama.kt не найден SamplingParams")
            paramsConstructor.isAccessible = true
            val params = paramsConstructor.newInstance(512, 0.25f, 40, 0.90f, 0.05f, emptyList<String>(), 1.12f, 64, true)
            val callbackClass = Class.forName("com.tensai.llamakt.TokenCallback")
            val output = StringBuilder()
            val callback = java.lang.reflect.Proxy.newProxyInstance(callbackClass.classLoader, arrayOf(callbackClass)) { _, method, args ->
                if (method.name == "onToken" && args?.isNotEmpty() == true) output.append(args[0]?.toString().orEmpty())
                null
            }
            val completion = engineClass.methods.firstOrNull { it.name == "completion" && it.parameterCount == 4 }
                ?: error("В установленной версии llama.kt не найден completion")
            val reset = engineClass.methods.firstOrNull { it.name == "resetInterrupt" && it.parameterCount == 0 }
            reset?.invoke(engine)
            completion.invoke(engine, formatted, params, callback, null)
            output.toString().trim().ifBlank { error("Модель не вернула текст отчёта") }
        } finally {
            engineClass.methods.firstOrNull { it.name == "free" && it.parameterCount == 0 }?.invoke(engine)
        }
    }
}
