package com.ibnkabed.cinemataste

import android.content.Context
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.ai
import com.google.firebase.ai.ondevice.DownloadStatus
import com.google.firebase.ai.ondevice.FirebaseAIOnDevice
import com.google.firebase.ai.ondevice.OnDeviceModelStatus
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory
import com.google.firebase.remoteconfig.remoteConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/** The contest build: Firebase AI Logic hybrid inference (Gemini Nano on the phone first, Gemini in the cloud otherwise). */
val AiFactory = AiProvider { context ->
    if (BuildConfig.FB_API_KEY.isBlank()) null else runCatching { HybridCinemaAi(context) }
        .onFailure { Log.e("HybridCinemaAi", "Firebase setup failed", it) }.getOrNull()
}

@OptIn(PublicPreviewAPI::class)
class HybridCinemaAi(context: Context) : CinemaAi {
    private val tag = "HybridCinemaAi"

    init {
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(context, FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FB_API_KEY).setApplicationId(BuildConfig.FB_APP_ID)
                .setProjectId(BuildConfig.FB_PROJECT_ID).setGcmSenderId(BuildConfig.FB_SENDER_ID).build())
        }
        // The App Check debug provider keeps its secret in these preferences; a pre-registered token is seeded once.
        if (BuildConfig.APPCHECK_TOKEN.isNotBlank()) {
            val prefs = context.getSharedPreferences("com.google.firebase.appcheck.debug.store." + FirebaseApp.getInstance().persistenceKey, Context.MODE_PRIVATE)
            if (!prefs.contains("com.google.firebase.appcheck.debug.DEBUG_SECRET"))
                prefs.edit().putString("com.google.firebase.appcheck.debug.DEBUG_SECRET", BuildConfig.APPCHECK_TOKEN).apply()
        }
        Firebase.appCheck.installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
        Firebase.remoteConfig.setDefaultsAsync(mapOf(CLOUD_MODEL to "gemini-3.5-flash-lite", MODE to "PREFER_ON_DEVICE"))
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { Firebase.remoteConfig.fetchAndActivate().await() }
            runCatching {
                if (FirebaseAIOnDevice.checkStatus() == OnDeviceModelStatus.DOWNLOADABLE)
                    FirebaseAIOnDevice.download().collect { if (it is DownloadStatus.DownloadCompleted) Log.i(tag, "Gemini Nano ready") }
            }
        }
    }

    private fun model(json: Schema? = null): GenerativeModel {
        val rc = Firebase.remoteConfig
        val mode = when (rc.getString(MODE)) {
            "ONLY_ON_DEVICE" -> InferenceMode.ONLY_ON_DEVICE
            "PREFER_IN_CLOUD" -> InferenceMode.PREFER_IN_CLOUD
            "ONLY_IN_CLOUD" -> InferenceMode.ONLY_IN_CLOUD
            else -> InferenceMode.PREFER_ON_DEVICE
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = rc.getString(CLOUD_MODEL).ifBlank { "gemini-3.5-flash-lite" },
            generationConfig = json?.let { s -> generationConfig { responseMimeType = "application/json"; responseSchema = s } },
            onDeviceConfig = OnDeviceConfig(mode = mode),
        )
    }

    private fun onDevice(r: GenerateContentResponse) = r.inferenceSource.toString().contains("DEVICE", ignoreCase = true)
    private fun lang(l: String) = if (l == "ar") "Arabic" else "English"

    override suspend fun status(): String = runCatching {
        when (FirebaseAIOnDevice.checkStatus()) {
            OnDeviceModelStatus.AVAILABLE -> "Gemini Nano is ready on this phone. Your taste stays on the phone; the cloud is the fallback."
            OnDeviceModelStatus.DOWNLOADING -> "Gemini Nano is downloading. Until then, Gemini in the cloud answers."
            OnDeviceModelStatus.DOWNLOADABLE -> "Gemini Nano can be downloaded on this phone. Until then, Gemini in the cloud answers."
            else -> "This phone has no on-device model. Gemini in the cloud answers through Firebase AI Logic."
        }
    }.getOrElse { "On-device status unavailable. Gemini in the cloud answers through Firebase AI Logic." }

    override suspend fun fit(title: Title, profile: Profile, language: String): Fit {
        val schema = Schema.obj(mapOf(
            "score" to Schema.integer(), "reasons" to Schema.array(Schema.string()), "risk" to Schema.string(),
            "story" to Schema.integer(), "characters" to Schema.integer(), "pace" to Schema.integer(),
            "atmosphere" to Schema.integer(), "ending" to Schema.integer(),
        ))
        val prompt = """
            You judge whether a film or series fits ONE viewer's taste. Use only the viewer's journal below and the synopsis.
            Return a score from 0 to 100 (50 = no signal either way), up to three short reasons tied to titles or lenses in the journal,
            and one short risk (what might disappoint this viewer). Write reasons and risk in ${lang(language)}.
            Also score each of the five lenses 0 to 100 for how well this title should satisfy THIS viewer on it:
            story, characters, pace, atmosphere, ending.
            Viewer's journal:
            ${tasteBrief(profile).ifBlank { "No titles rated yet." }}
            Candidate: ${title.name}${title.year?.let { " ($it)" } ?: ""}${if (title.series) ", series" else ", film"}; genres: ${title.genres.joinToString().ifBlank { "unknown" }}
            Synopsis: ${title.synopsis.ifBlank { "not given" }}
        """.trimIndent()
        val r = model(schema).generateContent(prompt)
        val o = JSONObject(r.text ?: "{}")
        val reasons = o.optJSONArray("reasons")
        return Fit(o.optInt("score", 50).coerceIn(0, 100),
            (0 until (reasons?.length() ?: 0)).map { reasons!!.getString(it) }.take(3), o.optString("risk"), onDevice(r),
            Lens.entries.filter { o.has(it.name.lowercase()) }.associateWith { o.getInt(it.name.lowercase()).coerceIn(0, 100) })
    }

    override suspend fun portrait(profile: Profile, language: String): AiText {
        val prompt = """
            Describe this viewer's taste back to them in ${lang(language)}, in 4 short sentences, second person, concrete:
            what they love, what they avoid, and one non-obvious pattern. Use only this journal:
            ${tasteBrief(profile).ifBlank { "No titles rated yet." }}
        """.trimIndent()
        val r = model().generateContent(prompt)
        return AiText(clean(r.text), onDevice(r))
    }

    override suspend fun tonight(mood: String, candidates: List<Pair<Title, Int>>, profile: Profile, language: String): AiText {
        val list = candidates.take(15).joinToString("\n") { (t, s) -> "- ${t.name} (fit $s/100; ${t.genres.joinToString()}): ${t.synopsis.take(220)}" }
        val prompt = """
            Pick ONE title from this viewer's watchlist for tonight and say why in two sentences, in ${lang(language)}.
            Tonight's mood: ${mood.ifBlank { "no preference" }}
            Viewer's journal: ${tasteBrief(profile).ifBlank { "No titles rated yet." }}
            Watchlist:
            $list
            Start the answer with the title's name.
        """.trimIndent()
        val r = model().generateContent(prompt)
        return AiText(clean(r.text), onDevice(r))
    }

    /** Answers are shown as plain text: drop markdown emphasis and turn list stars into bullets. */
    private fun clean(s: String?) = s.orEmpty().replace("**", "").replace(Regex("\\*([^*\\n]+)\\*"), "$1").replace(Regex("(?m)^\\s*[*-]\\s+"), "• ").trim()

    companion object {
        const val CLOUD_MODEL = "cloud_model"
        const val MODE = "inference_mode"
    }
}
