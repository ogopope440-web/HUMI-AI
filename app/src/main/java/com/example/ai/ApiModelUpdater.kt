package com.example.ai

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class ApiModelOption(
    val id: String,
    val displayName: String,
    val subtitle: String = "",
    val isRecommended: Boolean = false
)

data class ElevenRemoteVoice(
    val voiceId: String,
    val name: String,
    val category: String = "",
    val accent: String = ""
)

object ApiModelUpdater {

    const val DEFAULT_GEMINI_MODEL = "gemini-2.5-flash"
    const val DEFAULT_GROQ_MODEL = "llama-3.3-70b-versatile"
    const val DEFAULT_ELEVENLABS_MODEL = "eleven_multilingual_v2"

    private val moshi = Moshi.Builder().build()
    private val mapType = Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)
    private val listType = Types.newParameterizedType(List::class.java, Any::class.java)
    private val listAdapter = moshi.adapter<List<Any?>>(listType)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    val defaultGeminiModels: List<ApiModelOption> = listOf(
        ApiModelOption("gemini-2.5-flash", "Gemini 2.5 Flash", "Recommended • Fast, smart & Bengali-ready", true),
        ApiModelOption("gemini-2.5-pro", "Gemini 2.5 Pro", "Deep reasoning & complex instructions"),
        ApiModelOption("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite", "Ultra-fast & lightweight"),
        ApiModelOption("gemini-3-flash-preview", "Gemini 3 Flash Preview", "Next-gen fast preview"),
        ApiModelOption("gemini-2.0-flash", "Gemini 2.0 Flash", "Stable fallback")
    )

    val defaultGroqModels: List<ApiModelOption> = listOf(
        ApiModelOption("llama-3.3-70b-versatile", "Llama 3.3 70B Versatile", "Recommended • Great Bengali & JSON tools", true),
        ApiModelOption("meta-llama/llama-4-scout-17b-16e-instruct", "Llama 4 Scout 17B", "Latest Llama 4 fast model"),
        ApiModelOption("meta-llama/llama-4-maverick-17b-128e-instruct", "Llama 4 Maverick 17B", "Latest Llama 4 high capability"),
        ApiModelOption("qwen/qwen3-32b", "Qwen 3 32B", "Strong multilingual & reasoning"),
        ApiModelOption("openai/gpt-oss-120b", "GPT-OSS 120B", "Flagship open-weight reasoning"),
        ApiModelOption("openai/gpt-oss-20b", "GPT-OSS 20B", "Ultra-fast open-weight"),
        ApiModelOption("llama-3.1-8b-instant", "Llama 3.1 8B Instant", "Lowest latency instant reply")
    )

    val defaultElevenLabsModels: List<ApiModelOption> = listOf(
        ApiModelOption("eleven_multilingual_v2", "Eleven Multilingual v2", "Recommended • Best Bengali & expressive speech", true),
        ApiModelOption("eleven_flash_v2_5", "Eleven Flash v2.5", "Ultra-low latency (~75ms) • 32 languages"),
        ApiModelOption("eleven_turbo_v2_5", "Eleven Turbo v2.5", "Balanced clarity & speed"),
        ApiModelOption("eleven_v3", "Eleven v3", "Newest expressive speech model")
    )

    private val deprecatedGeminiIds = setOf(
        "gemini-pro",
        "gemini-pro-vision",
        "gemini-1.0-pro",
        "gemini-1.5-flash",
        "gemini-1.5-flash-8b",
        "gemini-1.5-pro"
    )

    private val deprecatedGroqIds = setOf(
        "llama3-70b-8192",
        "llama3-8b-8192",
        "llama-3.1-70b-versatile",
        "llama-3.2-90b-vision-preview",
        "llama-3.2-11b-vision-preview",
        "mixtral-8x7b-32768",
        "gemma-7b-it",
        "gemma2-9b-it"
    )

    fun migrateGeminiModelIfDeprecated(modelId: String): String {
        val clean = modelId.trim().removePrefix("models/")
        if (clean.isBlank() || clean in deprecatedGeminiIds) return DEFAULT_GEMINI_MODEL
        return clean
    }

    fun migrateGroqModelIfDeprecated(modelId: String): String {
        val clean = modelId.trim()
        if (clean.isBlank() || clean in deprecatedGroqIds) return DEFAULT_GROQ_MODEL
        return clean
    }

    fun normalizeElevenLabsModel(modelId: String): String {
        return modelId.trim().ifBlank { DEFAULT_ELEVENLABS_MODEL }
    }

    fun pickLatestGeminiModel(models: List<ApiModelOption>): String {
        val chatModels = models.filter { opt ->
            val id = opt.id.lowercase()
            "tts" !in id &&
                "image" !in id &&
                "robotics" !in id &&
                "computer-use" !in id &&
                "deep-research" !in id &&
                "gemma" !in id
        }.ifEmpty { models }

        return chatModels.maxByOrNull { opt ->
            val id = opt.id.lowercase()
            when {
                id.startsWith("gemini-4") && ("flash" in id || "hydrogen" in id) -> 100
                id.startsWith("gemini-4") -> 95
                id.startsWith("gemini-3") && "flash" in id && "lite" !in id -> 90
                id.startsWith("gemini-3") && "lite" !in id -> 85
                id == "gemini-2.5-flash" -> 80
                id.startsWith("gemini-2.5") && "flash" in id && "lite" !in id -> 78
                id.startsWith("gemini-2.5") && "pro" in id -> 74
                id.startsWith("gemini-2.5") -> 70
                "flash" in id -> 60
                else -> 40
            }
        }?.id ?: DEFAULT_GEMINI_MODEL
    }

    fun pickLatestGroqModel(models: List<ApiModelOption>): String {
        val chatModels = models.filter { opt ->
            val id = opt.id.lowercase()
            "guard" !in id && "whisper" !in id && "tts" !in id && "safeguard" !in id
        }.ifEmpty { models }

        return chatModels.maxByOrNull { opt ->
            val id = opt.id.lowercase()
            when {
                "llama-4-maverick" in id -> 100
                "llama-4-scout" in id -> 95
                "llama-4" in id -> 90
                id == "llama-3.3-70b-versatile" -> 85
                "qwen3" in id -> 80
                "gpt-oss-120b" in id -> 76
                "70b" in id -> 70
                else -> 45
            }
        }?.id ?: DEFAULT_GROQ_MODEL
    }

    fun pickLatestElevenLabsModel(models: List<ApiModelOption>): String {
        return models.maxByOrNull { opt ->
            val id = opt.id.lowercase()
            when {
                id == "eleven_v3" -> 100
                id == "eleven_flash_v2_5" -> 90
                id == "eleven_multilingual_v2" -> 85
                id == "eleven_turbo_v2_5" -> 80
                else -> 40
            }
        }?.id ?: DEFAULT_ELEVENLABS_MODEL
    }

    suspend fun fetchGeminiModels(apiKey: String): Result<List<ApiModelOption>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "Enter your Gemini API key first." }
            val req = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models?key=$cleanKey")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error(extractErrorMessage(raw, "HTTP ${resp.code}"))
                }
                val parsed = parseGeminiModelsJson(raw)
                if (parsed.isEmpty()) defaultGeminiModels else parsed
            }
        }
    }

    suspend fun fetchGroqModels(apiKeysCsv: String): Result<List<ApiModelOption>> = withContext(Dispatchers.IO) {
        runCatching {
            val keys = apiKeysCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            require(keys.isNotEmpty()) { "Enter your Groq API key first." }

            var lastError = "Failed to fetch Groq models"
            for (key in keys) {
                val req = Request.Builder()
                    .url("https://api.groq.com/openai/v1/models")
                    .header("Authorization", "Bearer $key")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (resp.isSuccessful) {
                        val parsed = parseGroqModelsJson(raw)
                        return@runCatching if (parsed.isEmpty()) defaultGroqModels else parsed
                    }
                    lastError = extractErrorMessage(raw, "HTTP ${resp.code}")
                    if (resp.code != 429) error(lastError)
                }
            }
            error(lastError)
        }
    }

    suspend fun fetchElevenLabsCatalog(
        apiKey: String
    ): Result<Pair<List<ApiModelOption>, List<ElevenRemoteVoice>>> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotEmpty()) { "Enter your ElevenLabs API key first." }

            val modelsReq = Request.Builder()
                .url("https://api.elevenlabs.io/v1/models")
                .header("xi-api-key", cleanKey)
                .get()
                .build()
            val models = httpClient.newCall(modelsReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("ElevenLabs HTTP ${resp.code}")
                parseElevenLabsModelsJson(raw).ifEmpty { defaultElevenLabsModels }
            }

            val voicesReq = Request.Builder()
                .url("https://api.elevenlabs.io/v1/voices")
                .header("xi-api-key", cleanKey)
                .get()
                .build()
            val voices = runCatching {
                httpClient.newCall(voicesReq).execute().use { resp ->
                    if (!resp.isSuccessful) emptyList()
                    else parseElevenLabsVoicesJson(resp.body?.string().orEmpty())
                }
            }.getOrDefault(emptyList())

            models to voices
        }
    }

    fun parseGeminiModelsJson(rawJson: String): List<ApiModelOption> {
        val root = runCatching { mapAdapter.fromJson(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root["models"] as? List<*> ?: return emptyList()
        val list = mutableListOf<ApiModelOption>()
        for (entry in arr) {
            val obj = entry as? Map<*, *> ?: continue
            val methods = (obj["supportedGenerationMethods"] as? List<*>)
                ?.mapNotNull { it as? String }
                .orEmpty()
            if ("generateContent" !in methods) continue

            val id = (obj["name"] as? String).orEmpty().removePrefix("models/").trim()
            if (id.isBlank()) continue
            val lower = id.lowercase()
            if ("embedding" in lower || "aqa" in lower || "imagen" in lower || "veo" in lower) continue

            val display = (obj["displayName"] as? String)?.takeIf { it.isNotBlank() } ?: id
            val desc = (obj["description"] as? String).orEmpty().trim().take(80)
            list += ApiModelOption(
                id = id,
                displayName = display,
                subtitle = desc,
                isRecommended = id == DEFAULT_GEMINI_MODEL || id.startsWith("gemini-3") || id.startsWith("gemini-4")
            )
        }
        return list.sortedWith(
            compareByDescending<ApiModelOption> { it.id == DEFAULT_GEMINI_MODEL }
                .thenByDescending { it.id.startsWith("gemini-4") || it.id.startsWith("gemini-3") }
                .thenByDescending { it.id.startsWith("gemini-2.5") }
                .thenByDescending { "flash" in it.id.lowercase() }
                .thenBy { it.id }
        )
    }

    fun parseGroqModelsJson(rawJson: String): List<ApiModelOption> {
        val root = runCatching { mapAdapter.fromJson(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root["data"] as? List<*> ?: return emptyList()
        val list = mutableListOf<ApiModelOption>()
        for (entry in arr) {
            val obj = entry as? Map<*, *> ?: continue
            val active = obj["active"] as? Boolean
            if (active == false) continue
            val id = (obj["id"] as? String).orEmpty().trim()
            if (id.isBlank()) continue
            val lower = id.lowercase()
            if ("whisper" in lower || "tts" in lower || "prompt-guard" in lower || "llama-guard" in lower) continue

            val owner = (obj["owned_by"] as? String).orEmpty().trim()
            val ctx = (obj["context_window"] as? Number)?.toInt() ?: 0
            val subtitle = buildString {
                if (owner.isNotBlank()) append(owner)
                if (ctx > 0) {
                    if (isNotEmpty()) append(" • ")
                    append("${ctx / 1024}k ctx")
                }
            }
            list += ApiModelOption(
                id = id,
                displayName = id.substringAfterLast("/").replace("-", " ")
                    .replaceFirstChar { it.uppercase() },
                subtitle = subtitle,
                isRecommended = id == DEFAULT_GROQ_MODEL || "llama-4" in lower || "qwen3" in lower
            )
        }
        return list.sortedWith(
            compareByDescending<ApiModelOption> { it.id == DEFAULT_GROQ_MODEL }
                .thenByDescending { "llama-4" in it.id.lowercase() }
                .thenByDescending { "70b" in it.id.lowercase() || "120b" in it.id.lowercase() }
                .thenBy { it.id }
        )
    }

    fun parseElevenLabsModelsJson(rawJson: String): List<ApiModelOption> {
        val trimmed = rawJson.trim()
        val arr: List<*> = if (trimmed.startsWith("[")) {
            runCatching { listAdapter.fromJson(trimmed) }.getOrNull() ?: return emptyList()
        } else {
            val root = runCatching { mapAdapter.fromJson(trimmed) }.getOrNull() ?: return emptyList()
            root["models"] as? List<*> ?: return emptyList()
        }
        val list = mutableListOf<ApiModelOption>()
        for (entry in arr) {
            val obj = entry as? Map<*, *> ?: continue
            val canTts = (obj["can_do_text_to_speech"] as? Boolean) ?: true
            if (!canTts) continue
            val id = (obj["model_id"] as? String).orEmpty().trim()
            if (id.isBlank()) continue
            val name = (obj["name"] as? String)?.takeIf { it.isNotBlank() } ?: id
            val desc = (obj["description"] as? String).orEmpty().trim().take(80)
            list += ApiModelOption(
                id = id,
                displayName = name,
                subtitle = desc,
                isRecommended = id == DEFAULT_ELEVENLABS_MODEL || id == "eleven_flash_v2_5" || id == "eleven_v3"
            )
        }
        return list.sortedWith(
            compareByDescending<ApiModelOption> { it.id == DEFAULT_ELEVENLABS_MODEL }
                .thenByDescending { "v3" in it.id || "v2_5" in it.id }
                .thenBy { it.id }
        )
    }

    fun parseElevenLabsVoicesJson(rawJson: String): List<ElevenRemoteVoice> {
        val root = runCatching { mapAdapter.fromJson(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root["voices"] as? List<*> ?: return emptyList()
        val list = mutableListOf<ElevenRemoteVoice>()
        for (entry in arr) {
            val obj = entry as? Map<*, *> ?: continue
            val id = (obj["voice_id"] as? String).orEmpty().trim()
            val name = (obj["name"] as? String).orEmpty().trim()
            if (id.isBlank() || name.isBlank()) continue
            val category = (obj["category"] as? String).orEmpty().trim()
            val labels = obj["labels"] as? Map<*, *>
            val gender = (labels?.get("gender") as? String).orEmpty().lowercase()
            val accent = (labels?.get("accent") as? String).orEmpty()
            if (gender == "male") continue
            list += ElevenRemoteVoice(
                voiceId = id,
                name = name,
                category = category,
                accent = accent
            )
        }
        return list
    }

    private fun extractErrorMessage(raw: String, fallback: String): String {
        val root = runCatching { mapAdapter.fromJson(raw) }.getOrNull() ?: return fallback
        val err = root["error"] as? Map<*, *> ?: return fallback
        return (err["message"] as? String)?.takeIf { it.isNotBlank() } ?: fallback
    }
}
