package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import com.example.data.model.CapturedFrame
import com.example.firebase.HybridAI
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

/**
 * Message in the chat transcript.
 *
 * `source` is null for user messages and in-progress assistant streams;
 * it's populated once the assistant finishes so the "on-device" vs
 * "cloud" badge appears beneath the bubble.
 */
data class HybridChatMessage(
    val role: Role,
    val text: String,
    val source: HybridAI.InferenceSource? = null,
) {
    enum class Role { USER, ASSISTANT }
}

/**
 * The two user-facing inference choices. Internally this maps to
 * [HybridAI.InferenceMode] but we expose a simpler two-option toggle
 * instead of surfacing the SDK's four-way state — users just want to
 * pick where their chat runs.
 */
enum class ChatMode { CLOUD, ON_DEVICE }

/**
 * Chat screen for a single video.
 *
 * - Builds a system prompt from the active video's title/channel plus
 *   compact representations of the user's captured notes so the model
 *   can ground its answers in what the user actually highlighted.
 * - Supports `@noteN` mentions in the composer; each resolved mention
 *   is appended to the system prompt the same way the web version
 *   does it, so the model answers from the user's own context.
 * - Streams tokens from [HybridAI.hybridGenerateStream] and appends
 *   them to the trailing assistant bubble live.
 * - Shows a source badge under each finished assistant bubble so the
 *   user can see when Gemini Nano on-device answered vs cloud.
 * - Stop button cancels the in-flight stream; Clear button resets the
 *   transcript.
 *
 * Note: Markdown rendering is intentionally light — Android doesn't
 * have `react-markdown`; we display raw text so the model's `[m:ss]`
 * citations are still visible and [onTimestampClick] can turn them
 * into deep-link actions in a later iteration.
 */
