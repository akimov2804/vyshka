package ru.akimov.podhod

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import ru.akimov.podhod.ui.App

class MainActivity : ComponentActivity() {
    private lateinit var store: Store
    private lateinit var audio: Audio
    private val ear = Ear(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        audio = Audio(applicationContext)
        Buzz.init(applicationContext)
        Buzz.play = { n, v -> audio.fx(n, v) }
        setContent { App(store, audio, ear) }
    }

    override fun onStop() {
        super.onStop()
        store.background.intValue++
        ear.stop()
        audio.hush()
        audio.calm()
    }

    override fun onDestroy() {
        ear.stop()
        Buzz.play = null
        audio.release()
        super.onDestroy()
    }
}
