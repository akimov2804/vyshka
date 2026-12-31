package ru.akimov.podhod

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Команды голосом. Речь распознаёт служба телефона, у нас только текст. */
class Ear(private val act: ComponentActivity) {
    private var rec: SpeechRecognizer? = null
    private var then: ((Boolean) -> Unit)? = null
    private val ask =
        act.registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok: Boolean ->
            then?.invoke(ok)
            then = null
        }
    var on = false
        private set

    /** done(текст, ошибка): ровно один вызов на одно нажатие. */
    fun listen(done: (String?, String?) -> Unit) {
        if (on) {
            stop()
            done(null, null)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(act)) {
            done(null, "На телефоне нет распознавания речи")
            return
        }
        if (
            act.checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
                PackageManager.PERMISSION_GRANTED
        ) {
            then = { ok ->
                if (ok) start(done) else done(null, "Без микрофона команды голосом не работают")
            }
            ask.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        start(done)
    }

    private fun start(done: (String?, String?) -> Unit) {
        rec?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(act)
        rec = r
        on = true
        fun end(t: String?, e: String?) {
            if (!on) return
            on = false
            done(t, e)
        }
        r.setRecognitionListener(
            object : RecognitionListener {
                override fun onReadyForSpeech(b: Bundle?) {}

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(f: Float) {}

                override fun onBufferReceived(b: ByteArray?) {}

                override fun onEndOfSpeech() {}

                override fun onEvent(e: Int, b: Bundle?) {}

                override fun onPartialResults(b: Bundle?) {}

                override fun onError(e: Int) =
                    end(
                        null,
                        when (e) {
                            SpeechRecognizer.ERROR_NO_MATCH,
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Не расслышал"
                            SpeechRecognizer.ERROR_NETWORK,
                            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Распознаванию нужен интернет"
                            else -> "Не вышло, попробуйте ещё раз"
                        },
                    )

                override fun onResults(b: Bundle?) =
                    end(
                        b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull(),
                        null,
                    )
            }
        )
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ru-RU")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        )
    }

    fun stop() {
        on = false
        rec?.cancel()
        rec?.destroy()
        rec = null
    }
}
