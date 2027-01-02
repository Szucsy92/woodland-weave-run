/*
 * Woodland Weave Run - audio/ForestAudio.kt
 * The native audio engine (AudioTrack only): the forest loops (Ogg Vorbis decoded once with MediaCodec) with a live
 * low-pass, the stings and the synthesized cues. FX and Music are switched apart (4.0.8); streams exist only while one of
 * them is on and the app is in front.
 */
package com.woodlandweave.run.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaDataSource
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.woodlandweave.run.R
import com.woodlandweave.run.sim.ChristmasMode
import java.time.LocalDate
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class Sting { START, END, THREAT }
enum class Cue { GHOST, RING, END, SECRET, ORB, SPLASH, BURN, DIVE, RISE, RAM }

/**
 * Native audio engine (AudioTrack only, no web audio). The forest loop streams through a
 * one-pole low-pass and gain that glide exactly like the old Web Audio chain did: dull in the
 * menu (220 Hz), open while running (4 kHz), dark once the lights die (380 Hz).
 *
 * Who decides what is heard:
 *  - the loudness is the system's: the hardware volume keys (the activity routes them to STREAM_MUSIC) scale the stream,
 *    and this class never second-guesses them (no ringer-mode rule, no volume broadcasts, no per-sample scaling);
 *  - the in-app Audio switch and the activity being in the foreground decide whether a stream exists at all.
 *
 * A stream exists only while the app wants sound: when Audio is off or the app is in the background, the AudioTrack is
 * released (not merely paused). A system volume of zero does NOT close it: the system mutes the stream by itself and the
 * sound is back the instant the volume goes up again.
 */
class ForestAudio(private val context: Context) {
    private companion object {
        const val RATE = 44100
        /** Length of the equal-power crossfade between the base and the Christmas forest loop. */
        const val LOOP_XFADE_S = 3f
        /** How long a new land (or setting) must hold before its loop is taken. */
        const val LOOP_HOLD_NS = 1_500_000_000L
        const val MUFFLED_HZ = 380f
        const val MENU_HZ = 220f
        const val RUN_HZ = 4000f
    }

    @Volatile private var enabled = true   // the sound effects (stings, cues, the orb's drone)
    @Volatile private var music = true     // the forest music (the loops; 4.0.8: a switch of its own)
    @Volatile private var running = false
    @Volatile private var christmas = false
    @Volatile private var land = 0         // the land he is in (Wilds.kind), -1: none (a race): the old forest loop
    @Volatile private var foreground = true
    @Volatile private var muffled = false
    @Volatile private var around = Around.NONE   // the place itself: falls, lava, the pipe, under water (Surround)
    @Volatile private var hitNs = Long.MIN_VALUE / 2       // the last hit on a trunk (Daze), and the one before it, so a second hit
    @Volatile private var hitBeforeNs = Long.MIN_VALUE / 2 // never cuts the first one's curve short
    @Volatile private var released = false
    @Volatile private var orbLevel = 0f   // the Follow orb's drone (OrbDrone): 0 = silent, 1 = as near as can be
    @Volatile private var orbPan = 0f     // -1 left .. 1 right
    @Volatile private var voices: Array<VoiceCue?> = arrayOfNulls(OrbVoices.VOICES)   // Race: the orbs that are heard, each in its slot (OrbVoices)
    @Volatile private var hitDepth = 1.0   // how deep the last hit's daze goes (a race only half dulls the music)

    private val NOBODY = arrayOfNulls<VoiceCue>(OrbVoices.VOICES)
    private val handler = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val stings = java.util.concurrent.ConcurrentHashMap<Sting, ShortArray>()
    private val cues = java.util.concurrent.ConcurrentHashMap<Cue, ShortArray>()
    /** The same as they are heard under water. */
    private val dulled = java.util.concurrent.ConcurrentHashMap<Cue, ShortArray>()
    private var loop: LoopThread? = null

    /** The sound effects exist when their switch is on and the activity is in front. The loudness (even zero) is the system's business. */
    private fun canPlay(): Boolean = enabled && foreground && !released

    /** The loop stream (the forest music and the orb's drone) exists when either of the two switches is on and the activity is in front. */
    private fun canStream(): Boolean = (enabled || music) && foreground && !released

