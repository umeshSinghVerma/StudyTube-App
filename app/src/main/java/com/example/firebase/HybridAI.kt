package com.example.firebase

import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.DownloadStatus as SdkDownloadStatus
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.InferenceMode as SdkInferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.OnDeviceModelStatus as SdkOnDeviceModelStatus
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.InferenceSource as SdkInferenceSource
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

/**
 * StudyTube's hybrid AI wrapper — Android edition.
 *
 * Direct spiritual port of the web/extension [firebase/ai.ts]. Routes
 * every AI call through Firebase AI Logic with a `source` tag so the
 * UI can show the user whether their answer came from on-device
 * Gemini Nano (via AICore on Android 15 QPR2+) or from the cloud
 * Firebase AI backend.
 *
 * Behavioural parity with the web wrapper:
 *   - `hybridGenerate`         → one-shot, returns text + source
 *   - `hybridGenerateStream`   → Flow<StreamChunk> for live token streaming
 *   - Same system-instruction / history semantics
 *   - Same `InferenceMode` tri-state (prefer_on_device / only_on_device / only_in_cloud)
 *
 * **On-device model lifecycle (new).**
 *   - [checkOnDeviceStatus] reports UNAVAILABLE / DOWNLOADABLE / DOWNLOADING / AVAILABLE
 *   - [downloadOnDevice] triggers download and streams progress bytes
 *   - Both no-op gracefully when the device doesn't ship AICore (e.g. this
 *     OnePlus CPH2707) — status comes back UNAVAILABLE, download emits
 *     a single terminal event.
 */
@OptIn(PublicPreviewAPI::class)
object HybridAI {

    enum class InferenceMode {
        /** Nano if available, else cloud. Default. */
        PREFER_ON_DEVICE,

        /** Fail hard if Nano isn't available. Used for debugging. */
        ONLY_ON_DEVICE,

        /** Skip Nano entirely. Used for JSON / long outputs. */
        ONLY_IN_CLOUD,
    }

    enum class InferenceSource {
        /** Ran on-device via AICore + Gemini Nano. Free, offline, private. */
        ON_DEVICE,

        /** Ran via Firebase AI Logic cloud backend. */
        CLOUD,

        /** Source couldn't be determined — surfaced as "cloud" to users. */
        UNKNOWN,
    }

    /** One streaming chunk: incremental text + the source it came from. */
    data class StreamChunk(val text: String, val source: InferenceSource)

    /** Terminal result of a generation call. */
    data class Result(val text: String, val source: InferenceSource)

    /** Our mirror of the SDK's on-device model status enum. */
    enum class OnDeviceModelStatus {
        /** Device doesn't support on-device inference (no AICore). */
        UNAVAILABLE,

        /** AICore is present but the Nano weights aren't downloaded yet. */
        DOWNLOADABLE,

        /** A download is already in progress for this device. */
        DOWNLOADING,

        /** Model is ready — on-device inference will actually run. */
        AVAILABLE,
    }

    /** Our mirror of the SDK's DownloadStatus sealed class. */
    sealed class ModelDownloadEvent {
        data class Started(val totalBytes: Long) : ModelDownloadEvent()
        data class Progress(val bytesDownloaded: Long, val totalBytes: Long) : ModelDownloadEvent()
        object Completed : ModelDownloadEvent()
        data class Failed(val error: Throwable) : ModelDownloadEvent()
    }

    /**
     * One-shot generation. Blocks the coroutine until the full response
     * is available. Use for structured output (JSON flashcards) where
     * token-by-token streaming has no UX benefit.
     */
    suspend fun hybridGenerate(
        prompt: String,
        systemInstruction: String? = null,
        cloudModel: String = DEFAULT_CLOUD_MODEL,
        mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE,
        history: List<Pair<Role, String>> = emptyList(),
    ): Result {
        val model = buildModel(systemInstruction, cloudModel, mode)
        val response: GenerateContentResponse = if (history.isEmpty()) {
            model.generateContent(prompt)
        } else {
            val chat = model.startChat(history.toContentList())
            chat.sendMessage(prompt)
        }
        return Result(
            text = response.text.orEmpty(),
            source = response.inferenceSource.toLocal(),
        )
    }

