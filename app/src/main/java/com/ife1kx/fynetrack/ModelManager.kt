package com.ife1kx.fynetrack

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.lang.reflect.InvocationTargetException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

data class ModelFileDigest(val sizeBytes: Long, val sha256: String)

sealed class ModelState {
    data object Checking : ModelState()
    data object NotDownloaded : ModelState()
    data class Downloading(val progress: Float, val downloaded: Long, val total: Long) : ModelState()
    data object Verifying : ModelState()
    data object Ready : ModelState()
    data class Failed(val message: String) : ModelState()
}

class ModelManager(context: Context) {
    companion object {
        // Separate report screens may be opened while a previous IO operation
        // is unwinding. Protect the shared file across manager instances.
        internal val modelLock = Mutex()
    }
    private val modelFile = File(context.applicationContext.filesDir, "models/qwen3-0.6b-q8_0.gguf")
    @Volatile private var cancelled = false
    @Volatile private var activeConnection: HttpURLConnection? = null
    private val downloadInProgress = AtomicBoolean(false)
    val localModelPath: String get() = modelFile.absolutePath

    suspend fun calculateModelDigest(): ModelFileDigest = modelLock.withLock { withContext(Dispatchers.IO) {
        check(modelFile.isFile) { "Файл модели Qwen не найден." }
        ModelFileDigest(modelFile.length(), ModelFileIntegrity.sha256(modelFile))
    } }

    private val expectedBytes = 639_446_688L
    private val expectedSha256 = "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031"
    private val url = "https://huggingface.co/Qwen/Qwen3-0.6B-GGUF/resolve/23749fefcc72300e3a2ad315e1317431b06b590a/Qwen3-0.6B-Q8_0.gguf"

    fun currentState(): ModelState = if (modelFile.exists()) ModelState.Checking else ModelState.NotDownloaded

