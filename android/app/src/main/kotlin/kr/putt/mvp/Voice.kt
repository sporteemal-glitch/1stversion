package kr.putt.mvp

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Spoken results, so the golfer does not have to look at the phone on the tripod. */
class Voice(private val ctx: Context) {
    private var ready = false
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { st ->
        if (st == TextToSpeech.SUCCESS) {
            val r = tts.setLanguage(Locale.KOREAN)
            ready = r != TextToSpeech.LANG_MISSING_DATA && r != TextToSpeech.LANG_NOT_SUPPORTED
            tts.setSpeechRate(1.1f)
        }
    }

    val enabled: Boolean get() = Settings.voiceOn(ctx)

    /** [interrupt] drops what is being said (results replace prompts). */
    fun say(text: String, interrupt: Boolean = false) {
        if (!ready || !enabled) return
        tts.speak(text, if (interrupt) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, text.hashCode().toString())
    }

    fun close() { tts.stop(); tts.shutdown() }
}