@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun HybridChatScreen(
    videoTitle: String,
    videoId: String,
    frames: List<CapturedFrame>,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val messages = remember { mutableStateListOf<HybridChatMessage>() }
    var input by remember { mutableStateOf("") }
    var inFlight by remember { mutableStateOf<Job?>(null) }
    var errorText by remember { mutableStateOf<String?>(null) }

    // Pre-flight: did StudyTubeApplication actually get Firebase
    // initialized? If google-services.json is missing this is false and
    // we show a friendly "not configured" state instead of letting the
    // raw SDK exception leak into the chat bubble.
    val firebaseReady = remember { FirebaseApp.getApps(context).isNotEmpty() }

    // On-device model lifecycle (null = still checking).
    var onDeviceStatus by remember {
        mutableStateOf<HybridAI.OnDeviceModelStatus?>(null)
    }
    var downloadBytes by remember { mutableStateOf(0L) }
    var downloadTotal by remember { mutableStateOf(-1L) }
    var downloadError by remember { mutableStateOf<String?>(null) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }

    // User's explicit inference preference. Defaults to Cloud — safe
    // choice since most devices (OnePlus/OPPO/Samsung w/o AICore,
    // emulators) can only do cloud anyway. User can flip via the
    // dropdown in the toolbar.
    var chatMode by remember { mutableStateOf(ChatMode.CLOUD) }

    // If the user picks On-device but the device genuinely doesn't
    // support it, silently coerce back to Cloud so the chat still
    // works. The dropdown label still reflects their intent.
    val onDeviceSupported = onDeviceStatus != HybridAI.OnDeviceModelStatus.UNAVAILABLE &&
        onDeviceStatus != null
    val effectiveMode: HybridAI.InferenceMode = when {
        chatMode == ChatMode.ON_DEVICE && onDeviceSupported -> HybridAI.InferenceMode.PREFER_ON_DEVICE
        else -> HybridAI.InferenceMode.ONLY_IN_CLOUD
    }

    // First status probe on screen open (and whenever Firebase becomes
    // ready). Fires once per screen entry — if the user rotates etc.
    // the Compose remember cache keeps the last known status.
    LaunchedEffect(firebaseReady) {
        if (!firebaseReady) return@LaunchedEffect
        runCatching { HybridAI.checkOnDeviceStatus() }
            .onSuccess { onDeviceStatus = it }
            .onFailure { onDeviceStatus = HybridAI.OnDeviceModelStatus.UNAVAILABLE }
    }

    val listState = rememberLazyListState()

    // Auto-scroll to the bottom when a new chunk lands. Only when the
    // user is already near the bottom — if they've scrolled back to
    // review context we respect that and don't yank them down.
    LaunchedEffect(messages.size, messages.lastOrNull()?.text?.length) {
        val lastIndex = (messages.size - 1).coerceAtLeast(0)
        val layout = listState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: -1
        val nearBottom = lastVisible >= lastIndex - 1
        if (nearBottom) {
            listState.animateScrollToItem(lastIndex)
        }
    }

    // When the IME pops open, the LazyColumn's viewport shrinks by
    // the keyboard height. Without re-scrolling, the last message —
    // the very one the user is replying to — gets covered by the
    // keyboard. Trigger a fresh scroll-to-bottom on IME visibility
    // flips so the conversation stays anchored to the composer.
    val imeVisible = WindowInsets.isImeVisible
    LaunchedEffect(imeVisible) {
        if (imeVisible && messages.isNotEmpty()) {
            listState.animateScrollToItem((messages.size - 1).coerceAtLeast(0))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            // Keep the composer clear of the gesture-nav bar and above
            // the IME when it pops up. Without these the input hugs the
            // very bottom edge of the screen and feels cramped.
            .navigationBarsPadding()
            .imePadding(),
    ) {
        // Compact toolbar: [mode dropdown] [nano badge] [Clear].
        // Replaces the old 60dp "Hybrid chat" header + the full-width
        // on-device panel — same functionality, ~1/5 the vertical space.
        ChatToolbar(
            selectedMode = chatMode,
            onModeChange = { chatMode = it },
            onDeviceSupported = onDeviceSupported,
            onDeviceStatus = onDeviceStatus,
            bytesDownloaded = downloadBytes,
            bytesTotal = downloadTotal,
            onDownload = {
                if (downloadJob?.isActive == true) return@ChatToolbar
                downloadError = null
                downloadBytes = 0L
                downloadTotal = -1L
                downloadJob = scope.launch {
                    HybridAI.downloadOnDevice()
                        .catch { e -> downloadError = e.localizedMessage ?: e.toString() }
                        .collect { event ->
                            when (event) {
                                is HybridAI.ModelDownloadEvent.Started -> {
                                    downloadTotal = event.totalBytes
                                    onDeviceStatus = HybridAI.OnDeviceModelStatus.DOWNLOADING
                                }

                                is HybridAI.ModelDownloadEvent.Progress -> {
                                    downloadBytes = event.bytesDownloaded
                                    if (event.totalBytes > 0) downloadTotal = event.totalBytes
                                    onDeviceStatus = HybridAI.OnDeviceModelStatus.DOWNLOADING
                                }

                                HybridAI.ModelDownloadEvent.Completed -> {
                                    onDeviceStatus = HybridAI.OnDeviceModelStatus.AVAILABLE
                                    downloadBytes = downloadTotal.coerceAtLeast(0L)
                                }

                                is HybridAI.ModelDownloadEvent.Failed -> {
                                    downloadError = event.error.localizedMessage
                                        ?: event.error.toString()
                                }
                            }
                        }
                }
            },
            onClear = {
                if (inFlight?.isActive != true) {
                    messages.clear()
                    errorText = null
                }
            },
            clearEnabled = messages.isNotEmpty() && inFlight?.isActive != true,
        )

        // Thin progress strip — only rendered during an active download.
        // Keeps the toolbar itself a single stable-height row.
        if (onDeviceStatus == HybridAI.OnDeviceModelStatus.DOWNLOADING) {
            val progress: Float = if (downloadTotal > 0) {
                (downloadBytes.toFloat() / downloadTotal.toFloat()).coerceIn(0f, 1f)
            } else {
                0f
            }
            LinearProgressIndicator(
                progress = { progress },
                color = Color(0xFF3ECF8E),
                trackColor = Color(0xFF14161C),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
            )
        }

        if (!downloadError.isNullOrBlank()) {
            Text(
                text = "⚠ $downloadError",
                color = Color(0xFFFF6B6B),
                fontSize = 10.sp,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
            )
        }

        HorizontalDivider(color = Color(0xFF20232A))

        // Transcript.
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!firebaseReady) {
                item { FirebaseNotConfiguredState() }
            } else if (messages.isEmpty()) {
                item {
                    EmptyChatState(frameCount = frames.size)
                }
            }
            items(messages, key = { it.hashCode() }) { msg ->
                ChatBubble(msg)
            }
            errorText?.let { err ->
                item {
                    Text(
                        text = "⚠️ $err",
                        color = Color(0xFFFF6B6B),
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }

        HorizontalDivider(color = Color(0xFF20232A))

        // Composer.
        HybridComposer(
            input = input,
            onInputChange = { input = it },
            isSending = inFlight?.isActive == true,
            onStop = { inFlight?.cancel() },
            onSend = {
                val text = input.trim()
                if (text.isEmpty()) return@HybridComposer
                if (!firebaseReady) {
                    errorText =
                        "Firebase isn't configured yet. Add app/google-services.json and reinstall."
                    return@HybridComposer
                }
                input = ""
                errorText = null
                messages.add(HybridChatMessage(HybridChatMessage.Role.USER, text))
                // Placeholder bubble for the assistant that streaming
                // will fill in. Keeping it in state makes the "typing…"
                // dots appear instantly.
                messages.add(
                    HybridChatMessage(
                        role = HybridChatMessage.Role.ASSISTANT,
                        text = "",
                        source = null,
                    )
                )

                inFlight = scope.launch {
                    val systemPrompt = buildSystemPrompt(
                        videoTitle = videoTitle,
                        videoId = videoId,
                        frames = frames,
                        userText = text,
                    )
                    // Build chat history from the transcript (excluding
                    // the user's just-sent message and the empty
                    // placeholder). role mapping is simple: alternating.
                    val history = messages
                        .dropLast(2) // the user message + empty assistant
                        .map { m ->
                            val r = when (m.role) {
                                HybridChatMessage.Role.USER -> HybridAI.Role.USER
                                HybridChatMessage.Role.ASSISTANT -> HybridAI.Role.MODEL
                            }
                            r to m.text
                        }
                        .filter { it.second.isNotBlank() }

                    val accumulated = StringBuilder()
                    var lastSource: HybridAI.InferenceSource = HybridAI.InferenceSource.UNKNOWN
                    try {
                        HybridAI.hybridGenerateStream(
                            prompt = text,
                            systemInstruction = systemPrompt,
                            mode = effectiveMode,
                            history = history,
                        )
                            .catch { e -> throw e }
                            .collect { chunk ->
                                accumulated.append(chunk.text)
                                lastSource = chunk.source
                                val idx = messages.lastIndex
                                if (idx >= 0 && messages[idx].role == HybridChatMessage.Role.ASSISTANT) {
                                    messages[idx] = messages[idx].copy(text = accumulated.toString())
                                }
                            }
                        // Final: stamp the finalized source badge.
                        val idx = messages.lastIndex
                        if (idx >= 0 && messages[idx].role == HybridChatMessage.Role.ASSISTANT) {
                            messages[idx] = messages[idx].copy(source = lastSource)
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        // User tapped Stop — leave what we have so far
                        // and surface no error.
                        val idx = messages.lastIndex
                        if (idx >= 0 && messages[idx].role == HybridChatMessage.Role.ASSISTANT) {
                            val existing = messages[idx].text
                            messages[idx] = messages[idx].copy(
                                text = existing + if (existing.isBlank()) "(stopped)" else "\n\n_(stopped)_",
                                source = lastSource,
                            )
                        }
                    } catch (e: Throwable) {
                        errorText = e.localizedMessage ?: e.toString()
                        val idx = messages.lastIndex
                        // If no partial response, drop the placeholder.
                        if (idx >= 0 && messages[idx].role == HybridChatMessage.Role.ASSISTANT &&
                            messages[idx].text.isBlank()
                        ) {
                            messages.removeAt(idx)
                        }
                    }
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Sub-composables
// ---------------------------------------------------------------------------

/**
 * Single-row chat toolbar: [mode dropdown]  [nano status]  [Clear].
 *
 * Replaces the previous "Hybrid chat" title header + the standalone
 * on-device panel. ~22dp tall; gives the chat transcript back ~70dp
 * of vertical real estate.
 *
 * - **Mode dropdown (left)**: user picks "Cloud" or "On-device". When
 *   "On-device" is picked on a device that doesn't actually have
 *   AICore, the chat silently routes through cloud anyway (dropdown
 *   label still shows user intent).
 * - **Nano status badge (middle)**: changes shape based on
 *   [onDeviceStatus]. When DOWNLOADABLE, becomes a tappable "⬇ Download"
 *   pill. When DOWNLOADING, shows live percentage. The actual
 *   progress bar is rendered by the caller as a thin strip below the
 *   toolbar so the toolbar row stays stable-height.
 * - **Clear (right)**: wipes the chat transcript.
 */
@Composable
private fun ChatToolbar(
    selectedMode: ChatMode,
    onModeChange: (ChatMode) -> Unit,
    onDeviceSupported: Boolean,
    onDeviceStatus: HybridAI.OnDeviceModelStatus?,
    bytesDownloaded: Long,
    bytesTotal: Long,
    onDownload: () -> Unit,
    onClear: () -> Unit,
    clearEnabled: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ModeDropdown(
            selected = selectedMode,
            onSelect = onModeChange,
            onDeviceSupported = onDeviceSupported,
        )
        Spacer(Modifier.width(8.dp))
        NanoStatusBadge(
            status = onDeviceStatus,
            bytesDownloaded = bytesDownloaded,
            bytesTotal = bytesTotal,
            onDownload = onDownload,
        )
        Spacer(Modifier.weight(1f))
        TextButton(
            onClick = onClear,
            enabled = clearEnabled,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        ) {
            Text("Clear", fontSize = 12.sp)
        }
    }
}

/**
 * Compact two-option dropdown — "Cloud ▾" or "On-device ▾".
 *
 * When [onDeviceSupported] is false, the "On-device" option is shown
 * disabled with a "(unsupported)" suffix so the user can see they
 * physically can't pick it on this device.
 */
@Composable
private fun ModeDropdown(
    selected: ChatMode,
    onSelect: (ChatMode) -> Unit,
    onDeviceSupported: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = if (selected == ChatMode.CLOUD) "Cloud" else "On-device"
    val icon = if (selected == ChatMode.CLOUD) Icons.Filled.Cloud else Icons.Filled.Memory

    Box {
        Surface(
            color = Color(0xFF14161C),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier
                .height(22.dp)
                .clip(RoundedCornerShape(10.dp))
                .clickable { expanded = true },
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color(0xFF3ECF8E),
                    modifier = Modifier.size(11.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = label,
                    color = Color(0xFFE5E7EB),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                Icon(
                    imageVector = Icons.Filled.ArrowDropDown,
                    contentDescription = null,
                    tint = Color(0xFF8A8F9A),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.background(Color(0xFF1B1E26)),
        ) {
            DropdownMenuItem(
                text = { Text("Cloud", fontSize = 12.sp, color = Color.White) },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Cloud,
                        contentDescription = null,
                        tint = Color(0xFF60A5FA),
                        modifier = Modifier.size(14.dp),
                    )
                },
                onClick = {
                    onSelect(ChatMode.CLOUD)
                    expanded = false
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        text = if (onDeviceSupported) "On-device" else "On-device (unsupported)",
                        fontSize = 12.sp,
                        color = if (onDeviceSupported) Color.White else Color(0xFF6B7280),
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Filled.Memory,
                        contentDescription = null,
                        tint = if (onDeviceSupported) Color(0xFF3ECF8E) else Color(0xFF6B7280),
                        modifier = Modifier.size(14.dp),
                    )
                },
                enabled = onDeviceSupported,
                onClick = {
                    onSelect(ChatMode.ON_DEVICE)
                    expanded = false
                },
            )
        }
    }
}

/**
 * Shown in place of the chat transcript when google-services.json is
 * missing (so FirebaseApp.initializeApp returned null in Application).
 *
 * Intentionally plain text with the exact file path the user needs to
 * create — hackathon judges or new devs can follow it without opening
 * a separate README.
 */
@Composable
private fun FirebaseNotConfiguredState() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Cloud,
            contentDescription = null,
            tint = Color(0xFFF59E0B),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Firebase not configured",
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "To enable chat, register this app in the Firebase console " +
                "(project study-kit-8184c, package com.aistudio.notebook.bjpvxa), " +
                "download google-services.json, and place it at:",
            color = Color(0xFFA1A1AA),
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(8.dp))
        Surface(
            color = Color(0xFF14161C),
            shape = RoundedCornerShape(8.dp),
        ) {
            Text(
                text = "app/google-services.json",
                color = Color(0xFF3ECF8E),
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Capture, notes, and PDF export work fine without this.",
            color = Color(0xFF7A7F8A),
            fontSize = 11.sp,
        )
    }
}

/**
 * Center badge in the toolbar. Reflects on-device model lifecycle state.
 *
 * ~22dp tall, fits inside the toolbar row:
 *
 *   ☁ Not supported       (UNAVAILABLE — plain informational, inert)
 *   ⬇ Download Nano       (DOWNLOADABLE — tappable, triggers download)
 *   ⬇ 42%                 (DOWNLOADING — informational; full width
 *                          progress bar is rendered beneath the toolbar)
 *   ✓ Nano ready          (AVAILABLE)
 *   ⋯ Checking…           (null)
 */
@Composable
private fun NanoStatusBadge(
    status: HybridAI.OnDeviceModelStatus?,
    bytesDownloaded: Long,
    bytesTotal: Long,
    onDownload: () -> Unit,
) {
    val isDownloading = status == HybridAI.OnDeviceModelStatus.DOWNLOADING
    val isAvailable = status == HybridAI.OnDeviceModelStatus.AVAILABLE
    val isDownloadable = status == HybridAI.OnDeviceModelStatus.DOWNLOADABLE
    val isUnsupported = status == HybridAI.OnDeviceModelStatus.UNAVAILABLE

    val icon = when {
        isAvailable -> Icons.Filled.CheckCircle
        isDownloading || isDownloadable -> Icons.Filled.Download
        isUnsupported -> Icons.Filled.Cloud
        else -> Icons.Filled.Memory
    }

    val label = when {
        status == null -> "Checking…"
        isUnsupported -> "Not supported"
        isDownloadable -> "Download Nano"
        isDownloading -> {
            val pct = if (bytesTotal > 0) {
                ((bytesDownloaded.toFloat() / bytesTotal.toFloat()) * 100f).toInt()
            } else 0
            "$pct%"
        }
        isAvailable -> "Nano ready"
        else -> ""
    }

    val fg = when {
        isAvailable || isDownloading || isDownloadable -> Color(0xFF3ECF8E)
        isUnsupported -> Color(0xFF60A5FA)
        else -> Color(0xFF8A8F9A)
    }
    val bg = when {
        isAvailable || isDownloadable -> Color(0xFF123524)
        else -> Color(0xFF14161C)
    }

    val shape = RoundedCornerShape(10.dp)
    val baseModifier = Modifier
        .height(22.dp)
        .clip(shape)
        .background(bg)

    val modifierWithClick = if (isDownloadable) {
        baseModifier.then(Modifier.clickable(onClick = onDownload))
    } else {
        baseModifier
    }

    Row(
        modifier = modifierWithClick.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(11.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            color = Color(0xFFE5E7EB),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun EmptyChatState(frameCount: Int) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Memory,
            contentDescription = null,
            tint = Color(0xFF3ECF8E),
            modifier = Modifier.size(28.dp),
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Ask about this video",
            color = Color.White,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = if (frameCount == 0) {
                "Short questions run on-device with Gemini Nano when your phone supports it. Longer ones fall back to Firebase AI cloud automatically."
            } else {
                "Reference any captured note with @note1 … @note$frameCount — the model will answer with your own highlights."
            },
            color = Color(0xFFA1A1AA),
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun ChatBubble(msg: HybridChatMessage) {
    val isUser = msg.role == HybridChatMessage.Role.USER
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Surface(
            color = if (isUser) Color(0xFF128A50) else Color(0xFF14161C),
            shape = RoundedCornerShape(12.dp),
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            when {
                // Assistant placeholder: nothing streamed yet → three
                // dots so the user sees something is happening.
                !isUser && msg.text.isBlank() -> {
                    Text(
                        text = "…",
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                // User messages are plain text. We keep @noteN
                // highlighting via AnnotatedString because users
                // don't typically send markdown; the mentions chip
                // is what matters.
                isUser -> {
                    Text(
                        text = renderWithMentions(msg.text),
                        color = Color.White,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }

                // Assistant replies run through the lightweight
                // Markdown renderer — handles **bold**, *italic*,
                // `code`, bullet lists, headings etc. Mirrors the
                // react-markdown pipeline on the web side so users
                // get the same reading experience on both surfaces.
                else -> {
                    MarkdownText(
                        text = msg.text,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        color = Color.White,
                        fontSize = 13.sp,
                    )
                }
            }
        }
        msg.source?.let { source ->
            if (!isUser) SourceBadge(source)
        }
    }
}

@Composable
private fun SourceBadge(source: HybridAI.InferenceSource) {
    val (icon, label, bg, fg) = when (source) {
        HybridAI.InferenceSource.ON_DEVICE -> Quadruple(
            Icons.Filled.Memory,
            "on-device · free · offline",
            Color(0xFF14432E),
            Color(0xFF3ECF8E),
        )
        HybridAI.InferenceSource.CLOUD -> Quadruple(
            Icons.Filled.Cloud,
            "cloud · Firebase AI Logic",
            Color(0xFF14283C),
            Color(0xFF6EB7FF),
        )
        HybridAI.InferenceSource.UNKNOWN -> Quadruple(
            Icons.Filled.Cloud,
            "cloud",
            Color(0xFF14283C),
            Color(0xFF6EB7FF),
        )
    }
    Row(
        modifier = Modifier
            .padding(top = 4.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(10.dp))
        Spacer(Modifier.width(4.dp))
        Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun HybridComposer(
    input: String,
    onInputChange: (String) -> Unit,
    isSending: Boolean,
    onStop: () -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.weight(1f),
            placeholder = { Text("Ask about this video…", fontSize = 13.sp) },
            singleLine = false,
            maxLines = 4,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (!isSending) onSend() }),
            shape = RoundedCornerShape(10.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = Color(0xFF14161C),
                unfocusedContainerColor = Color(0xFF14161C),
                focusedBorderColor = Color(0xFF3ECF8E),
                unfocusedBorderColor = Color(0xFF20232A),
                cursorColor = Color(0xFF3ECF8E),
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
            ),
        )
        Spacer(Modifier.width(8.dp))
        if (isSending) {
            FilledIconButton(
                onClick = onStop,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFFFF3B30),
                ),
            ) {
                Icon(Icons.Filled.Stop, contentDescription = "Stop", tint = Color.White)
            }
        } else {
            FilledIconButton(
                onClick = onSend,
                enabled = input.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = Color(0xFF3ECF8E),
                    disabledContainerColor = Color(0xFF20232A),
                ),
            ) {
                Icon(Icons.Filled.Send, contentDescription = "Send", tint = Color.White)
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Prompt building
// ---------------------------------------------------------------------------

/**
 * Build the system instruction the model sees on every turn. Mirrors
 * the web `SYSTEM_PROMPT` helper in [hybrid-chat.tsx]:
 *
 *   - Set persona + video context
 *   - Ask for concise Markdown
 *   - If the user mentioned any `@noteN`, inject those notes verbatim
 *     with their timestamps so the model answers from them.
 *
 * Android doesn't have a transcript-RAG pipeline yet (that's a
 * post-hackathon follow-up) so grounding comes from the user's own
 * captured notes exclusively.
 */
private fun buildSystemPrompt(
    videoTitle: String,
    videoId: String,
    frames: List<CapturedFrame>,
    userText: String,
): String {
    val header = """
        You are a concise study assistant helping a student understand a YouTube video.
        Current video: ${videoTitle.ifBlank { "(unknown title)" }} (id: $videoId).

        Answer in Markdown. Use short headings and bullet lists. Keep
        answers under 250 words unless the user explicitly asks for
        detail. When you reference a moment in the video, cite the
        timestamp in square brackets like [2:35].
    """.trimIndent()

    val referenced = resolveNoteMentions(userText, frames)
    if (referenced.isEmpty()) return header

    val notesBlock = referenced.joinToString("\n") { (ordinal, frame) ->
        val label = frameTimestampLabel(frame, ordinal)
        val note = frame.note.ifBlank { "(no note)" }
        "Note $ordinal [$label]: $note"
    }
    return """
        $header

        THE USER REFERENCED THESE NOTES THEY CAPTURED WHILE WATCHING:
        $notesBlock

        When answering about a referenced note, cite its timestamp in
        square brackets so it stays clickable. Prefer the user's own
        note wording over your paraphrase when quoting them back.
    """.trimIndent()
}

/**
 * Parse `@note1`, `@note12`, etc. tokens out of the user's prompt.
 * Returns the ordered, de-duplicated list of (1-based ordinal, frame)
 * pairs that resolved against the current frames list.
 */
private fun resolveNoteMentions(
    text: String,
    frames: List<CapturedFrame>,
): List<Pair<Int, CapturedFrame>> {
    if (frames.isEmpty()) return emptyList()
    val regex = Regex("@note(\\d+)", RegexOption.IGNORE_CASE)
    val seen = mutableSetOf<Int>()
    val out = mutableListOf<Pair<Int, CapturedFrame>>()
    for (m in regex.findAll(text)) {
        val n = m.groupValues[1].toIntOrNull() ?: continue
        val idx = n - 1
        if (idx !in frames.indices) continue
        if (!seen.add(n)) continue
        out.add(n to frames[idx])
    }
    return out
}

/**
 * Derive a m:ss timestamp label for a captured frame. Android stores
 * frames with a wall-clock `timestamp` (millis since epoch) rather
 * than a video position, so we can't derive the true video time —
 * instead we label by ordinal position in the capture sequence, which
 * matches how the frames are displayed in the notes grid.
 */
private fun frameTimestampLabel(frame: CapturedFrame, ordinal: Int): String {
    // Placeholder — if a future revision records `videoPositionSec`
    // on CapturedFrame, format it as m:ss here.
    return "Note $ordinal"
}

// ---------------------------------------------------------------------------
// Rendering helpers
// ---------------------------------------------------------------------------

/**
 * Lightweight mention + citation highlighter. Returns the raw text
 * for now — Material Text doesn't natively support rich spans without
 * AnnotatedString. A later pass will swap this for a real
 * AnnotatedString builder that colors `@noteN` tokens emerald and
 * makes `[m:ss]` citations clickable (via onTimestampClick). Keeping
 * the function stub here means the ChatBubble doesn't need to change
 * when we upgrade.
 */
private fun renderWithMentions(text: String): String = text

/**
 * Small helper for 4-tuples; Kotlin stdlib tops out at Triple. The
 * primary-constructor properties get auto-generated component1..4
 * destructuring operators, so manual overrides would duplicate them.
 */
private data class Quadruple<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
