package com.barksandbytes.spelling.audio

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.util.Log
import java.io.File

/** Records the parent saying a word, as AAC in an .m4a file. */
class VoiceRecorder(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var file: File? = null

    val recording: Boolean get() = recorder != null

    fun start(target: File) {
        stop()
        @Suppress("DEPRECATION")
        val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        r.setAudioSource(MediaRecorder.AudioSource.MIC)
        r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
        r.setAudioSamplingRate(44100)
        r.setAudioEncodingBitRate(96_000)
        r.setOutputFile(target.path)
        r.prepare()
        r.start()
        recorder = r
        file = target
    }

    /** Stops recording. Returns false (and deletes the file) if nothing usable was recorded. */
    fun stop(): Boolean {
        val r = recorder ?: return false
        recorder = null
        val ok = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            // Thrown when stop() comes straight after start(), before any audio arrived.
            Log.w("VoiceRecorder", "Recording too short", e)
            false
        } finally {
            r.release()
        }
        if (!ok) file?.delete()
        file = null
        return ok
    }
}

/** Plays recordings and the small built-in sounds. */
class VoicePlayer {
    private var player: MediaPlayer? = null
    private val tones = try {
        ToneGenerator(AudioManager.STREAM_MUSIC, 80)
    } catch (e: RuntimeException) {
        null
    }

    fun play(file: File, onDone: () -> Unit = {}) {
        stop()
        if (!file.exists()) {
            onDone(); return
        }
        try {
            player = MediaPlayer().apply {
                setDataSource(file.path)
                setOnCompletionListener { onDone() }
                prepare()
                start()
            }
        } catch (e: Exception) {
            Log.w("VoicePlayer", "Couldn't play $file", e)
            onDone()
        }
    }

    fun stop() {
        player?.release()
        player = null
    }

    fun cheer() {
        tones?.startTone(ToneGenerator.TONE_PROP_ACK, 300)
    }

    fun oops() {
        tones?.startTone(ToneGenerator.TONE_PROP_NACK, 200)
    }

    fun release() {
        stop()
        tones?.release()
    }
}
