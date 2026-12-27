package com.microute.android.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import com.microute.android.model.MicDeviceKey
import com.microute.android.model.MicTestPhase
import com.microute.android.model.MicTestUiState
import com.microute.android.routing.InputDeviceCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * In-memory microphone monitor, short recorder (max 5s), and playback engine.
 * - Never writes audio to disk and never calls setPreferredDevice(), so AudioRecord.routedDevice
 *   genuinely reflects Android's capture-preset routing.
 * - Call [release] whenever leaving the Mic Test screen or stopping the UI lifecycle.
 */
class MicTestEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null

    @Volatile
    private var audioRecord: AudioRecord? = null

    @Volatile
    private var audioTrack: AudioTrack? = null

    @Volatile
    private var pcmBuffer: ShortArray = ShortArray(0)

    private val _state = MutableStateFlow(MicTestUiState())
    val state: StateFlow<MicTestUiState> = _state.asStateFlow()

    fun setPermissionState(granted: Boolean) {
        _state.update { it.copy(hasRecordPermission = granted) }
        if (!granted) {
            stopAndClear(resetConsent = false)
        }
    }

    fun setConsentAccepted(accepted: Boolean) {
        _state.update { it.copy(consentAccepted = accepted, errorMessage = null) }
        if (!accepted) {
            stopAndClear(resetConsent = false)
        }
    }

    @SuppressLint("MissingPermission")
    fun startMonitoring() {
        startCapture(recordToMemory = false)
    }

    @SuppressLint("MissingPermission")
    fun startRecording() {
        startCapture(recordToMemory = true)
    }

    @SuppressLint("MissingPermission")
    private fun startCapture(recordToMemory: Boolean) {
        val snapshot = _state.value
        if (!snapshot.hasRecordPermission) {
            _state.update { it.copy(errorMessage = "Microphone permission is required for Mic Test.") }
            return
        }
        if (!snapshot.consentAccepted) {
            _state.update { it.copy(errorMessage = "Confirm in-memory mic test consent first.") }
            return
        }

        stopActiveJob()
        if (recordToMemory) {
            pcmBuffer = ShortArray(0)
        }

        val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, CHANNEL_IN, ENCODING)
        if (minBuf <= 0) {
            _state.update {
                it.copy(
                    phase = MicTestPhase.IDLE,
                    errorMessage = "Unsupported AudioRecord buffer size ($minBuf).",
                )
            }
            return
        }

        val bufferBytes = maxOf(minBuf * 2, CHUNK_SAMPLES * 2 * 2)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                CHANNEL_IN,
                ENCODING,
                bufferBytes,
            )
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    phase = MicTestPhase.IDLE,
                    errorMessage = "Could not open mic: ${t.message ?: t.javaClass.simpleName}",
                )
            }
            return
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            _state.update {
                it.copy(
                    phase = MicTestPhase.IDLE,
                    errorMessage = "AudioRecord failed to initialize (another app may hold the mic).",
                )
            }
            return
        }

        audioRecord = recorder
        val recordedChunks = if (recordToMemory) ArrayList<ShortArray>(MAX_RECORD_SAMPLES / CHUNK_SAMPLES + 1) else null
        var recordedSamples = 0
        var silentMs = 0L

        _state.update {
            it.copy(
                phase = if (recordToMemory) MicTestPhase.RECORDING else MicTestPhase.MONITORING,
                normalizedLevel = 0f,
                peakDbfs = -96f,
                waveformSamples = emptyList(),
                routedDeviceLabel = null,
                routedDeviceKey = null,
                silenceWarning = false,
                recordingElapsedMs = 0L,
                playbackProgress = 0f,
                hasRecording = if (recordToMemory) false else it.hasRecording,
                recordedDurationMs = if (recordToMemory) 0L else it.recordedDurationMs,
                errorMessage = null,
            )
        }

        activeJob = scope.launch {
            val readBuf = ShortArray(CHUNK_SAMPLES)
            try {
                recorder.startRecording()
                while (isActive) {
                    val read = recorder.read(readBuf, 0, readBuf.size)
                    if (read < 0) {
                        _state.update {
                            it.copy(
                                errorMessage = "AudioRecord read error ($read).",
                            )
                        }
                        break
                    }
                    if (read == 0) continue

                    val metrics = AudioMath.analyzePcm16(readBuf, read)
                    val chunkMs = (read * 1000L) / SAMPLE_RATE
                    silentMs = if (metrics.rms < AudioMath.SILENCE_RMS_THRESHOLD) {
                        silentMs + chunkMs
                    } else {
                        0L
                    }

                    val routed = recorder.routedDevice
                    val routedKey = routed?.let { MicDeviceKey(it.type, it.address.orEmpty()) }
                    val routedLabel = routed?.let {
                        InputDeviceCatalog.buildLabel(
                            type = it.type,
                            address = it.address.orEmpty(),
                            productName = it.productName?.toString().orEmpty(),
                        )
                    }

                    var hitLimit = false
                    if (recordedChunks != null) {
                        val remaining = MAX_RECORD_SAMPLES - recordedSamples
                        val take = minOf(read, remaining)
                        if (take > 0) {
                            recordedChunks.add(readBuf.copyOf(take))
                            recordedSamples += take
                        }
                        if (recordedSamples >= MAX_RECORD_SAMPLES) {
                            hitLimit = true
                        }
                    }

                    val elapsedMs = (recordedSamples * 1000L) / SAMPLE_RATE
                    _state.update { current ->
                        current.copy(
                            normalizedLevel = metrics.normalizedLevel,
                            peakDbfs = metrics.peakDbfs,
                            waveformSamples = AudioMath.appendWaveformPoint(
                                existing = current.waveformSamples,
                                value = metrics.normalizedLevel,
                            ),
                            routedDeviceLabel = routedLabel ?: current.routedDeviceLabel,
                            routedDeviceKey = routedKey ?: current.routedDeviceKey,
                            silenceWarning = AudioMath.shouldShowSilenceWarning(
                                rms = metrics.rms,
                                consecutiveSilentMs = silentMs,
                            ),
                            recordingElapsedMs = if (recordToMemory) elapsedMs else 0L,
                        )
                    }

                    if (hitLimit) break
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(errorMessage = "Mic test error: ${t.message ?: t.javaClass.simpleName}")
                }
            } finally {
                releaseRecorderOnly()
                if (recordedChunks != null && recordedSamples > 0) {
                    val flat = ShortArray(recordedSamples)
                    var offset = 0
                    for (chunk in recordedChunks) {
                        chunk.copyInto(flat, destinationOffset = offset)
                        offset += chunk.size
                    }
                    pcmBuffer = flat
                    val durationMs = (recordedSamples * 1000L) / SAMPLE_RATE
                    _state.update {
                        it.copy(
                            phase = MicTestPhase.RECORDED,
                            hasRecording = true,
                            recordedDurationMs = durationMs,
                            recordingElapsedMs = durationMs,
                            normalizedLevel = 0f,
                        )
                    }
                } else {
                    _state.update { current ->
                        current.copy(
                            phase = if (pcmBuffer.isNotEmpty()) MicTestPhase.RECORDED else MicTestPhase.IDLE,
                            normalizedLevel = 0f,
                        )
                    }
                }
            }
        }
    }

    fun playRecording() {
        val data = pcmBuffer
        if (data.isEmpty()) {
            _state.update { it.copy(errorMessage = "No in-memory recording available.") }
            return
        }
        stopActiveJob()

        val minBuf = AudioTrack.getMinBufferSize(SAMPLE_RATE, CHANNEL_OUT, ENCODING)
        if (minBuf <= 0) {
            _state.update { it.copy(errorMessage = "Unsupported AudioTrack buffer size ($minBuf).") }
            return
        }

        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(ENCODING)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(CHANNEL_OUT)
                        .build(),
                )
                .setBufferSizeInBytes(maxOf(minBuf, CHUNK_SAMPLES * 2))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        } catch (t: Throwable) {
            _state.update {
                it.copy(errorMessage = "Could not open playback: ${t.message ?: t.javaClass.simpleName}")
            }
            return
        }

        audioTrack = track
        _state.update {
            it.copy(phase = MicTestPhase.PLAYING, playbackProgress = 0f, errorMessage = null)
        }

        activeJob = scope.launch {
            try {
                track.play()
                var offset = 0
                while (isActive && offset < data.size) {
                    val count = minOf(CHUNK_SAMPLES, data.size - offset)
                    val written = track.write(data, offset, count)
                    if (written < 0) break
                    offset += written
                    val progress = (offset.toFloat() / data.size.toFloat()).coerceIn(0f, 1f)
                    _state.update { it.copy(playbackProgress = progress) }
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(errorMessage = "Playback error: ${t.message ?: t.javaClass.simpleName}")
                }
            } finally {
                releaseTrackOnly()
                _state.update {
                    it.copy(
                        phase = if (pcmBuffer.isNotEmpty()) MicTestPhase.RECORDED else MicTestPhase.IDLE,
                        playbackProgress = 0f,
                    )
                }
            }
        }
    }

    fun stop() {
        stopActiveJob()
        releaseRecorderOnly()
        releaseTrackOnly()
        _state.update {
            it.copy(
                phase = if (pcmBuffer.isNotEmpty()) MicTestPhase.RECORDED else MicTestPhase.IDLE,
                normalizedLevel = 0f,
                playbackProgress = 0f,
            )
        }
    }

    /**
     * Releases hardware mic & playback resources and discards the in-memory recording.
     */
    fun stopAndClear(resetConsent: Boolean = false) {
        stopActiveJob()
        releaseRecorderOnly()
        releaseTrackOnly()
        pcmBuffer = ShortArray(0)
        _state.update { current ->
            current.copy(
                phase = MicTestPhase.IDLE,
                consentAccepted = if (resetConsent) false else current.consentAccepted,
                normalizedLevel = 0f,
                peakDbfs = -96f,
                waveformSamples = emptyList(),
                routedDeviceLabel = null,
                routedDeviceKey = null,
                silenceWarning = false,
                hasRecording = false,
                recordedDurationMs = 0L,
                recordingElapsedMs = 0L,
                playbackProgress = 0f,
            )
        }
    }

    fun dispose() {
        stopAndClear(resetConsent = false)
        scope.cancel()
    }

    private fun stopActiveJob() {
        val job = activeJob
        activeJob = null
        job?.cancel()
        releaseRecorderOnly()
        releaseTrackOnly()
    }

    private fun releaseRecorderOnly() {
        val r = audioRecord ?: return
        audioRecord = null
        runCatching {
            if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                r.stop()
            }
        }
        runCatching { r.release() }
    }

    private fun releaseTrackOnly() {
        val t = audioTrack ?: return
        audioTrack = null
        runCatching {
            if (t.playState == AudioTrack.PLAYSTATE_PLAYING) {
                t.stop()
            }
        }
        runCatching { t.release() }
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        const val MAX_RECORD_MS = 5_000L
        const val MAX_RECORD_SAMPLES = (SAMPLE_RATE * MAX_RECORD_MS / 1000L).toInt()
        private const val CHUNK_SAMPLES = 1_024
        private const val CHANNEL_IN = AudioFormat.CHANNEL_IN_MONO
        private const val CHANNEL_OUT = AudioFormat.CHANNEL_OUT_MONO
        private const val ENCODING = AudioFormat.ENCODING_PCM_16BIT
    }
}
