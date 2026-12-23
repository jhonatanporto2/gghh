package com.example.jinglelanterna

import android.app.Activity
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Bundle
import android.os.SystemClock
import android.widget.Button
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

class MainActivity : Activity() {
    private val rate = 44100
    private val beat = 0.32 // segundos por tempo (menor = mais rápido)

    // nota:duração em tempos
    private val song = ("E:1 E:1 E:2 E:1 E:1 E:2 E:1 G:1 C:1.5 D:.5 E:4 " +
        "F:1 F:1 F:1.5 F:.5 F:1 E:1 E:1 E:.5 E:.5 E:1 D:1 D:1 E:1 D:2 G:2 " +
        "E:1 E:1 E:2 E:1 E:1 E:2 E:1 G:1 C:1.5 D:.5 E:4 " +
        "F:1 F:1 F:1.5 F:.5 F:1 E:1 E:1 E:.5 E:.5 G:1 G:1 F:1 D:1 C:4")

    private val freqs = mapOf(
        "C" to 523.25, "D" to 587.33, "E" to 659.25,
        "F" to 698.46, "G" to 783.99
    )

    @Volatile private var playing = false
    private var worker: Thread? = null
    private lateinit var button: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        button = Button(this).apply {
            text = "▶ Tocar Jingle Bells"
            textSize = 24f
            setOnClickListener { if (playing) stop() else start() }
        }
        setContentView(button)
    }

    private fun start() {
        stop()
        playing = true
        button.text = "■ Parar"
        worker = Thread { play() }.also { it.start() }
    }

    private fun stop() {
        playing = false
        worker?.join(1000)
        button.text = "▶ Tocar Jingle Bells"
    }

    private fun play() {
        val samples = ArrayList<Short>()
        val lightOn = ArrayList<IntRange>()

        for (note in song.split(" ")) {
            val (name, duration) = note.split(":")
            val total = (duration.toDouble() * beat * rate).toInt()
            val sound = (total * 0.75).toInt()
            val first = samples.size
            lightOn.add(first until first + sound)
            for (i in 0 until total) {
                val fade = if (i < sound) min(1.0, min(i, sound - i) / 400.0) else 0.0
                val wave = sin(2 * PI * freqs.getValue(name) * i / rate)
                samples.add((wave * fade * 28000).toInt().toShort())
            }
        }

        val pcm = samples.toShortArray()
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA).build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(rate)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()

        val camera = getSystemService(CAMERA_SERVICE) as CameraManager
        var id: String? = null
        var lit = false

        fun torch(on: Boolean) {
            try { id?.let { camera.setTorchMode(it, on) } } catch (_: Exception) {}
            lit = on
        }

        try {
            id = camera.cameraIdList.firstOrNull {
                camera.getCameraCharacteristics(it)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            track.write(pcm, 0, pcm.size)
            track.play()
            val limit = SystemClock.elapsedRealtime() + pcm.size * 1000L / rate + 1000
            var n = 0
            // a luz segue a posição real do áudio, então não perde a sincronia
            while (playing && SystemClock.elapsedRealtime() < limit) {
                val pos = track.playbackHeadPosition
                if (pos >= pcm.size) break
                while (n < lightOn.lastIndex && pos >= lightOn[n + 1].first) n++
                val want = pos in lightOn[n]
                if (want != lit) torch(want)
                Thread.sleep(5)
            }
        } finally {
            torch(false)
            track.release()
            playing = false
            runOnUiThread { if (!playing) button.text = "▶ Tocar Jingle Bells" }
        }
    }

    override fun onStop() {
        stop()
        super.onStop()
    }
}