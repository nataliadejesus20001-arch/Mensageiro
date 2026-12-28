package com.example.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import java.io.File

data class RecordedVoiceNote(
    val bytes: ByteArray,
    val durationSec: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RecordedVoiceNote) return false
        return durationSec == other.durationSec && bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + durationSec.hashCode()
}

class VoiceNoteHelper(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAtMs: Long = 0L
    private var player: MediaPlayer? = null

    fun startRecording(): Result<Unit> = runCatching {
        stopRecordingInternal()
        val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        outputFile = file
        val rec = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }
        rec.apply {
            setAudioSource(MediaRecorder.AudioSource.MIC)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            setAudioEncodingBitRate(32000)
            setAudioSamplingRate(16000)
            setMaxDuration(25000)
            setOutputFile(file.absolutePath)
            prepare()
            start()
        }
        recorder = rec
        startedAtMs = System.currentTimeMillis()
    }

    fun stopAndRead(): Result<RecordedVoiceNote> = runCatching {
        val elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(1L)
        stopRecordingInternal()
        val file = outputFile ?: error("Nenhum áudio gravado.")
        val bytes = file.readBytes()
        file.delete()
        outputFile = null
        require(bytes.isNotEmpty()) { "Áudio vazio." }
        RecordedVoiceNote(bytes = bytes, durationSec = elapsedSec)
    }

    fun cancelRecording() {
        stopRecordingInternal()
        outputFile?.delete()
        outputFile = null
    }

    private fun stopRecordingInternal() {
        runCatching {
            recorder?.stop()
        }
        runCatching {
            recorder?.release()
        }
        recorder = null
    }

    fun playAudioBytes(
        cacheKey: String,
        bytes: ByteArray,
        onCompleted: () -> Unit
    ): Result<Unit> = runCatching {
        stopPlayback()
        val tempFile = File(context.cacheDir, "play_${cacheKey.hashCode()}.m4a")
        tempFile.writeBytes(bytes)
        val mp = MediaPlayer().apply {
            setDataSource(tempFile.absolutePath)
            setOnCompletionListener {
                tempFile.delete()
                onCompleted()
            }
            prepare()
            start()
        }
        player = mp
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
        }
        runCatching {
            player?.release()
        }
        player = null
    }

    fun releaseAll() {
        cancelRecording()
        stopPlayback()
    }
}
