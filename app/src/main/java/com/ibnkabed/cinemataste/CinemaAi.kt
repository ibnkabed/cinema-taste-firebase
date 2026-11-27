package com.ibnkabed.cinemataste

import android.content.Context

/** Where a model's answer ran: on the phone (Gemini Nano) or in the cloud (Gemini). */
data class Fit(val score: Int, val reasons: List<String>, val risk: String, val onDevice: Boolean, val lenses: Map<Lens, Int> = emptyMap())
data class AiText(val text: String, val onDevice: Boolean)

/** AI features. Only the contest build has them; the HUAWEI build gets null from [AiFactory]. */
interface CinemaAi {
    suspend fun status(): String
    /** How well a title on the watchlist fits this user's taste, from its synopsis. */
    suspend fun fit(title: Title, profile: Profile, language: String): Fit
    /** The user's taste described back to them in a few sentences. */
    suspend fun portrait(profile: Profile, language: String): AiText
    /** One title from the watchlist for tonight's mood. */
    suspend fun tonight(mood: String, candidates: List<Pair<Title, Int>>, profile: Profile, language: String): AiText
}

fun interface AiProvider { fun create(context: Context): CinemaAi? }