    suspend fun verifyExisting(): ModelState = modelLock.withLock { withContext(Dispatchers.IO) {
        DeveloperConsole.record("INFO", "Qwen", "Checking local model file")
        try {
            val partialFile = File(modelFile.parentFile, "${modelFile.name}.part")
            if (partialFile.exists() && !partialFile.delete()) {
                DeveloperConsole.record("WARN", "Qwen", "Could not remove stale partial model download")
            }
            if (!modelFile.exists()) return@withContext ModelState.NotDownloaded
            if (modelFile.length() != expectedBytes) {
                if (!modelFile.delete()) {
                    return@withContext ModelState.Failed("Не удалось удалить повреждённый файл модели. Освободите место и повторите попытку.")
                }
                return@withContext ModelState.NotDownloaded
            }
            val digest = ModelFileIntegrity.sha256(modelFile)
            if (digest.equals(expectedSha256, true)) {
                DeveloperConsole.record("INFO", "Qwen", "Local model SHA-256 verified")
                ModelState.Ready
            } else {
                DeveloperConsole.record("ERROR", "Qwen", "Local model SHA-256 mismatch; invalid file removed")
                if (!modelFile.delete()) {
                    ModelState.Failed("Контрольная сумма модели не совпала, но удалить файл не удалось.")
                } else {
                    ModelState.NotDownloaded
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            DeveloperConsole.record("ERROR", "Qwen", "Local model verification failed (${error::class.java.simpleName})")
            ModelState.Failed(error.message ?: "Не удалось проверить локальный файл модели.")
        }
    } }

    fun cancel() {
        cancelled = true
        activeConnection?.disconnect()
        DeveloperConsole.record("INFO", "Qwen", "Model download cancellation requested")
    }

    suspend fun delete(): ModelState {
        cancel()
        return modelLock.withLock { withContext(Dispatchers.IO) {
            DeveloperConsole.record("INFO", "Qwen", "Local model deletion requested")
            val partial = File(modelFile.parentFile, "${modelFile.name}.part")
            if ((modelFile.exists() && !modelFile.delete()) || (partial.exists() && !partial.delete())) {
                ModelState.Failed("Не удалось удалить файл модели.")
            } else ModelState.NotDownloaded
        } }
    }

    suspend fun download(onProgress: (ModelState) -> Unit) {
        if (!downloadInProgress.compareAndSet(false, true)) {
            DeveloperConsole.record("WARN", "Qwen", "Duplicate model download request ignored")
            return
        }
        cancelled = false
        try {
            modelLock.withLock {
                withContext(Dispatchers.IO) {
                    DeveloperConsole.record("INFO", "Qwen", "Model download started")
                    val parent = modelFile.parentFile ?: error("Не удалось определить каталог модели")
                    val temp = File(parent, "${modelFile.name}.part")
                    var connection: HttpURLConnection? = null
                    try {
                        withContext(Dispatchers.Main) {
                            onProgress(ModelState.Downloading(0f, 0L, expectedBytes))
                        }
                        if (cancelled) throw InterruptedException("Загрузка отменена")
                        if (!parent.exists() && !parent.mkdirs()) error("Не удалось создать каталог для модели")
                        val requiredSpace = expectedBytes + 32L * 1024L * 1024L
                        if (parent.usableSpace < requiredSpace) {
                            error("Для загрузки модели нужно не менее 673 МБ свободного места во внутренней памяти устройства.")
                        }
                        connection = (URL(url).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 30_000
                            readTimeout = 90_000
                            instanceFollowRedirects = true
                            useCaches = false
                            setRequestProperty("User-Agent", "FyneTrack-Android")
                            setRequestProperty("Accept-Encoding", "identity")
                        }
                        activeConnection = connection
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
                                    currentCoroutineContext().ensureActive()
                                    if (cancelled) throw InterruptedException("Загрузка отменена")
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    if (downloaded + count > expectedBytes) error("Сервер вернул слишком большой файл")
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
                        currentCoroutineContext().ensureActive()
                        if (cancelled) throw InterruptedException("Загрузка отменена")
                        if (temp.length() != expectedBytes) error("Размер модели не совпал: ${temp.length()} байт")
                        withContext(Dispatchers.Main) { onProgress(ModelState.Verifying) }
                        val actual = ModelFileIntegrity.sha256(temp)
                        currentCoroutineContext().ensureActive()
                        if (cancelled) throw InterruptedException("Загрузка отменена")
                        if (!actual.equals(expectedSha256, true)) error("SHA-256 модели не совпал. Файл удалён.")
                        // Both paths are in the same private directory. Never expose a
                        // partially copied final file if storage fails.
                        if (!temp.renameTo(modelFile)) error("Не удалось сохранить проверенный файл модели.")
                        DeveloperConsole.record("INFO", "Qwen", "Model download completed and SHA-256 verified")
                        withContext(Dispatchers.Main) { onProgress(ModelState.Ready) }
                    } catch (e: CancellationException) {
                        temp.delete()
                        throw e
                    } catch (e: InterruptedException) {
                        DeveloperConsole.record("INFO", "Qwen", "Model download cancelled")
                        temp.delete()
                        withContext(Dispatchers.Main) { onProgress(ModelState.NotDownloaded) }
                    } catch (e: Exception) {
                        temp.delete()
                        if (cancelled || e is InterruptedException) {
                            DeveloperConsole.record("INFO", "Qwen", "Model download cancelled")
                            withContext(Dispatchers.Main) { onProgress(ModelState.NotDownloaded) }
                        } else {
                            DeveloperConsole.record("ERROR", "Qwen", "Model download failed (${e::class.java.simpleName})")
                            withContext(Dispatchers.Main) {
                                onProgress(ModelState.Failed(e.message ?: "Не удалось загрузить модель"))
                            }
                        }
                    } finally {
                        connection?.disconnect()
                        if (activeConnection === connection) activeConnection = null
                    }
                }
            }
        } finally {
            downloadInProgress.set(false)
        }
    }

}

internal object ModelFileIntegrity {
    fun sha256(file: File): String {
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

class LocalQwenEngine {
    companion object {
        internal fun isSupportedDevice(sdkInt: Int, supportedAbis: Array<String>): Boolean =
            sdkInt >= 29 && supportedAbis.any { it.equals("arm64-v8a", true) }

        fun isSupportedDevice(): Boolean =
            isSupportedDevice(Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS)

        private val generationLock = Mutex()
        private const val CONTEXT_TOKENS = 2048
        private const val OUTPUT_TOKENS = 384
        private const val CONTEXT_SAFETY_TOKENS = 64

        internal fun maxPromptTokens(): Int =
            CONTEXT_TOKENS - OUTPUT_TOKENS - CONTEXT_SAFETY_TOKENS

        internal fun llamaLoadArguments(modelPath: String): Array<Any?> = arrayOf(
            modelPath, 0, CONTEXT_TOKENS, 0, null, null, null, null, 0, 0, 0, null, null
        )

        internal fun createChatMessage(messageClass: Class<*>, prompt: String): Any {
            val constructor = messageClass.getConstructor(
                String::class.java,
                String::class.java,
                kotlin.collections.List::class.java,
                String::class.java,
                String::class.java
            )
            return constructor.newInstance("user", prompt, emptyList<Any>(), null, "")
        }

        internal fun hasMemoryHeadroom(
            totalRamBytes: Long,
            availableRamBytes: Long,
            lowMemory: Boolean
        ): Boolean {
            val gib = 1024L * 1024L * 1024L
            return !lowMemory && totalRamBytes >= 3L * gib && availableRamBytes >= gib
        }

        fun hasMemoryHeadroom(context: Context): Boolean {
            val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return false
            val memoryInfo = ActivityManager.MemoryInfo()
            activityManager.getMemoryInfo(memoryInfo)
            return hasMemoryHeadroom(memoryInfo.totalMem, memoryInfo.availMem, memoryInfo.lowMemory)
        }

        fun isAvailable(): Boolean {
            if (BuildConfig.FLAVOR != "qwen" || !isSupportedDevice()) return false
            return runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }
                .onFailure { DeveloperConsole.record("ERROR", "Qwen", "Native runtime init failed (${it::class.java.simpleName})") }
                .isSuccess
        }
    }

    suspend fun generate(modelPath: String, prompt: String, fallbackPrompts: List<String> = emptyList()): String =
        generateResponses(modelPath, listOf(listOf(prompt) + fallbackPrompts), OUTPUT_TOKENS).single()

    // One loaded model, several small prompts. Qwen 0.6B follows short
    // single-sentence requests much more reliably than a large JSON schema.
    suspend fun generateBatch(modelPath: String, prompts: List<String>): List<String> {
        require(prompts.isNotEmpty())
        return generateResponses(modelPath, prompts.map { listOf(it) }, 128)
    }

    private suspend fun generateResponses(
        modelPath: String,
        promptGroups: List<List<String>>,
        outputTokens: Int
    ): List<String> = generationLock.withLock { ModelManager.modelLock.withLock { withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        coroutine.ensureActive()
        check(isSupportedDevice()) { "Локальный Qwen требует Android 10 или новее и устройство ARM64." }
        val modelFile = File(modelPath)
        check(modelFile.isFile && modelFile.length() == 639_446_688L) {
            "Файл модели не найден. Проверьте загрузку Qwen и попробуйте ещё раз."
        }
        val engineClass = runCatching { Class.forName("com.tensai.llamakt.LlamaEngine") }.getOrElse {
            error("Нативный движок llama.kt не подключён. Выполните scripts/setup-llama.sh и пересоберите приложение.")
        }
        val engine = engineClass.getDeclaredConstructor().newInstance()
        var loaded = false
        try {
            val load = engineClass.methods.firstOrNull { it.name == "load" && it.parameterCount == 13 }
                ?: error("Несовместимая версия llama.kt: не найден LlamaEngine.load")
            val progressClass = Class.forName("com.tensai.llamakt.LoadProgressCallback", false, engineClass.classLoader)
            val loadProgress = java.lang.reflect.Proxy.newProxyInstance(
                progressClass.classLoader, arrayOf(progressClass)
            ) { _, method, _ -> if (method.name == "onProgress") coroutine.isActive else null }
            val loadArgs = llamaLoadArguments(modelPath).also { it[4] = loadProgress }
            invokeReflectively(load, engine, *loadArgs)
            loaded = true
            coroutine.ensureActive()

            val messageClass = Class.forName("com.tensai.llamakt.ChatMessage", false, engineClass.classLoader)
            val format = engineClass.methods.firstOrNull { it.name == "formatChat" && it.parameterCount == 2 }
                ?: error("Несовместимая версия llama.kt: не найден formatChat")
            val tokenize = engineClass.methods.firstOrNull {
                it.name == "tokenize" && it.parameterCount == 1 && it.parameterTypes[0] == String::class.java
            } ?: error("Несовместимая версия llama.kt: не найден tokenize")
            val paramsClass = Class.forName("com.tensai.llamakt.SamplingParams", false, engineClass.classLoader)
            val paramsConstructor = paramsClass.constructors.firstOrNull { it.parameterCount == 10 }
                ?: error("Несовместимая версия llama.kt: не найден SamplingParams")
            val params = paramsConstructor.newInstance(
                outputTokens, 0.1f, 40, 0.90f, 0.05f, emptyList<String>(), 0, 1.12f, 64, true
            )

            val callbackClass = Class.forName("com.tensai.llamakt.TokenCallback", false, engineClass.classLoader)
            val interrupt = engineClass.methods.firstOrNull { it.name == "interrupt" && it.parameterCount == 0 }
                ?: error("Несовместимая версия llama.kt: не найден interrupt")
            val completion = engineClass.methods.firstOrNull {
                it.name == "completion" && it.parameterCount == 4
            } ?: error("Несовместимая версия llama.kt: не найден completion")
            val resetInterrupt = engineClass.methods.firstOrNull {
                it.name == "resetInterrupt" && it.parameterCount == 0
            } ?: error("Несовместимая версия llama.kt: не найден resetInterrupt")

            promptGroups.map { candidates ->
                // formatChat records the template for the following completion;
                // the last successful formatting must correspond to the chosen prompt.
                val formatted = candidates.firstNotNullOfOrNull { candidate ->
                    coroutine.ensureActive()
                    val message = createChatMessage(messageClass, candidate)
                    val text = invokeReflectively(format, engine, listOf(message), false) as? String
                        ?: error("Не удалось подготовить prompt")
                    val tokens = invokeReflectively(tokenize, engine, text) as? IntArray
                        ?: error("Не удалось определить размер prompt")
                    text.takeIf { tokens.size <= maxPromptTokens() }
                } ?: error("Отчёт слишком объёмный для локальной модели. Обычная статистика доступна.")
                val output = StringBuilder()
                val callback = java.lang.reflect.Proxy.newProxyInstance(
                    callbackClass.classLoader,
                    arrayOf(callbackClass)
                ) { _, method, args ->
                    if (method.name == "onToken" && args?.isNotEmpty() == true) {
                        if (coroutine.isActive) output.append(args[0]?.toString().orEmpty())
                        else invokeReflectively(interrupt, engine)
                    }
                    null
                }
                invokeReflectively(resetInterrupt, engine)
                coroutine.ensureActive()
                val sampledTokens = invokeReflectively(completion, engine, formatted, params, callback, null) as? Int
                    ?: error("Нативный движок вернул некорректный статус генерации")
                coroutine.ensureActive()
                if (sampledTokens <= 0) {
                    error("Qwen не смогла начать генерацию. Проверьте свободную память.")
                }
                // A malformed or truncated sentence is transparently replaced
                // by the report builder, not presented as successful AI text.
                if (sampledTokens >= outputTokens) "" else output.toString().trim()
            }
        } finally {
            if (loaded) {
                engineClass.methods.firstOrNull { it.name == "free" && it.parameterCount == 0 }?.let { free ->
                    runCatching { invokeReflectively(free, engine) }
                        .onFailure {
                            DeveloperConsole.record("ERROR", "Qwen", "Native engine cleanup failed (${it::class.java.simpleName})")
                        }
                }
            }
        }
    } } }

    private fun invokeReflectively(
        method: java.lang.reflect.Method,
        receiver: Any,
        vararg arguments: Any?
    ): Any? {
        return try {
            method.invoke(receiver, *arguments)
        } catch (error: InvocationTargetException) {
            throw error.targetException
        }
    }
}
