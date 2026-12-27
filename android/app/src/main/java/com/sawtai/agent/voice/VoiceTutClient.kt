package com.sawtai.agent.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * Egyptian Arabic neural voice client powered by open-source VoiceTut-TTS
 * (Apache-2.0 — native Cairo Egyptian female speakers: Hanan, Yasmin, Sarah, Mariam, Rana, Yara, Hadeer).
 *
 * Defaults to speaker "Hanan" ("حنان") and cycles cleanly across live VoiceTut Gradio Spaces
 * (or a user-hosted VoiceTut URL) with optional free HuggingFace token (hf_...) for full ZeroGPU quota.
 */
class VoiceTutClient(private val context: Context) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(28, TimeUnit.SECONDS)
        .writeTimeout(7, TimeUnit.SECONDS)
        .build()

    private val jsonMedia = "application/json; charset=utf-8".toMediaType()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var activePlayer: MediaPlayer? = null

    fun stop() {
        runCatching {
            activePlayer?.stop()
            activePlayer?.release()
        }
        activePlayer = null
    }

    suspend fun speakEgyptian(
        text: String,
        speaker: String = DEFAULT_SPEAKER,
        hfToken: String = "",
        customBaseUrl: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val cleanText = text.trim().take(360)
            if (cleanText.isBlank()) return@withContext Result.success(Unit)
            val chosenSpeaker = speaker.trim().ifBlank { DEFAULT_SPEAKER }
            val token = hfToken.trim()

            var audioBytes: ByteArray? = null
            var lastErr: Exception? = null

            val cleanCustom = customBaseUrl.trim().trimEnd('/')
            val routes = buildList {
                if (cleanCustom.isNotBlank()) {
                    add(SpaceRoute(cleanCustom, RouteKind.ONESHOT_B))
                    add(SpaceRoute(cleanCustom, RouteKind.TASHKEEL_GENERATE))
                    add(SpaceRoute(cleanCustom, RouteKind.SYNTHESIZE))
                }
                add(SpaceRoute("https://hugging-apps-voicetut-egyptian-tashkeel.hf.space", RouteKind.TASHKEEL_GENERATE))
                add(SpaceRoute("https://a7mid-voicetut-tts.hf.space", RouteKind.ONESHOT_B))
                add(SpaceRoute("https://danibrahim-voicetut-tts.hf.space", RouteKind.ONESHOT_B))
            }

            for (route in routes) {
                try {
                    val wav = synthesizeViaGradio(route, cleanText, chosenSpeaker, token)
                    if (wav.isNotEmpty()) {
                        audioBytes = wav
                        break
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    lastErr = e
                }
            }

            val finalWav = audioBytes ?: throw (lastErr ?: IllegalStateException("VoiceTut unavailable"))
            playWavBytes(finalWav)
            Result.success(Unit)
        } catch (e: CancellationException) {
            stop()
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun synthesizeViaGradio(
        route: SpaceRoute,
        text: String,
        speaker: String,
        hfToken: String
    ): ByteArray {
        val (endpoint, payload) = when (route.kind) {
            RouteKind.TASHKEEL_GENERATE -> "/gradio_api/call/generate" to buildJsonObject {
                put(
                    "data",
                    buildJsonArray {
                        add(JsonPrimitive(text))
                        add(JsonPrimitive(speaker))
                        add(JsonPrimitive(32))
                        add(JsonPrimitive(2.0))
                        add(JsonPrimitive(1.0))
                        add(JsonPrimitive(true))
                    }
                )
            }.toString()
            RouteKind.ONESHOT_B -> "/gradio_api/call/run_b_oneshot" to buildJsonObject {
                put(
                    "data",
                    buildJsonArray {
                        add(JsonPrimitive(speaker))
                        add(JsonPrimitive(text))
                        add(JsonPrimitive("العربية (Egyptian)"))
                        add(JsonPrimitive(48))
                        add(JsonPrimitive(2.5))
                        add(JsonPrimitive(1.0))
                        add(JsonPrimitive(true))
                    }
                )
            }.toString()
            RouteKind.SYNTHESIZE -> "/gradio_api/call/synthesize" to buildJsonObject {
                put(
                    "data",
                    buildJsonArray {
                        add(JsonPrimitive(text))
                        add(JsonPrimitive("arz"))
                        add(JsonPrimitive("speaker"))
                        add(JsonPrimitive(speaker))
                        add(kotlinx.serialization.json.JsonNull)
                        add(JsonPrimitive(""))
                        add(JsonPrimitive(32))
                        add(JsonPrimitive(2.0))
                        add(JsonPrimitive(1.0))
                        add(JsonPrimitive(true))
                    }
                )
            }.toString()
        }

        val postBuilder = Request.Builder()
            .url("${route.baseUrl}$endpoint")
            .post(payload.toRequestBody(jsonMedia))
        if (hfToken.isNotBlank()) {
            postBuilder.header("Authorization", "Bearer $hfToken")
        }

        val eventId = client.newCall(postBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val root = json.parseToJsonElement(resp.body?.string().orEmpty()).jsonObject
            root["event_id"]?.jsonPrimitive?.content ?: error("No event_id")
        }

        val sseBuilder = Request.Builder()
            .url("${route.baseUrl}$endpoint/$eventId")
            .get()
        if (hfToken.isNotBlank()) {
            sseBuilder.header("Authorization", "Bearer $hfToken")
        }

        val sseBody = client.newCall(sseBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("SSE HTTP ${resp.code}")
            resp.body?.string().orEmpty()
        }

        val audioUrl = extractAudioUrlFromSse(sseBody, route.baseUrl)
            ?: error("No audio URL in SSE")

        val audioReq = Request.Builder().url(audioUrl).get()
        if (hfToken.isNotBlank()) {
            audioReq.header("Authorization", "Bearer $hfToken")
        }
        return client.newCall(audioReq.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("WAV HTTP ${resp.code}")
            resp.body?.bytes() ?: error("Empty WAV body")
        }
    }

    internal fun extractAudioUrlFromSse(sse: String, baseUrl: String): String? =
        parseAudioUrlFromSse(sse, baseUrl, json)

    private suspend fun playWavBytes(wavBytes: ByteArray) {
        stop()
        val cacheFile = File(context.cacheDir, "layla_voicetut_reply.wav")
        cacheFile.writeBytes(wavBytes)

        suspendCancellableCoroutine<Unit> { cont ->
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                setDataSource(cacheFile.absolutePath)
                setOnPreparedListener { player ->
                    if (cont.isActive) player.start() else runCatching { player.release() }
                }
                setOnCompletionListener { player ->
                    runCatching { player.release() }
                    if (activePlayer === player) activePlayer = null
                    if (cont.isActive) cont.resume(Unit)
                }
                setOnErrorListener { player, _, _ ->
                    runCatching { player.release() }
                    if (activePlayer === player) activePlayer = null
                    if (cont.isActive) cont.resume(Unit)
                    true
                }
            }
            activePlayer = mp
            cont.invokeOnCancellation {
                runCatching {
                    mp.stop()
                    mp.release()
                }
                if (activePlayer === mp) activePlayer = null
            }
            mp.prepareAsync()
        }
    }

    enum class RouteKind { TASHKEEL_GENERATE, ONESHOT_B, SYNTHESIZE }
    data class SpaceRoute(val baseUrl: String, val kind: RouteKind)

    companion object {
        const val DEFAULT_SPEAKER = "Hanan"
        val FEMALE_SPEAKERS = listOf(
            "Hanan" to "حنان (الافتراضي ★)",
            "Yasmin" to "ياسمين (شبابي)",
            "Sarah" to "سارة (دافي)",
            "Mariam" to "مريم (طبيعي)",
            "Rana" to "رنا (هادي)",
            "Yara" to "يارا (ناعم)",
            "Hadeer" to "هدير"
        )

        internal fun parseAudioUrlFromSse(
            sse: String,
            baseUrl: String,
            jsonParser: Json = Json { ignoreUnknownKeys = true }
        ): String? {
            var lastEvent = ""
            for (rawLine in sse.lines()) {
                val line = rawLine.trim()
                if (line.startsWith("event:")) {
                    lastEvent = line.removePrefix("event:").trim()
                } else if (line.startsWith("data:") && lastEvent != "error") {
                    val jsonPart = line.removePrefix("data:").trim()
                    if (jsonPart.startsWith("[")) {
                        val found = runCatching {
                            val arr = jsonParser.parseToJsonElement(jsonPart).jsonArray
                            val firstObj = arr.firstOrNull()?.jsonObject ?: return@runCatching null
                            val url = firstObj["url"]?.jsonPrimitive?.content
                            if (!url.isNullOrBlank()) {
                                url
                            } else {
                                val path = firstObj["path"]?.jsonPrimitive?.content
                                if (!path.isNullOrBlank()) "${baseUrl.trimEnd('/')}/gradio_api/file=$path" else null
                            }
                        }.getOrNull()
                        if (!found.isNullOrBlank()) return found
                    }
                }
            }
            return null
        }
    }
}
