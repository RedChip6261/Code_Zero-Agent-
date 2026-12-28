package com.example.voice

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Low-latency bidirectional raw PCM audio engine for Gemini Live API:
 * - Capture: 16kHz mono PCM16 with AcousticEchoCanceler, NoiseSuppressor & RMS Voice Activity Detection
 * - Playback: 24kHz mono PCM16 streaming AudioTrack with instant interruption flush
 */
class LiveAudioEngine(private val scope: CoroutineScope) {

    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var recordJob: Job? = null

    private var audioTrack: AudioTrack? = null
    private val playbackLock = Any()

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    @SuppressLint("MissingPermission")
    fun startRecording(
        silenceGateEnabled: Boolean,
        bargeInEnabled: Boolean,
        onVoiceDetectedWhilePlaying: () -> Unit,
        onPcmChunk: (ByteArray) -> Unit
    ): Boolean {
        stopRecording()
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        return runCatching {
            val rec = AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            if (AcousticEchoCanceler.isAvailable()) {
                echoCanceler = AcousticEchoCanceler.create(rec.audioSessionId)?.apply { enabled = true }
            }
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true }
            }
            rec.startRecording()
            audioRecord = rec
            _isRecording.value = true

            recordJob = scope.launch(Dispatchers.IO) {
                val frame = ByteArray(CHUNK_BYTES)
                var hangoverFrames = 0
                while (isActive && _isRecording.value) {
                    val read = rec.read(frame, 0, frame.size)
                    if (read > 0) {
                        val rms = computeRmsNormalized(frame, read)
                        _amplitude.value = rms
                        val speakingNow = rms > VAD_THRESHOLD
                        if (speakingNow) {
                            hangoverFrames = 10
                            if (bargeInEnabled && _isPlaying.value) {
                                stopPlayback()
                                onVoiceDetectedWhilePlaying()
                            }
                        } else if (hangoverFrames > 0) {
                            hangoverFrames--
                        }
                        if (!silenceGateEnabled || speakingNow || hangoverFrames > 0) {
                            onPcmChunk(frame.copyOf(read))
                        }
                    }
                }
            }
            true
        }.getOrDefault(false)
    }

    fun playPcm24k(pcmBytes: ByteArray) {
        if (pcmBytes.isEmpty()) return
        synchronized(playbackLock) {
            val track = audioTrack ?: createAudioTrack().also { audioTrack = it }
            if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                runCatching { track.play() }
            }
            _isPlaying.value = true
            runCatching { track.write(pcmBytes, 0, pcmBytes.size) }
        }
    }

    fun markTurnComplete() {
        _isPlaying.value = false
    }

    fun stopPlayback() {
        synchronized(playbackLock) {
            _isPlaying.value = false
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
            }
        }
    }

    fun stopRecording() {
        _isRecording.value = false
        recordJob?.cancel()
        recordJob = null
        runCatching { echoCanceler?.release() }
        runCatching { noiseSuppressor?.release() }
        echoCanceler = null
        noiseSuppressor = null
        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null
        _amplitude.value = 0f
    }

    fun release() {
        stopRecording()
        synchronized(playbackLock) {
            runCatching {
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
            _isPlaying.value = false
        }
    }

    private fun createAudioTrack(): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)
        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(OUTPUT_SAMPLE_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf * 2)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun computeRmsNormalized(pcm: ByteArray, length: Int): Float {
        var sum = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble()
            sum += sample * sample
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sum / samples)
        return (rms / 8000.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16_000
        const val OUTPUT_SAMPLE_RATE = 24_000
        private const val CHUNK_BYTES = 3200 // 100ms at 16kHz PCM16 mono
        private const val VAD_THRESHOLD = 0.045f
    }
}