    /** Streaming generation. Returns a cold Flow of incremental [StreamChunk]s. */
    fun hybridGenerateStream(
        prompt: String,
        systemInstruction: String? = null,
        cloudModel: String = DEFAULT_CLOUD_MODEL,
        mode: InferenceMode = InferenceMode.PREFER_ON_DEVICE,
        history: List<Pair<Role, String>> = emptyList(),
    ): Flow<StreamChunk> {
        val model = buildModel(systemInstruction, cloudModel, mode)
        val stream: Flow<GenerateContentResponse> = if (history.isEmpty()) {
            model.generateContentStream(prompt)
        } else {
            val chat = model.startChat(history.toContentList())
            chat.sendMessageStream(prompt)
        }
        return stream
            .onEach { Log.v(TAG, "stream chunk len=${it.text?.length ?: 0}") }
            .catch { e ->
                Log.e(TAG, "stream failed", e)
                throw e
            }
            .mapToStreamChunk()
    }

    // ------------------------------------------------------------------
    // On-device model lifecycle
    // ------------------------------------------------------------------

    /**
     * Report whether the on-device Gemini Nano model is ready, pending
     * download, currently downloading, or unavailable on this device.
     *
     * Returns [OnDeviceModelStatus.UNAVAILABLE] when AICore isn't present
     * (older Android, OEMs that don't ship it, emulator). The UI should
     * treat this as "we're cloud-only on this device" and hide the
     * Download button.
     */
    suspend fun checkOnDeviceStatus(): OnDeviceModelStatus {
        val model = buildModel(
            systemInstruction = null,
            cloudModel = DEFAULT_CLOUD_MODEL,
            mode = InferenceMode.PREFER_ON_DEVICE,
        )
        val ext = model.onDeviceExtension
            ?: return OnDeviceModelStatus.UNAVAILABLE
        return runCatching { ext.checkStatus().toLocal() }
            .onFailure { Log.w(TAG, "checkStatus failed", it) }
            .getOrDefault(OnDeviceModelStatus.UNAVAILABLE)
    }

    /**
     * Trigger the on-device model download and stream progress events.
     *
     * If the device doesn't support on-device inference, emits a single
     * [ModelDownloadEvent.Failed] and completes — the UI should fall
     * back to "download not available" messaging.
     *
     * The returned Flow is cold; collect it from the UI to drive a
     * progress bar.
     */
    fun downloadOnDevice(): Flow<ModelDownloadEvent> = flow {
        val model = buildModel(
            systemInstruction = null,
            cloudModel = DEFAULT_CLOUD_MODEL,
            mode = InferenceMode.PREFER_ON_DEVICE,
        )
        val ext = model.onDeviceExtension
        if (ext == null) {
            emit(ModelDownloadEvent.Failed(IllegalStateException("On-device AI not supported on this device")))
            return@flow
        }

        // Track the total so we can emit a stable Progress(totalBytes)
        // shape — SDK only tells us the total in the opening event.
        var total: Long = -1L
        ext.download()
            .map<SdkDownloadStatus, ModelDownloadEvent> { s ->
                when (s) {
                    is SdkDownloadStatus.DownloadStarted -> {
                        total = s.bytesToDownload
                        ModelDownloadEvent.Started(s.bytesToDownload)
                    }

                    is SdkDownloadStatus.DownloadInProgress ->
                        ModelDownloadEvent.Progress(s.totalBytesDownloaded, total)

                    is SdkDownloadStatus.DownloadCompleted -> ModelDownloadEvent.Completed

                    is SdkDownloadStatus.DownloadFailed -> ModelDownloadEvent.Failed(s.exception)
                    else -> ModelDownloadEvent.Failed(IllegalStateException("Unknown download event: $s"))
                }
            }
            .catch { e ->
                Log.e(TAG, "download failed", e)
                emit(ModelDownloadEvent.Failed(e))
            }
            .collect { emit(it) }
    }

    // ------------------------------------------------------------------
    // Internals
    // ------------------------------------------------------------------

