package com.naxai.morphclassic

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.function.IntConsumer

/**
 * Single-thread-owned LiteRT-LM runtime. Model weights are downloaded only after
 * an explicit user action and remain in the app-private files directory.
 */
object NaxLocalLlmManager {
    private const val MODEL_NAME = "Qwen3-0.6B"
    private const val MODEL_FILE_NAME = "Qwen3-0.6B.litertlm"
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/e6687177e00897731e7716267eebd4eba0dde7c2/Qwen3-0.6B.litertlm"
    private const val MODEL_SHA256 =
        "c5f39b4191926786c3e6668b62af4d6eb15248dfc7a5348252a9b406f33f2108"
    private const val MIN_MODEL_BYTES = 500L * 1024L * 1024L
    private const val MAX_MODEL_BYTES = 700L * 1024L * 1024L
    private const val EXPECTED_DOWNLOAD_BYTES = 614L * 1024L * 1024L
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    @Volatile private var engine: Engine? = null
    @Volatile private var loadedPath: String? = null

    @JvmStatic
    fun status(context: Context): Map<String, Any> {
        val file = modelFile(context)
        val downloaded = file.isFile && file.length() in MIN_MODEL_BYTES..MAX_MODEL_BYTES
        return mapOf(
            "modelName" to MODEL_NAME,
            "downloaded" to downloaded,
            "ready" to (downloaded && loadedPath == file.absolutePath && engine != null),
            "modelBytes" to if (downloaded) file.length() else 0L,
            "backend" to "CPU"
        )
    }

    @JvmStatic
    fun prepare(context: Context, progress: IntConsumer): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            val file = modelFile(context)
            if (!isVerified(file)) {
                if (file.exists()) file.delete()
                downloadModel(file, progress)
            } else {
                progress.accept(100)
            }
            initialize(context, file)
            "ready"
        }, executor)

    @JvmStatic
    fun loadExisting(context: Context): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            val file = modelFile(context)
            if (!isVerified(file)) {
                throw IllegalStateException(
                    "The Qwen3 model is not downloaded or failed integrity verification. Download it again."
                )
            }
            initialize(context, file)
            "ready"
        }, executor)

    @JvmStatic
    fun generate(prompt: String): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            require(prompt.isNotBlank()) { "Enter a message for the local model." }
            require(prompt.length <= 12000) { "Local prompt is too long. Shorten the chat or attached document." }
            val activeEngine = engine
                ?: throw IllegalStateException("Local model is not loaded. Open More → Local LLM and tap Download / Load.")
            val conversation: Conversation = activeEngine.createConversation(
                ConversationConfig(
                    systemInstruction = Contents.of(
                        "You are NAX AI, a helpful, concise assistant running privately on this Android phone. " +
                            "Answer the user's request directly. Be honest about uncertainty and capability. " +
                            "Never claim that you performed phone actions, browsed the web, or accessed files unless a connected tool confirmed it. " +
                            "You do not have internet, vision, or device-control tools in this local mode."
                    )
                )
            )
            try {
                runBlocking {
                    val output = StringBuilder()
                    conversation.sendMessageStream(prompt).collect { message ->
                        // LiteRT-LM emits a final metadata-only message to end the turn.
                        if (message.finishReason == null) output.append(message.toString())
                    }
                    output.toString().trim()
                }.also {
                    if (it.isBlank()) throw IllegalStateException("The local model returned an empty response.")
                }
            } finally {
                conversation.close()
            }
        }, executor)

    @JvmStatic
    fun unload(): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            closeEngine()
            "unloaded"
        }, executor)

    @JvmStatic
    fun delete(context: Context): CompletableFuture<String> =
        CompletableFuture.supplyAsync({
            closeEngine()
            val file = modelFile(context)
            val removed = !file.exists() || file.delete()
            if (!removed) throw IllegalStateException("Android could not delete the model file.")
            "deleted"
        }, executor)

    private fun modelFile(context: Context): File {
        val directory = File(context.filesDir, "nax-models")
        if (!directory.exists() && !directory.mkdirs()) {
            throw IllegalStateException("Could not create private model storage.")
        }
        return File(directory, MODEL_FILE_NAME)
    }

    private fun isVerified(file: File): Boolean {
        if (!file.isFile || file.length() !in MIN_MODEL_BYTES..MAX_MODEL_BYTES) return false
        return sha256(file).equals(MODEL_SHA256, ignoreCase = true)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        BufferedInputStream(FileInputStream(file)).use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun downloadModel(destination: File, progress: IntConsumer) {
        val temporary = File(destination.parentFile, destination.name + ".part")
        if (temporary.exists()) temporary.delete()
        val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 20000
            readTimeout = 60000
            instanceFollowRedirects = true
            useCaches = false
            setRequestProperty("User-Agent", "NAX-AI-Android/0.1")
        }
        try {
            connection.connect()
            val response = connection.responseCode
            if (response !in 200..299) {
                throw IllegalStateException("Model download failed with HTTP " + response + ".")
            }
            val contentLength = connection.contentLengthLong
            if (contentLength > MAX_MODEL_BYTES) {
                throw IllegalStateException("The selected model download is larger than the allowed 700 MB.")
            }
            var downloaded = 0L
            var lastProgress = -1
            progress.accept(0)
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(256 * 1024)
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        downloaded += count
                        if (downloaded > MAX_MODEL_BYTES) {
                            throw IllegalStateException("Model download exceeded the 700 MB safety limit.")
                        }
                        output.write(buffer, 0, count)
                        val total = if (contentLength > 0) contentLength else EXPECTED_DOWNLOAD_BYTES
                        val percent = ((downloaded * 100L) / total).coerceIn(0L, 99L).toInt()
                        if (percent != lastProgress) {
                            lastProgress = percent
                            progress.accept(percent)
                        }
                    }
                    output.fd.sync()
                }
            }
            if (downloaded !in MIN_MODEL_BYTES..MAX_MODEL_BYTES) {
                throw IllegalStateException("The downloaded model has an unexpected file size.")
            }
            if (!sha256(temporary).equals(MODEL_SHA256, ignoreCase = true)) {
                throw IllegalStateException("The downloaded model failed SHA-256 verification. The file was discarded.")
            }
            if (destination.exists() && !destination.delete()) {
                throw IllegalStateException("Could not replace the old model file.")
            }
            if (!temporary.renameTo(destination)) {
                throw IllegalStateException("Could not move the verified model into private storage.")
            }
            progress.accept(100)
        } catch (error: Exception) {
            if (temporary.exists()) temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }

    private fun initialize(context: Context, file: File) {
        if (engine != null && loadedPath == file.absolutePath) return
        closeEngine()
        val cache = File(context.cacheDir, "nax-litert-cache")
        if (!cache.exists()) cache.mkdirs()
        val candidate = Engine(
            EngineConfig(
                modelPath = file.absolutePath,
                backend = Backend.CPU(),
                cacheDir = cache.absolutePath
            )
        )
        // Do not publish the engine until initialize succeeds.
        candidate.initialize()
        engine = candidate
        loadedPath = file.absolutePath
    }

    private fun closeEngine() {
        val active = engine
        engine = null
        loadedPath = null
        active?.close()
    }
}
