package com.example.core.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.media3.common.AudioAttributes as Media3AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/**
 * Decodes audio via MediaExtractor + MediaCodec into normalized float32 PCM,
 * processes every audio buffer through [PlayFiDspEngine] (JNI C++ when packaged and loaded,
 * otherwise the in-project Kotlin DSP fallback), and outputs float32 PCM to AudioTrack.
 */
class PlayFiAudioController(
    private val context: Context,
    private val dspEngine: PlayFiDspEngine,
    private val onCapabilitiesDetected: (bandLabels: List<String>, minMb: Int, maxMb: Int) -> Unit = { _, _, _ -> },
) {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val controlLock = ReentrantLock()
    private val pipelineExecutionLock = ReentrantLock()
    private val pauseLock = ReentrantLock()
    private val pauseCondition = pauseLock.newCondition()
    private val generationCounter = AtomicLong(0L)
    private val isPlayingFlag = AtomicBoolean(false)
    private val pendingSeekUs = AtomicLong(-1L)
    private val currentPositionMs = AtomicLong(0L)
    private val trackDurationMs = AtomicLong(0L)

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile
    private var activeFocusRequest: AudioFocusRequest? = null

    @Volatile
    private var latestStateCallback: ((activeUri: String?, isPlaying: Boolean, durationMs: Long) -> Unit)? = null

    @Volatile
    private var currentUri: String? = null

    @Volatile
    private var isPrepared: Boolean = false

    @Volatile
    private var activeAudioTrack: AudioTrack? = null

    @Volatile
    private var activeFallbackPlayer: ExoPlayer? = null

    private val stateLock = Any()

    @Volatile
    private var workerThread: Thread? = null

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK,
            -> {
                if (focusChange != AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK && isPlayingFlag.get()) {
                    mainHandler.post {
                        pause()
                        val uri = currentUri
                        val dur = trackDurationMs.get().coerceAtLeast(0L)
                        latestStateCallback?.invoke(uri, false, dur)
                    }
                }
            }
        }
    }

    private fun requestPlaybackAudioFocus() {
        val am = audioManager ?: return
        if (activeFocusRequest != null) return
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            .setOnAudioFocusChangeListener(audioFocusChangeListener, mainHandler)
            .build()
        runCatching {
            val result = am.requestAudioFocus(req)
            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ||
                result == AudioManager.AUDIOFOCUS_REQUEST_DELAYED
            ) {
                activeFocusRequest = req
            }
        }
    }

    private fun abandonPlaybackAudioFocus() {
        val req = activeFocusRequest ?: return
        activeFocusRequest = null
        runCatching { audioManager?.abandonAudioFocusRequest(req) }
    }

    fun hasActiveTrack(): Boolean = synchronized(stateLock) {
        currentUri != null && (workerThread?.isAlive == true || activeFallbackPlayer != null || isPrepared)
    }

    fun hasActiveTrackFor(uriString: String): Boolean = synchronized(stateLock) {
        currentUri == uriString && (workerThread?.isAlive == true || activeFallbackPlayer != null || isPrepared)
    }

    fun isPlaying(): Boolean = isPlayingFlag.get() && hasActiveTrack()

    fun playOrToggle(
        uriString: String,
        forceRestart: Boolean = false,
        initialPositionMs: Long = 0L,
        onStateChanged: (activeUri: String?, isPlaying: Boolean, durationMs: Long) -> Unit,
        onCompleted: () -> Unit = {},
    ) {
        controlLock.withLock {
            var handledInPlace = false
            var callbackUri: String? = null
            var callbackPlaying = false
            var callbackDurationMs = 0L

            latestStateCallback = onStateChanged

            synchronized(stateLock) {
                val fallback = activeFallbackPlayer
                if (currentUri == uriString && fallback != null && !forceRestart) {
                    val nextPlaying = !isPlayingFlag.get()
                    if (nextPlaying) {
                        requestPlaybackAudioFocus()
                    }
                    isPlayingFlag.set(nextPlaying)
                    mainHandler.post {
                        val active = synchronized(stateLock) { activeFallbackPlayer === fallback }
                        if (active) {
                            runCatching {
                                if (nextPlaying) fallback.play() else fallback.pause()
                            }
                        }
                    }
                    callbackUri = currentUri
                    callbackPlaying = nextPlaying
                    callbackDurationMs = trackDurationMs.get().coerceAtLeast(0L)
                    handledInPlace = true
                } else if (currentUri == uriString && fallback != null && forceRestart) {
                    val dur = trackDurationMs.get().coerceAtLeast(0L)
                    currentPositionMs.set(0L)
                    isPlayingFlag.set(true)
                    mainHandler.post {
                        val active = synchronized(stateLock) { activeFallbackPlayer === fallback }
                        if (active) {
                            runCatching {
                                fallback.seekTo(0L)
                                fallback.play()
                            }
                        }
                    }
                    callbackUri = currentUri
                    callbackPlaying = true
                    callbackDurationMs = dur
                    handledInPlace = true
                } else if (currentUri == uriString && workerThread?.isAlive == true && !forceRestart) {
                    if (isPlayingFlag.get()) {
                        isPlayingFlag.set(false)
                        if (isPrepared) {
                            runCatching { activeAudioTrack?.pause() }
                        }
                        callbackUri = currentUri
                        callbackPlaying = false
                        callbackDurationMs = trackDurationMs.get().coerceAtLeast(0L)
                        handledInPlace = true
                    } else {
                        requestPlaybackAudioFocus()
                        isPlayingFlag.set(true)
                        if (isPrepared) {
                            runCatching { activeAudioTrack?.play() }
                        }
                        pauseLock.withLock { pauseCondition.signalAll() }
                        callbackUri = currentUri
                        callbackPlaying = true
                        callbackDurationMs = trackDurationMs.get().coerceAtLeast(0L)
                        handledInPlace = true
                    }
                } else if (currentUri == uriString && isPrepared && workerThread?.isAlive == true && forceRestart) {
                    val dur = trackDurationMs.get()
                    val clampedMs = if (dur > 0L) 0L.coerceIn(0L, dur) else 0L
                    currentPositionMs.set(clampedMs)
                    pendingSeekUs.set(0L)
                    if (!isPlayingFlag.get()) {
                        requestPlaybackAudioFocus()
                        isPlayingFlag.set(true)
                        runCatching { activeAudioTrack?.play() }
                        pauseLock.withLock { pauseCondition.signalAll() }
                    }
                    callbackUri = currentUri
                    callbackPlaying = true
                    callbackDurationMs = dur.coerceAtLeast(0L)
                    handledInPlace = true
                }
            }

            if (handledInPlace) {
                onStateChanged(callbackUri, callbackPlaying, callbackDurationMs)
                return
            }

            stopInternal()

            val generation = generationCounter.incrementAndGet()
            val safeStartMs = initialPositionMs.coerceAtLeast(0L)
            val thread = Thread(
                {
                    runAudioPipeline(
                        generation = generation,
                        uriString = uriString,
                        onStateChanged = onStateChanged,
                        onCompleted = onCompleted,
                    )
                },
                "PlayFi-AudiaDSP-PCM",
            ).apply {
                isDaemon = true
            }

            requestPlaybackAudioFocus()

            synchronized(stateLock) {
                currentUri = uriString
                isPrepared = false
                currentPositionMs.set(safeStartMs)
                trackDurationMs.set(0L)
                pendingSeekUs.set(if (safeStartMs > 0L) safeStartMs * 1000L else -1L)
                isPlayingFlag.set(true)
                workerThread = thread
            }

            onStateChanged(uriString, true, 0L)
            thread.start()
        }
    }

    fun pause() {
        controlLock.withLock {
            synchronized(stateLock) {
                val fallback = activeFallbackPlayer
                if (currentUri != null && fallback != null && isPlayingFlag.get()) {
                    isPlayingFlag.set(false)
                    mainHandler.post {
                        val active = synchronized(stateLock) { activeFallbackPlayer === fallback }
                        if (active) runCatching { fallback.pause() }
                    }
                } else if (currentUri != null && workerThread?.isAlive == true && isPlayingFlag.get()) {
                    isPlayingFlag.set(false)
                    if (isPrepared) {
                        runCatching { activeAudioTrack?.pause() }
                    }
                    pauseLock.withLock { pauseCondition.signalAll() }
                }
            }
        }
    }

    fun resume() {
        controlLock.withLock {
            synchronized(stateLock) {
                val fallback = activeFallbackPlayer
                if (currentUri != null && fallback != null && !isPlayingFlag.get()) {
                    isPlayingFlag.set(true)
                    mainHandler.post {
                        val active = synchronized(stateLock) { activeFallbackPlayer === fallback }
                        if (active) runCatching { fallback.play() }
                    }
                } else if (currentUri != null && workerThread?.isAlive == true && !isPlayingFlag.get()) {
                    isPlayingFlag.set(true)
                    if (isPrepared) {
                        runCatching { activeAudioTrack?.play() }
                    }
                    pauseLock.withLock { pauseCondition.signalAll() }
                }
            }
        }
    }

    fun getCurrentPositionMs(): Long {
        val fallback = synchronized(stateLock) { activeFallbackPlayer }
        if (fallback != null && Looper.myLooper() == Looper.getMainLooper()) {
            val pos = runCatching { fallback.currentPosition.coerceAtLeast(0L) }.getOrNull()
            if (pos != null) {
                currentPositionMs.set(pos)
                return pos
            }
        }
        val pendingUs = pendingSeekUs.get()
        if (pendingUs >= 0L) return (pendingUs / 1000L).coerceAtLeast(0L)
        return currentPositionMs.get().coerceAtLeast(0L)
    }

    fun getDurationMs(): Long {
        if (!isPrepared) return 0L
        val fallback = synchronized(stateLock) { activeFallbackPlayer }
        if (fallback != null && Looper.myLooper() == Looper.getMainLooper()) {
            val dur = runCatching { fallback.duration }.getOrNull() ?: C.TIME_UNSET
            if (dur > 0L && dur != C.TIME_UNSET) {
                trackDurationMs.set(dur)
                return dur
            }
        }
        return trackDurationMs.get().coerceAtLeast(0L)
    }

    fun seekTo(positionMs: Long) {
        controlLock.withLock {
            synchronized(stateLock) {
                if (currentUri == null) return
                val dur = trackDurationMs.get()
                val clampedMs = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
                currentPositionMs.set(clampedMs)
                val fallback = activeFallbackPlayer
                if (fallback != null) {
                    pendingSeekUs.set(-1L)
                    mainHandler.post {
                        val active = synchronized(stateLock) { activeFallbackPlayer === fallback }
                        if (active) runCatching { fallback.seekTo(clampedMs) }
                    }
                } else {
                    pendingSeekUs.set(clampedMs * 1000L)
                }
            }
        }
    }

    fun stop() {
        controlLock.withLock {
            stopInternal()
        }
    }

    private fun stopInternal() {
        val previousThread: Thread?
        val trackToStop: AudioTrack?
        val fallbackToRelease: ExoPlayer?
        synchronized(stateLock) {
            generationCounter.incrementAndGet()
            isPlayingFlag.set(false)
            isPrepared = false
            pendingSeekUs.set(-1L)
            trackToStop = activeAudioTrack
            activeAudioTrack = null
            fallbackToRelease = activeFallbackPlayer
            activeFallbackPlayer = null
            previousThread = workerThread
            workerThread = null
            currentUri = null
            currentPositionMs.set(0L)
            trackDurationMs.set(0L)
        }
        pauseLock.withLock { pauseCondition.signalAll() }

        if (fallbackToRelease != null) {
            val releaseAction = Runnable {
                runCatching {
                    fallbackToRelease.stop()
                    fallbackToRelease.release()
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                releaseAction.run()
            } else {
                mainHandler.post(releaseAction)
            }
        }

        runCatching {
            trackToStop?.let { track ->
                track.pause()
                track.flush()
                track.stop()
            }
        }

        previousThread?.let { t ->
            if (t !== Thread.currentThread() && t.isAlive) {
                t.interrupt()
                runCatching { t.join(1_500L) }
            }
        }
        abandonPlaybackAudioFocus()
        dspEngine.detachNativeAudioDsp()
    }

    private fun runAudioPipeline(
        generation: Long,
        uriString: String,
        onStateChanged: (activeUri: String?, isPlaying: Boolean, durationMs: Long) -> Unit,
        onCompleted: () -> Unit,
    ) {
        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO) }

        pipelineExecutionLock.withLock {
            if (generation != generationCounter.get()) return

            var extractor: MediaExtractor? = null
            var codec: MediaCodec? = null
            var audioTrack: AudioTrack? = null
            var handingOffToFallback = false

            try {
                val mediaExtractor = MediaExtractor()
                extractor = mediaExtractor
                mediaExtractor.setDataSource(context, Uri.parse(uriString), null)

            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until mediaExtractor.trackCount) {
                val fmt = mediaExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || inputFormat == null) {
                postErrorState(generation, onStateChanged)
                return
            }

            if (generation != generationCounter.get()) return
            mediaExtractor.selectTrack(audioTrackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val durationUs = if (inputFormat.containsKey(MediaFormat.KEY_DURATION)) {
                inputFormat.getLong(MediaFormat.KEY_DURATION).coerceAtLeast(0L)
            } else {
                0L
            }
            val durationMs = durationUs / 1000L

            var srcSampleRate = inputFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, 48000)
            var srcChannels = inputFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, 2)
            var pcmEncoding = inputFormat.getIntegerOrDefault(
                MediaFormat.KEY_PCM_ENCODING,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val isRawPcm = PcmSampleDecoder.isRawPcmMime(mime)

            val decoder: MediaCodec?
            if (isRawPcm) {
                decoder = null
            } else {
                val created = MediaCodec.createDecoderByType(mime)
                codec = created
                configureDecoderWithFloatPreference(created, inputFormat)
                created.start()
                pcmEncoding = runCatching {
                    created.outputFormat.getIntegerOrDefault(
                        MediaFormat.KEY_PCM_ENCODING,
                        pcmEncoding,
                    )
                }.getOrDefault(pcmEncoding)
                decoder = created
            }

            if (generation != generationCounter.get()) return

            var dspSampleRate = selectDspSampleRate(srcSampleRate)
            var dspChannels = 2

            var track = createFloatAudioTrack(dspSampleRate, dspChannels)
            audioTrack = track

            synchronized(stateLock) {
                if (generation != generationCounter.get()) return
                trackDurationMs.set(durationMs)
                activeAudioTrack = track
                dspEngine.prepareNativeAudioDsp(
                    sampleRate = dspSampleRate,
                    channelCount = dspChannels,
                    onCapabilitiesChanged = { labels, minMb, maxMb ->
                        mainHandler.post { onCapabilitiesDetected(labels, minMb, maxMb) }
                    },
                )
                isPrepared = true
                if (isPlayingFlag.get()) {
                    track.play()
                }
            }
            postState(generation) {
                onStateChanged(uriString, isPlayingFlag.get(), durationMs)
            }

            val bufferInfo = MediaCodec.BufferInfo()
            var inputEos = false
            var outputEos = false
            var originPositionMs = 0L
            var hasOriginFromFrame = false
            var framesWrittenSinceSeek = 0L
            var headBaselineFrames = 0L

            val frameCarryover = FrameAlignedByteAccumulator(
                initialFrameBytes = srcChannels * PcmSampleDecoder.bytesPerSample(pcmEncoding),
            )
            val resampler = StatefulAudioResampler()
            val rawReadBuffer = if (isRawPcm) {
                val capacity = maxOf(
                    inputFormat.getIntegerOrDefault(MediaFormat.KEY_MAX_INPUT_SIZE, 65536),
                    65536,
                )
                ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN)
            } else {
                null
            }

            var rawFloatBuffer = FloatArray(16384)
            var stereoFloatBuffer = FloatArray(16384)
            var resampledBuffer = FloatArray(32768)

            fun processAndWritePcmChunk(pcmBytes: ByteBuffer, presentationTimeUs: Long) {
                if (!hasOriginFromFrame) {
                    originPositionMs = presentationTimeUs.coerceAtLeast(0L) / 1000L
                    hasOriginFromFrame = true
                }

                val alignedBuffer = frameCarryover.alignChunk(pcmBytes)
                val alignedBytes = alignedBuffer.remaining()
                if (alignedBytes <= 0) return

                val neededSamples = PcmSampleDecoder.estimateSampleCount(alignedBytes, pcmEncoding)
                if (rawFloatBuffer.size < neededSamples) {
                    rawFloatBuffer = FloatArray(neededSamples)
                }
                val rawSampleCount = PcmSampleDecoder.decodeLittleEndianPcmToFloat(
                    buffer = alignedBuffer,
                    byteSize = alignedBytes,
                    encoding = pcmEncoding,
                    out = rawFloatBuffer,
                )
                val srcFrames = if (srcChannels > 0) rawSampleCount / srcChannels else 0
                if (srcFrames <= 0) return

                // Normalize every source to stereo so L/R output channels remain consistent.
                val normalizedSamples = srcFrames * dspChannels
                if (stereoFloatBuffer.size < normalizedSamples) {
                    stereoFloatBuffer = FloatArray(normalizedSamples)
                }
                PcmSampleDecoder.normalizeToStereo(
                    input = rawFloatBuffer,
                    srcFrames = srcFrames,
                    srcChannels = srcChannels,
                    dstChannels = dspChannels,
                    output = stereoFloatBuffer,
                )

                val processFrames: Int
                val processBuffer: FloatArray
                if (srcSampleRate == dspSampleRate) {
                    processFrames = srcFrames
                    processBuffer = stereoFloatBuffer
                } else {
                    val ratio = srcSampleRate.toDouble() / dspSampleRate.toDouble()
                    val maxOutFrames = ((srcFrames / ratio).toInt() + 16).coerceAtLeast(srcFrames + 4)
                    val maxOutSamples = maxOutFrames * dspChannels
                    if (resampledBuffer.size < maxOutSamples) {
                        resampledBuffer = FloatArray(maxOutSamples)
                    }
                    processFrames = resampler.process(
                        input = stereoFloatBuffer,
                        srcFrames = srcFrames,
                        channels = dspChannels,
                        srcSampleRate = srcSampleRate,
                        dstSampleRate = dspSampleRate,
                        output = resampledBuffer,
                    )
                    processBuffer = resampledBuffer
                }

                if (processFrames > 0 && generation == generationCounter.get()) {
                    // Real-time float32 PCM processing through C++17 AudiaDSP
                    dspEngine.processNativeAudioPcm(processBuffer, processFrames)

                    val totalSamples = processFrames * dspChannels
                    val maxChunkSamples = 2048 * dspChannels
                    var sampleOffset = 0
                    while (sampleOffset < totalSamples && generation == generationCounter.get()) {
                        if (pendingSeekUs.get() >= 0L) break
                        if (!isPlayingFlag.get()) {
                            pauseLock.withLock {
                                if (!isPlayingFlag.get() && generation == generationCounter.get() && pendingSeekUs.get() < 0L) {
                                    runCatching { pauseCondition.await(100L, TimeUnit.MILLISECONDS) }
                                }
                            }
                            continue
                        }
                        val chunkSamples = minOf(totalSamples - sampleOffset, maxChunkSamples)
                        val written = track.write(
                            processBuffer,
                            sampleOffset,
                            chunkSamples,
                            AudioTrack.WRITE_BLOCKING,
                        )
                        if (written <= 0) break
                        sampleOffset += written
                    }
                    val framesActuallyWritten = (sampleOffset / dspChannels).toLong()
                    framesWrittenSinceSeek += framesActuallyWritten

                    if (pendingSeekUs.get() < 0L && generation == generationCounter.get()) {
                        val rawHead = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                        if (rawHead < headBaselineFrames) {
                            headBaselineFrames = 0L
                        }
                        val playedFrames = (rawHead - headBaselineFrames)
                            .coerceIn(0L, framesWrittenSinceSeek)
                        val posMs = originPositionMs + (playedFrames * 1000L) / dspSampleRate
                        currentPositionMs.set(
                            if (durationMs > 0L) posMs.coerceIn(0L, durationMs) else posMs,
                        )
                    }
                }
            }

            while (generation == generationCounter.get() && !outputEos) {
                while (!isPlayingFlag.get() && generation == generationCounter.get()) {
                    pauseLock.withLock {
                        if (!isPlayingFlag.get() && generation == generationCounter.get()) {
                            runCatching { pauseCondition.await(100L, TimeUnit.MILLISECONDS) }
                        }
                    }
                }
                if (generation != generationCounter.get()) break

                val seekTargetUs = pendingSeekUs.getAndSet(-1L)
                if (seekTargetUs >= 0L) {
                    mediaExtractor.seekTo(seekTargetUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    decoder?.flush()
                    track.pause()
                    track.flush()
                    headBaselineFrames = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
                    dspEngine.resetNativeAudioDsp()
                    frameCarryover.reset(srcChannels * PcmSampleDecoder.bytesPerSample(pcmEncoding))
                    resampler.reset()
                    inputEos = false
                    outputEos = false
                    originPositionMs = seekTargetUs / 1000L
                    hasOriginFromFrame = true
                    framesWrittenSinceSeek = 0L
                    if (isPlayingFlag.get()) {
                        track.play()
                    }
                }

                if (isRawPcm && rawReadBuffer != null) {
                    rawReadBuffer.clear()
                    val sampleSize = mediaExtractor.readSampleData(rawReadBuffer, 0)
                    if (sampleSize < 0) {
                        outputEos = true
                    } else {
                        val ptsUs = mediaExtractor.sampleTime.coerceAtLeast(0L)
                        mediaExtractor.advance()
                        rawReadBuffer.position(0)
                        rawReadBuffer.limit(sampleSize)
                        processAndWritePcmChunk(rawReadBuffer, ptsUs)
                    }
                    continue
                }

                val activeDecoder = decoder ?: break
                if (!inputEos) {
                    var fedCount = 0
                    while (!inputEos && fedCount < 2) {
                        val waitUs = if (fedCount == 0) 2_000L else 0L
                        val inIndex = activeDecoder.dequeueInputBuffer(waitUs)
                        if (inIndex < 0) break
                        val inBuf = activeDecoder.getInputBuffer(inIndex)
                        if (inBuf != null) {
                            val sampleSize = mediaExtractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                activeDecoder.queueInputBuffer(
                                    inIndex,
                                    0,
                                    0,
                                    0L,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                                )
                                inputEos = true
                            } else {
                                val ptsUs = mediaExtractor.sampleTime.coerceAtLeast(0L)
                                activeDecoder.queueInputBuffer(inIndex, 0, sampleSize, ptsUs, 0)
                                mediaExtractor.advance()
                            }
                        }
                        fedCount++
                    }
                }

                val outIndex = activeDecoder.dequeueOutputBuffer(bufferInfo, 2_000L)
                when {
                    outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFormat = activeDecoder.outputFormat
                        val newRate = outFormat.getIntegerOrDefault(MediaFormat.KEY_SAMPLE_RATE, srcSampleRate)
                        val newChannels = outFormat.getIntegerOrDefault(MediaFormat.KEY_CHANNEL_COUNT, srcChannels)
                        val newEncoding = outFormat.getIntegerOrDefault(
                            MediaFormat.KEY_PCM_ENCODING,
                            pcmEncoding,
                        )
                        val encodingOrChannelsChanged = newChannels != srcChannels || newEncoding != pcmEncoding
                        pcmEncoding = newEncoding

                        val newDspRate = selectDspSampleRate(newRate)
                        val newDspChannels = 2

                        if (newRate != srcSampleRate || encodingOrChannelsChanged) {
                            srcSampleRate = newRate
                            srcChannels = newChannels
                            frameCarryover.reset(srcChannels * PcmSampleDecoder.bytesPerSample(pcmEncoding))
                            if (newDspRate != dspSampleRate || newDspChannels != dspChannels) {
                                if (generation != generationCounter.get()) break
                                dspSampleRate = newDspRate
                                dspChannels = newDspChannels
                                track.stop()
                                track.release()
                                track = createFloatAudioTrack(dspSampleRate, dspChannels)
                                audioTrack = track
                                synchronized(stateLock) {
                                    if (generation != generationCounter.get()) break
                                    activeAudioTrack = track
                                    dspEngine.prepareNativeAudioDsp(dspSampleRate, dspChannels)
                                }
                                framesWrittenSinceSeek = 0L
                                headBaselineFrames = 0L
                                resampler.reset()
                                if (isPlayingFlag.get()) {
                                    track.play()
                                }
                            }
                        }
                    }

                    outIndex >= 0 -> {
                        val outBuf = activeDecoder.getOutputBuffer(outIndex)
                        if (outBuf != null && bufferInfo.size > 0 &&
                            (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0
                        ) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            processAndWritePcmChunk(outBuf, bufferInfo.presentationTimeUs)
                        }

                        activeDecoder.releaseOutputBuffer(outIndex, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputEos = true
                        }
                    }
                }
            }

            if (outputEos && generation == generationCounter.get()) {
                waitForTrackDrain(track, headBaselineFrames + framesWrittenSinceSeek, generation)
                var completedInGeneration = false
                synchronized(stateLock) {
                    if (generation == generationCounter.get()) {
                        isPrepared = false
                        isPlayingFlag.set(false)
                        currentPositionMs.set(durationMs)
                        completedInGeneration = true
                    }
                }
                if (completedInGeneration) {
                    abandonPlaybackAudioFocus()
                    postState(generation) {
                        onStateChanged(uriString, false, durationMs)
                        onCompleted()
                    }
                }
            }
        } catch (_: Throwable) {
            val canFallback = generation == generationCounter.get() && isUriOpenable(uriString)
            if (canFallback) {
                handingOffToFallback = true
                val resumeMs = pendingSeekUs.getAndSet(-1L).let { if (it >= 0L) it / 1000L else currentPositionMs.get() }
                startExoPlayerFallback(
                    generation = generation,
                    uriString = uriString,
                    initialPositionMs = resumeMs.coerceAtLeast(0L),
                    onStateChanged = onStateChanged,
                    onCompleted = onCompleted,
                )
            } else {
                postErrorState(generation, onStateChanged)
            }
        } finally {
            runCatching {
                audioTrack?.let {
                    it.pause()
                    it.flush()
                    it.stop()
                    it.release()
                }
            }
            synchronized(stateLock) {
                if (activeAudioTrack === audioTrack) {
                    activeAudioTrack = null
                }
                if (workerThread === Thread.currentThread()) {
                    workerThread = null
                }
                val hasFallback = handingOffToFallback || activeFallbackPlayer != null
                if (generation == generationCounter.get() && !hasFallback) {
                    isPrepared = false
                    isPlayingFlag.set(false)
                    dspEngine.detachNativeAudioDsp()
                }
            }
            runCatching {
                codec?.stop()
                codec?.release()
            }
            runCatching {
                extractor?.release()
            }
        }
        }
    }

    private fun isUriOpenable(uriString: String): Boolean = runCatching {
        val uri = Uri.parse(uriString)
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
    }.getOrDefault(false)

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun startExoPlayerFallback(
        generation: Long,
        uriString: String,
        initialPositionMs: Long,
        onStateChanged: (activeUri: String?, isPlaying: Boolean, durationMs: Long) -> Unit,
        onCompleted: () -> Unit,
    ) {
        mainHandler.post {
            if (generation != generationCounter.get()) return@post

            val processor = AudiaExoAudioProcessor(
                dspEngine = dspEngine,
                onCapabilitiesDetected = { labels, minMb, maxMb ->
                    onCapabilitiesDetected(labels, minMb, maxMb)
                },
            )
            val renderersFactory = object : DefaultRenderersFactory(context) {
                override fun buildAudioSink(
                    context: Context,
                    enableFloatOutput: Boolean,
                    enableAudioTrackPlaybackParams: Boolean,
                ): AudioSink = DefaultAudioSink.Builder(context)
                    .setEnableFloatOutput(false)
                    .setEnableAudioTrackPlaybackParams(false)
                    .setAudioProcessors(arrayOf(processor))
                    .build()
            }.setEnableDecoderFallback(true)
                .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)

            val extractorsFactory = DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)

            val attrs = Media3AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .setUsage(C.USAGE_MEDIA)
                .build()

            val player = runCatching {
                ExoPlayer.Builder(context, renderersFactory)
                    .setMediaSourceFactory(DefaultMediaSourceFactory(context, extractorsFactory))
                    .setAudioAttributes(attrs, /* handleAudioFocus = */ false)
                    .setHandleAudioBecomingNoisy(true)
                    .build()
            }.getOrNull()

            if (player == null) {
                postErrorState(generation, onStateChanged)
                return@post
            }

            synchronized(stateLock) {
                if (generation != generationCounter.get()) {
                    runCatching { player.release() }
                    return@post
                }
                activeFallbackPlayer = player
                isPrepared = false
            }

            player.addListener(
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        if (generation != generationCounter.get()) return
                        val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET } ?: 0L
                        when (playbackState) {
                            Player.STATE_READY -> {
                                synchronized(stateLock) {
                                    if (generation != generationCounter.get()) return
                                    isPrepared = true
                                    if (dur > 0L) trackDurationMs.set(dur)
                                    currentPositionMs.set(player.currentPosition.coerceAtLeast(0L))
                                }
                                onStateChanged(uriString, isPlayingFlag.get(), dur)
                            }
                            Player.STATE_ENDED -> {
                                var completed = false
                                synchronized(stateLock) {
                                    if (generation == generationCounter.get()) {
                                        isPrepared = false
                                        isPlayingFlag.set(false)
                                        currentPositionMs.set(dur)
                                        activeFallbackPlayer = null
                                        completed = true
                                    }
                                }
                                runCatching { player.release() }
                                if (completed) {
                                    abandonPlaybackAudioFocus()
                                    onStateChanged(uriString, false, dur)
                                    onCompleted()
                                }
                            }
                            else -> Unit
                        }
                    }

                    override fun onIsPlayingChanged(playing: Boolean) {
                        if (generation != generationCounter.get()) return
                        currentPositionMs.set(player.currentPosition.coerceAtLeast(0L))
                        val dur = player.duration.takeIf { it > 0L && it != C.TIME_UNSET }
                            ?: trackDurationMs.get().coerceAtLeast(0L)
                        onStateChanged(uriString, playing && isPlayingFlag.get(), dur)
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        synchronized(stateLock) {
                            if (activeFallbackPlayer === player) {
                                activeFallbackPlayer = null
                            }
                        }
                        runCatching { player.release() }
                        postErrorState(generation, onStateChanged)
                    }
                },
            )

            runCatching {
                player.setMediaItem(MediaItem.fromUri(Uri.parse(uriString)))
                if (initialPositionMs > 0L) {
                    player.seekTo(initialPositionMs)
                }
                player.prepare()
                player.playWhenReady = isPlayingFlag.get()
            }.onFailure {
                synchronized(stateLock) {
                    if (activeFallbackPlayer === player) {
                        activeFallbackPlayer = null
                    }
                }
                runCatching { player.release() }
                postErrorState(generation, onStateChanged)
            }
        }
    }

    private fun waitForTrackDrain(track: AudioTrack, totalFramesWritten: Long, generation: Long) {
        if (totalFramesWritten <= 0L) return
        val deadlineNs = System.nanoTime() + 2_500_000_000L
        while (generation == generationCounter.get() && isPlayingFlag.get()) {
            val head = track.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (head >= totalFramesWritten || System.nanoTime() > deadlineNs) break
            try {
                Thread.sleep(20L)
            } catch (_: InterruptedException) {
                break
            }
        }
    }

    private fun configureDecoderWithFloatPreference(decoder: MediaCodec, sourceFormat: MediaFormat) {
        val mime = sourceFormat.getString(MediaFormat.KEY_MIME).orEmpty()
        if (!PcmSampleDecoder.shouldRequestFloatPcmOutput(mime)) {
            decoder.configure(sourceFormat, null, null, 0)
            return
        }
        val floatPreferred = MediaFormat(sourceFormat).apply {
            setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_FLOAT)
        }
        val configuredFloat = runCatching {
            decoder.configure(floatPreferred, null, null, 0)
            true
        }.getOrDefault(false)

        if (!configuredFloat) {
            decoder.configure(sourceFormat, null, null, 0)
        }
    }

    private fun createFloatAudioTrack(sampleRate: Int, channels: Int): AudioTrack {
        val channelMask = if (channels == 1) {
            AudioFormat.CHANNEL_OUT_MONO
        } else {
            AudioFormat.CHANNEL_OUT_STEREO
        }
        val minBytes = AudioTrack.getMinBufferSize(
            sampleRate,
            channelMask,
            AudioFormat.ENCODING_PCM_FLOAT,
        ).coerceAtLeast(sampleRate * channels * 4 / 20)
        // ~250ms buffer prevents AudioTrack underrun stuttering while DSP parameters update live
        val bufferBytes = maxOf(minBytes * 2, sampleRate * channels * 4 / 4)

        return AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(channelMask)
                    .build(),
            )
            .setBufferSizeInBytes(bufferBytes)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    private fun postState(generation: Long, block: () -> Unit) {
        mainHandler.post {
            if (generation == generationCounter.get()) {
                block()
            }
        }
    }

    private fun postErrorState(
        generation: Long,
        onStateChanged: (activeUri: String?, isPlaying: Boolean, durationMs: Long) -> Unit,
    ) {
        val isCurrentGen = synchronized(stateLock) {
            if (generation == generationCounter.get()) {
                isPrepared = false
                isPlayingFlag.set(false)
                true
            } else {
                false
            }
        }
        if (!isCurrentGen) return
        mainHandler.post {
            if (generation == generationCounter.get()) {
                synchronized(stateLock) {
                    if (generation == generationCounter.get()) {
                        currentUri = null
                        if (workerThread === Thread.currentThread()) {
                            workerThread = null
                        }
                    }
                }
                onStateChanged(null, false, 0L)
            }
        }
    }

    private fun selectDspSampleRate(sampleRate: Int): Int = when (sampleRate) {
        44100, 48000 -> sampleRate
        else -> 48000
    }

    private fun MediaFormat.getIntegerOrDefault(key: String, defaultVal: Int): Int =
        if (containsKey(key)) getInteger(key) else defaultVal
}