    fun start() {
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            loadSting(Sting.START, R.raw.run_start, 1200f)
            loadSting(Sting.END, R.raw.run_end, 900f)
            loadSting(Sting.THREAT, R.raw.threat, 0f)
            for (c in Cue.values()) { val d = synthesize(c); cues[c] = d; if (c != Cue.DIVE && c != Cue.RISE) dulled[c] = Surround.dulled(d, 1, RATE) }
        }, "forest-audio-load").start()
        loop = LoopThread().also { it.start() }
    }

    fun release() {
        released = true
        loop?.interrupt()
        cueThread.shutdown()   // (its thread went on for every time the activity was made anew)
    }

    fun setMode(enabled: Boolean, music: Boolean, running: Boolean) { this.enabled = enabled; this.music = music; this.running = running }

    /** Selects the actual music source from the same Christmas setting used by the renderer. */
    fun setChristmas(mode: ChristmasMode) {
        christmas = when (mode) {
            ChristmasMode.ON -> true
            ChristmasMode.OFF -> false
            ChristmasMode.AUTO -> {
                val date = LocalDate.now()
                date.monthValue == 12 && date.dayOfMonth in 24..31
            }
        }
    }
    /** The land whose orchestra plays (Wilds.WOOD ... Wilds.VOLCANIC); -1: the forest loop. */
    fun setLand(value: Int) { land = value }

    private val landLoops = intArrayOf(R.raw.land_wood, R.raw.land_dunes, R.raw.land_gorge, R.raw.land_canyon,
        R.raw.land_mountain, R.raw.land_highland, R.raw.land_dusk, R.raw.land_volcano)   // in the order of Wilds' lands
    private fun wantedLoop(): Int = if (christmas) R.raw.forest_loop_xmas else landLoops.getOrNull(land) ?: R.raw.forest_loop
    /** The land loops are cut to loop exactly; only the two old ones need their seam softened. */
    private fun loadLoop(res: Int): ShortArray = decodeOgg(res).let { if (res in landLoops) it else soften(it) }

    fun setMuffled(value: Boolean) { muffled = value }
    /** What is round the ear (Surround): the falls, the lava, the pipe, the water over it, the slow motion. */
    fun setAround(a: Around) { around = a }
    /** The Follow orb's drone: [level] 0..1 by how near it is, [pan] -1..1 by which side it is on. 0 level = silent. */
    fun setOrb(level: Float, pan: Float) { orbLevel = level; orbPan = pan }
    /** Race: the orbs that are heard now, each always in the same slot (null: silent). A new array each time. */
    fun setVoices(cues: Array<VoiceCue?>) { voices = cues }
    fun onForeground() { foreground = true }
    fun onBackground() { foreground = false }

    /** A hit on a trunk: the music goes dull and comes back along curves, with a little reverb, as if he were dazed (Daze, 4.1.9). */
    fun impactDip(depth: Double = 1.0) {
        hitDepth = depth
        hitBeforeNs = hitNs
        hitNs = System.nanoTime()
    }

    /** How dazed the sound is at [ns] (0..1): the deeper of the last two hits' curves. */
    private fun dazeAt(ns: Long): Double = hitDepth * max(Daze.envelope((ns - hitNs) / 1e9), Daze.envelope((ns - hitBeforeNs) / 1e9))

    fun play(sting: Sting) {
        val data = stings[sting] ?: return
        aside { if (canPlay()) playPcm(data, 2) }   // (until 6.5.0 on the game's thread: a hitch at every start, and as the pursuer came)
    }

    // Building an AudioTrack takes a few milliseconds: never on the game thread, or every cue would be a hitch in the frame it starts in.
    private val cueThread = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "cues").apply { isDaemon = true } }

    fun cue(cue: Cue) {
        val data = (if (around.under > .5f) dulled[cue] else null) ?: cues[cue] ?: return
        aside { if (canPlay()) playPcm(data, 1) }
    }
    private fun aside(what: () -> Unit) { if (!released) runCatching { cueThread.execute(what) } }

    // ---- one-shot playback -----------------------------------------------------------------

    private fun playPcm(data: ShortArray, channels: Int) {
        try {
            val format = AudioFormat.Builder()
                .setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(if (channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO)
                .build()
            val track = AudioTrack.Builder()
                .setAudioAttributes(attrs).setAudioFormat(format)
                .setBufferSizeInBytes(data.size * 2).setTransferMode(AudioTrack.MODE_STATIC).build()
            track.write(data, 0, data.size)
            track.play()
            val ms = data.size / channels * 1000L / RATE + 250
            handler.postDelayed({ try { track.release() } catch (_: Exception) { } }, ms)
        } catch (_: Exception) {
            // A cue must never break a run.
        }
    }

    // ---- the looping forest ----------------------------------------------------------------

    private inner class LoopThread : Thread("forest-loop") {
        private fun open(): AudioTrack? {
            return try {
                val format = AudioFormat.Builder()
                    .setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
                val minBuf = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT)
                val created = AudioTrack.Builder().setAudioAttributes(attrs).setAudioFormat(format)
                    .setBufferSizeInBytes(max(minBuf, 16384) * 2).setTransferMode(AudioTrack.MODE_STREAM)
                    .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_POWER_SAVING).build()   // (a loop nobody times against a tap: the mixer may wake less often, same sound)
                if (created.state == AudioTrack.STATE_INITIALIZED) created else { created.release(); null }
            } catch (_: Exception) { null }
        }

        /** Drops whatever is still buffered and frees the track, so nothing keeps the output open. */
        private fun close(track: AudioTrack) {
            try { track.pause(); track.flush() } catch (_: Exception) { }
            try { track.release() } catch (_: Exception) { }
        }

        override fun run() {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            var selected = wantedLoop()
            var pcm = try { loadLoop(selected) } catch (_: Exception) { return }
            // The next loop is decoded on a thread of its own: decoding here would leave a hole in the sound at every new land.
            val ready = java.util.concurrent.atomic.AtomicReference<Pair<Int, ShortArray?>?>(null)
            var decoding = false
            var inStep = false   // the two loops of a fade share their bed and their beat
            var failed = 0
            var candidate = selected
            var since = System.nanoTime()
            var frames = pcm.size / 2
            // Outgoing loop while a base <-> Christmas crossfade is running (null = no fade in progress).
            var oldPcm: ShortArray? = null
            var oldFrames = 0
            var oldPos = 0
            var fadeDone = 0
            val fadeTotal = (RATE * LOOP_XFADE_S).toInt()
            val chunkFrames = 1024
            val out = ShortArray(chunkFrames * 2)
            var track: AudioTrack? = null
            var pos = 0
            var gain = 0f
            var cutoff = MENU_HZ
            var lpL = 0f
            var lpR = 0f
            val dt = chunkFrames.toFloat() / RATE
            val drone = OrbDrone.sharedTable(RATE)
            var dronePos = 0
            var droneLv = 0f
            var dronePan = 0f
            // the daze of a hit (Daze): its depth at the start of the chunk, and the reverb, run while it rings and a little after
            val verb = DazeReverb()
            var dazeK = 0.0
            var verbOn = false
            val chunkNs = (chunkFrames * 1_000_000_000L) / RATE
            // the orbs' voices (Race), rendered a chunk at a time and added to the mix
            val pod = OrbVoices(RATE)
            val podL = FloatArray(chunkFrames); val podR = FloatArray(chunkFrames)
            // the place itself (7.0.0): over the whole mix
            val place = Surround(RATE); val sumL = FloatArray(chunkFrames); val sumR = FloatArray(chunkFrames); val loopL = FloatArray(chunkFrames); val loopR = FloatArray(chunkFrames)
            try {
                while (!released && !isInterrupted) {
                    // A new loop only once the wish has held for a while, so walking along a border does not flip it back and forth.
                    val wanted = wantedLoop()
                    if (wanted != candidate) { candidate = wanted; since = System.nanoTime() }
                    if (!decoding && candidate != selected && candidate != failed && System.nanoTime() - since > LOOP_HOLD_NS) {
                        decoding = true
                        val res = candidate
                        Thread({
                            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                            ready.set(res to try { loadLoop(res) } catch (_: Exception) { null })
                        }, "forest-loop-load").start()
                    }
                    // A loop that arrives mid-fade waits until the running fade has finished.
                    val next = if (oldPcm == null) ready.getAndSet(null) else null
                    if (next != null) {
                        decoding = false
                        val replacement = next.second
                        if (replacement == null || replacement.size < 4) failed = next.first
                        else {
                            // Audible: keep the old loop running and fade it out while the new one fades in.
                            if (track != null) { oldPcm = pcm; oldFrames = frames; oldPos = pos; fadeDone = 0 }
                            pcm = replacement
                            frames = pcm.size / 2
                            // Land to land (and the old forest loop) goes on from the same place; the Christmas loop starts afresh.
                            inStep = selected != R.raw.forest_loop_xmas && next.first != R.raw.forest_loop_xmas
                            pos = if (inStep) pos % frames else 0
                            selected = next.first
                        }
                    }
                    if (!canStream()) {
                        // Both off or in the background: no AudioTrack exists at all.
                        track?.let { close(it) }; track = null
                        gain = 0f; lpL = 0f; lpR = 0f; droneLv = 0f; verbOn = false; place.clear()
                        sleep(200)
                        continue
                    }
                    var tr = track
                    if (tr == null) {
                        tr = open()
                        if (tr == null) { sleep(500); continue }
                        tr.play(); track = tr
                    }
                    val now = System.nanoTime()
                    // (the music off: the loop fades out, the drone in the same stream goes on)
                    val targetGain = if (!music) 0f else if (running) (if (muffled) 0.26f else 0.45f) else 0.3f
                    val stateHz = if (running) (if (muffled) MUFFLED_HZ else RUN_HZ) else MENU_HZ
                    gain += (targetGain - gain) * (1 - exp(-dt / 0.8f))
                    cutoff += (stateHz - cutoff) * (1 - exp(-dt / 0.65f))
                    // The daze: its depth at the end of this chunk; the cutoff, the reverb's share and the level glide to it sample by sample
                    // from where the last chunk left them, so not one step is heard (4.1.9).
                    val k0 = dazeK
                    val k1 = dazeAt(now + chunkNs)
                    dazeK = k1
                    val a0 = Daze.onePole(Daze.cutoff(cutoff, MENU_HZ, k0), RATE)
                    val aStep = (Daze.onePole(Daze.cutoff(cutoff, MENU_HZ, k1), RATE) - a0) / chunkFrames
                    val wet0 = (Daze.WET * k0).toFloat(); val wetStep = ((Daze.WET * k1).toFloat() - wet0) / chunkFrames
                    val lv0 = (1.0 - (1.0 - Daze.LEVEL) * k0).toFloat(); val lvStep = ((1.0 - (1.0 - Daze.LEVEL) * k1).toFloat() - lv0) / chunkFrames
                    val ringing = k0 > 0.0 || k1 > 0.0 || now - hitNs < ((Daze.LENGTH + 2.0) * 1e9).toLong()
                    if (ringing && !verbOn) verb.clear()   // (a fresh start: nothing stale in the delays)
                    verbOn = ringing
                    var a = a0; var wet = wet0; var lv = lv0
                    val fadeSrc = oldPcm
                    // The orb's drone follows its target smoothly (no zipper noise as the gap changes): ~0.3 s.
                    droneLv += ((if (running && enabled) orbLevel else 0f) * OrbDrone.MAX_LEVEL - droneLv) * (1 - exp(-dt / 0.3f))
                    dronePan += (orbPan - dronePan) * (1 - exp(-dt / 0.3f))
                    // Placed in space: equal-power pan, and the far ear hears it a hair later (OrbDrone.lag): both read the same table, the far one a few samples behind.
                    val dl = droneLv * OrbDrone.leftGain(dronePan); val dr = droneLv * OrbDrone.rightGain(dronePan)
                    val lagL = OrbDrone.lagLeft(dronePan); val lagR = OrbDrone.lagRight(dronePan)
                    // Decided once per chunk, not per sample (the level is constant within a chunk): is the drone sounding, and where do the two ears read from.
                    val droning = droneLv > 0.0005f
                    var pl = dronePos - lagL; if (pl < 0) pl += drone.size
                    var pr = dronePos - lagR; if (pr < 0) pr += drone.size
                    pod.set(if (enabled && running) voices else NOBODY)
                    podL.fill(0f); podR.fill(0f)
                    if (!pod.silent) pod.render(chunkFrames, podL, podR)
                    for (i in 0 until chunkFrames) {
                        var l = pcm[pos * 2].toFloat()
                        var r = pcm[pos * 2 + 1].toFloat()
                        if (fadeSrc != null && fadeDone < fadeTotal) {
                            // In step: a straight fade, the shared bed keeps its level. Otherwise equal power (sin up, cos down).
                            val part = fadeDone.toFloat() / fadeTotal; val ft = part * (PI.toFloat() / 2)
                            val up = if (inStep) part else sin(ft); val down = if (inStep) 1f - part else kotlin.math.cos(ft)
                            l = l * up + fadeSrc[oldPos * 2] * down
                            r = r * up + fadeSrc[oldPos * 2 + 1] * down
                            if (++oldPos >= oldFrames) oldPos = 0
                            fadeDone++
                        }
                        lpL += a * (l - lpL); lpR += a * (r - lpR)
                        var mL = lpL * gain; var mR = lpR * gain
                        if (verbOn) {
                            verb.process(mL, mR)
                            mL = mL * lv + verb.outL * wet; mR = mR * lv + verb.outR * wet
                        }
                        a += aStep; wet += wetStep; lv += lvStep
                        var dvL = 0f; var dvR = 0f
                        if (droning) {
                            dvL = drone[pl].toFloat() * dl; dvR = if (pr == pl && dr == dl) dvL else drone[pr].toFloat() * dr   // (straight ahead: one read, one limiter)
                            if (++pl >= drone.size) pl = 0
                            if (++pr >= drone.size) pr = 0
                            if (++dronePos >= drone.size) dronePos = 0
                        }
                        val sL = soft(dvL); val sR = if (dvR == dvL) sL else soft(dvR)
                        loopL[i] = mL; loopR[i] = mR; sumL[i] = sL + soft(podL[i]); sumR[i] = sR + soft(podR[i])
                        if (++pos >= frames) pos = 0
                    }
                    place.set(if (running) around else Around.NONE); place.process(sumL, sumR, chunkFrames, enabled, loopL, loopR)   // (what the pipe and the caves do is done to the orbs, not to the music)
                    for (i in 0 until chunkFrames) { out[i * 2] = sumL[i].toInt().coerceIn(-32768, 32767).toShort(); out[i * 2 + 1] = sumR[i].toInt().coerceIn(-32768, 32767).toShort() }
                    if (fadeSrc != null && fadeDone >= fadeTotal) oldPcm = null
                    // A negative result means the route died (headset pulled, audio server restarted): start over cleanly.
                    if (tr.write(out, 0, out.size) < 0) { close(tr); track = null; gain = 0f; sleep(300) }
                }
            } catch (_: InterruptedException) {
            } finally {
                track?.let { close(it) }
            }
        }
    }

    // ---- decoding and synthesis ------------------------------------------------------------

    /**
     * All the recorded sound ships as Ogg Vorbis, the two forest loops (about 2.5 MB instead of 22 MB of WAV) and the three stings alike, and is
     * decoded once, at load, into the very same interleaved 16-bit stereo 44.1 kHz PCM the WAV reader used to return, so [soften], the low-pass,
     * the sting fades and the base <-> Christmas crossfade work on exactly what they always did. Vorbis keeps the file's own 44.1 kHz (Opus would decode at 48 kHz and need resampling).
     */
    private fun decodeOgg(res: Int): ShortArray {
        val bytes = context.resources.openRawResource(res).use { it.readBytes() }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(object : MediaDataSource() {
                override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
                    if (position >= bytes.size) return -1
                    val n = min(size, bytes.size - position.toInt())
                    System.arraycopy(bytes, position.toInt(), buffer, offset, n)
                    return n
                }
                override fun getSize(): Long = bytes.size.toLong()
                override fun close() {}
            })
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                if (f.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true) { extractor.selectTrack(i); format = f; break }
            }
            if (format == null) error("no audio track")
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            // Sized from the stream's own length, so the buffer is not regrown while decoding (the growth below is only a safety net).
            val seconds = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) / 1e6 else 60.0
            var out = ShortArray(((seconds * RATE).toInt() + 8192) * 2)
            var n = 0
            val dec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = dec
            dec.configure(format, null, null, 0)
            dec.start()
            val info = MediaCodec.BufferInfo()
            val deadline = System.nanoTime() + 30_000_000_000L
            var inputDone = false
            var outputDone = false
            while (!outputDone) {
                if (System.nanoTime() > deadline) error("decoder stalled")
                if (!inputDone) {
                    val i = dec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val size = extractor.readSampleData(dec.getInputBuffer(i)!!, 0)
                        if (size < 0) { dec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true }
                        else { dec.queueInputBuffer(i, 0, size, extractor.sampleTime, 0); extractor.advance() }
                    }
                }
                val o = dec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val f = dec.outputFormat
                    channels = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT); rate = f.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else if (o >= 0) {
                    if (info.size > 0) {
                        val ob = dec.getOutputBuffer(o)!!
                        ob.position(info.offset); ob.limit(info.offset + info.size)
                        val shorts = ob.order(ByteOrder.nativeOrder()).asShortBuffer()
                        val count = shorts.remaining()
                        if (n + count > out.size) out = out.copyOf(max(out.size * 3 / 2, n + count))
                        shorts.get(out, n, count)
                        n += count
                    }
                    dec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                }
            }
            if (rate != RATE) error("unexpected sample rate $rate")
            if (channels == 1) {   // not shipped, but harmless: the loop thread always works on interleaved stereo
                val stereo = ShortArray(n * 2)
                for (i in 0 until n) { stereo[i * 2] = out[i]; stereo[i * 2 + 1] = out[i] }
                return stereo
            }
            if (channels != 2) error("unexpected channel count $channels")
            n = n and 1.inv()
            return if (n == out.size) out else out.copyOf(n)
        } finally {
            try { codec?.stop() } catch (_: Exception) { }
            try { codec?.release() } catch (_: Exception) { }
            try { extractor.release() } catch (_: Exception) { }
        }
    }

    /** Crossfades the loop's tail into its head so the seam is inaudible. */
    private fun soften(src: ShortArray): ShortArray {
        val frames = src.size / 2
        val fade = min((RATE * 0.1).toInt(), frames shr 2)
        if (fade < 2) return src
        val length = frames - fade
        val out = src.copyOf(length * 2)
        for (k in 0 until fade) {
            val t = k.toFloat() / fade * (PI.toFloat() / 2)
            val s = sin(t); val c = kotlin.math.cos(t)
            for (ch in 0..1) {
                out[k * 2 + ch] = (src[k * 2 + ch] * s + src[(length + k) * 2 + ch] * c).toInt().toShort()
            }
        }
        return out
    }

    private fun loadSting(sting: Sting, res: Int, toneHz: Float) {
        try {
            val d = decodeOgg(res)
            val frames = d.size / 2
            // Muffled start/end: roll the highs off, then fade out over the last 0.35 s.
            val a = if (toneHz > 0) 1f - exp(-2f * PI.toFloat() * toneHz / RATE) else 1f
            var l = 0f; var r = 0f
            val fadeFrames = (RATE * 0.35f).toInt()
            for (i in 0 until frames) {
                l += a * (d[i * 2] - l); r += a * (d[i * 2 + 1] - r)
                val g = 0.9f * (if (i > frames - fadeFrames) (frames - i).toFloat() / fadeFrames else 1f)
                d[i * 2] = (l * g).toInt().toShort(); d[i * 2 + 1] = (r * g).toInt().toShort()
            }
            stings[sting] = d
        } catch (_: Exception) { }
    }

    /** The drone's own soft limiter: a catch makes it louder than full scale; this rounds the peaks off (tanh, from a lookup table, see OrbDrone.fastTanh) instead of letting them clip. Silent samples stay silent. */
    private fun soft(x: Float): Float = if (x == 0f) 0f else 32767f * OrbDrone.fastTanh(x / 32767f)

    private class Blip(val from: Float, val to: Float, val seconds: Float, val peak: Float, val type: Int = 0, val delay: Float = 0f)

    private fun synthesize(cue: Cue): ShortArray {
        val b = when (cue) {
            Cue.DIVE -> return Surround.dive(RATE)
            Cue.RISE -> return Surround.rise(RATE)
            // (a blow under the boost: deep, with a ring to it)
            Cue.RAM -> listOf(Blip(150f, 38f, .55f, .34f), Blip(470f, 180f, .35f, .07f, 1), Blip(61f, 40f, 1.0f, .18f, 0, .05f))
            Cue.GHOST -> listOf(Blip(220f, 440f, .75f, .08f), Blip(330f, 660f, .75f, .045f, 0, .08f))
            Cue.RING -> listOf(Blip(140f, 50f, .6f, .24f), Blip(210f, 110f, .4f, .05f, 1, .02f))   // each wave of the shockwave
            // The secret: the orb pickup (GHOST) one octave deeper, a little louder to carry on a phone speaker.
            Cue.SECRET -> listOf(Blip(110f, 220f, .75f, .1f), Blip(165f, 330f, .75f, .06f, 0, .09f))
            Cue.END -> listOf(Blip(300f, 150f, .45f, .065f))
            // The Follow orb's lens kick: the power-up pickup sound (GHOST), given a long reverb tail that lasts as long as the kick.
            Cue.ORB -> listOf(Blip(220f, 440f, .75f, .08f), Blip(330f, 660f, .75f, .045f, 0, .08f))
            // water closing over his head: a deep plunge, and bubbles after it; the lava: a low thump under the hiss
            Cue.SPLASH -> listOf(Blip(150f, 45f, .5f, .16f), Blip(420f, 760f, .09f, .03f, 0, .28f), Blip(360f, 700f, .08f, .028f, 0, .40f), Blip(520f, 900f, .07f, .022f, 0, .53f))
            Cue.BURN -> listOf(Blip(95f, 38f, .6f, .2f))
        }
        val total = b.maxOf { it.delay + it.seconds } + 0.06f + (if (cue == Cue.ORB) 1.9f else 0f)
        val mix = FloatArray((total * RATE).toInt())
        for (bl in b) {
            val start = (bl.delay * RATE).toInt()
            val n = (bl.seconds * RATE).toInt()
            val attack = min(0.03f, bl.seconds / 4)
            var phase = 0.0
            for (i in 0 until n) {
                if (start + i >= mix.size) break
                val t = i.toFloat() / RATE
                val f = bl.from * (bl.to / bl.from).pow(t / bl.seconds)
                phase += f / RATE
                val ph = (phase % 1.0).toFloat()
                val osc = when (bl.type) {
                    1 -> 4f * kotlin.math.abs(ph - 0.5f) - 1f
                    2 -> 2f * ph - 1f
                    else -> sin(2f * PI.toFloat() * ph)
                }
                val env = if (t < attack) 0.0001f * (bl.peak / 0.0001f).pow(t / attack)
                else bl.peak * (0.0001f / bl.peak).pow((t - attack) / (bl.seconds - attack))
                mix[start + i] += osc * env
            }
        }
        if (cue == Cue.SPLASH || cue == Cue.BURN) {   // (and noise: a wave's rush, dull; a hiss, bright)
            val r = java.util.Random(7); var low = 0f; val dull = if (cue == Cue.SPLASH) .10f else .55f; val loud = if (cue == Cue.SPLASH) .30f else .055f; val last = if (cue == Cue.SPLASH) .5f else .75f
            for (i in mix.indices) { val t = i.toFloat() / RATE; if (t > last) break; low += dull * (r.nextFloat() * 2 - 1 - low); mix[i] += low * loud * min(1f, t / .02f) * (1 - t / last).pow(2) }
        }
        val heard = if (cue == Cue.ORB) reverb(mix) else mix
        return ShortArray(heard.size) { (heard[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
    }

    /** A small Schroeder reverb (five damped combs into two allpasses): the sound as if heard in a big hall, with a ~1.8 s tail. */
    private fun reverb(src: FloatArray): FloatArray {
        val wet = FloatArray(src.size)
        for (d in intArrayOf(1687, 1601, 2053, 2251, 2399)) {
            val buf = FloatArray(d)
            var idx = 0
            var damp = 0f
            for (i in src.indices) {
                val y = buf[idx]
                damp += 0.4f * (y - damp)
                buf[idx] = src[i] + damp * 0.86f
                if (++idx >= d) idx = 0
                wet[i] += y
            }
        }
        for (d in intArrayOf(556, 441)) {
            val buf = FloatArray(d)
            var idx = 0
            for (i in wet.indices) {
                val x = wet[i]
                val y = buf[idx] - 0.5f * x
                buf[idx] = x + 0.5f * y
                wet[i] = y
                if (++idx >= d) idx = 0
            }
        }
        val fadeFrames = (RATE * 0.15f).toInt()
        return FloatArray(src.size) { i ->
            val fade = if (i > src.size - fadeFrames) (src.size - i).toFloat() / fadeFrames else 1f
            (src[i] * 0.8f + wet[i] * 0.35f) * fade
        }
    }
}
