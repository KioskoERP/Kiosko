package com.naxa.core.ai

import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent

/** Android speech input; the transcript must be displayed for explicit user confirmation. */
object AndroidVoiceQuestionInput {
    fun intent(context: Context, languageTag: String): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (languageTag.startsWith("fr", true)) "fr-CM" else "en-US")
        putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(com.naxa.core.R.string.assistant_voice_prompt))
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    }
    fun requiresConfirmation(): Boolean = true
}