    /**
     * Build a configured GenerativeModel for the requested mode.
     *
     * The crucial bit: we pass [OnDeviceConfig] so the SDK actually
     * attempts on-device routing. Without this, every call would go
     * to cloud regardless of `mode`.
     */
    private fun buildModel(
        systemInstruction: String?,
        cloudModel: String,
        mode: InferenceMode,
    ): GenerativeModel {
        val backend = GenerativeBackend.googleAI()
        val config = generationConfig {
            // Keep responses tight — matches web wrapper's "under 250
            // words" guidance and prevents Gemini from wandering.
            temperature = 0.4f
            topK = 40
            topP = 0.95f
            maxOutputTokens = 2048
            // Force the FASTEST thinking level the model supports.
            // Gemini 3.x+ models always use dynamic thinking — you
            // CANNOT disable it, you can only lower the budget.
            // Without this, `gemini-3.5-flash-lite` defaults to
            // MINIMAL thinking (fast), but `gemini-3.8-flash` defaults
            // to MEDIUM (1–4 min replies). Setting LOW keeps us snappy
            // across every current model.
            // See https://firebase.google.com/docs/ai-logic/thinking.
            thinkingConfig = thinkingConfig {
                setThinkingLevel(ThinkingLevel.LOW)
            }
        }

        val systemContent: Content? = systemInstruction
            ?.takeIf { it.isNotBlank() }
            ?.let { instruction ->
                Content.Builder().apply {
                    role = "system"
                    text(instruction)
                }.build()
            }

        return Firebase.ai(backend = backend).generativeModel(
            modelName = cloudModel,
            generationConfig = config,
            systemInstruction = systemContent,
            onDeviceConfig = OnDeviceConfig(mode.toSdk()),
        ).also {
            Log.d(
                TAG,
                "built GenerativeModel — mode=$mode cloudModel=$cloudModel " +
                    "systemLen=${systemInstruction?.length ?: 0} " +
                    "onDeviceExt=${it.onDeviceExtension != null}",
            )
        }
    }

    private fun InferenceMode.toSdk(): SdkInferenceMode = when (this) {
        InferenceMode.PREFER_ON_DEVICE -> SdkInferenceMode.PREFER_ON_DEVICE
        InferenceMode.ONLY_ON_DEVICE -> SdkInferenceMode.ONLY_ON_DEVICE
        InferenceMode.ONLY_IN_CLOUD -> SdkInferenceMode.ONLY_IN_CLOUD
    }

    private fun SdkInferenceSource.toLocal(): InferenceSource = when (this) {
        SdkInferenceSource.ON_DEVICE -> InferenceSource.ON_DEVICE
        SdkInferenceSource.IN_CLOUD -> InferenceSource.CLOUD
        else -> InferenceSource.UNKNOWN
    }

    private fun SdkOnDeviceModelStatus.toLocal(): OnDeviceModelStatus = when (this) {
        SdkOnDeviceModelStatus.AVAILABLE -> OnDeviceModelStatus.AVAILABLE
        SdkOnDeviceModelStatus.DOWNLOADING -> OnDeviceModelStatus.DOWNLOADING
        SdkOnDeviceModelStatus.DOWNLOADABLE -> OnDeviceModelStatus.DOWNLOADABLE
        SdkOnDeviceModelStatus.UNAVAILABLE -> OnDeviceModelStatus.UNAVAILABLE
        else -> OnDeviceModelStatus.UNAVAILABLE
    }

    // ------------------------------------------------------------------
    // Multi-turn chat plumbing
    // ------------------------------------------------------------------

    enum class Role { USER, MODEL }

    private fun List<Pair<Role, String>>.toContentList(): List<Content> = map { (role, text) ->
        Content.Builder().apply {
            this.role = when (role) {
                Role.USER -> "user"
                Role.MODEL -> "model"
            }
            text(text)
        }.build()
    }

    // ------------------------------------------------------------------
    // Flow helpers
    // ------------------------------------------------------------------

    private fun Flow<GenerateContentResponse>.mapToStreamChunk(): Flow<StreamChunk> =
        flow {
            collect { response ->
                val text = response.text.orEmpty()
                if (text.isEmpty()) return@collect
                emit(StreamChunk(text = text, source = response.inferenceSource.toLocal()))
            }
        }

    // ------------------------------------------------------------------
    // Constants
    // ------------------------------------------------------------------

    /**
     * Default cloud model. Matches the web wrapper byte-for-byte so a
     * judge testing web and Android gets the same responses.
     *
     * `gemini-3.5-flash-lite` is the fastest Firebase AI Logic cloud
     * model — its default thinking level is MINIMAL. We additionally
     * force `ThinkingLevel.LOW` in the generation config above so
     * swapping this to `gemini-3.8-flash` or `gemini-4-hydrogen`
     * later stays snappy (both of those default to MEDIUM / HIGH
     * respectively, and would otherwise reintroduce 1–4 min latency).
     */
    private const val DEFAULT_CLOUD_MODEL = "gemini-3.5-flash-lite"

    private const val TAG = "StudyTubeHybridAI"
}
