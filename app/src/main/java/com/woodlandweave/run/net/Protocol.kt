/*
 * Woodland Weave Run - net/Protocol.kt
 * The multiplayer's own language, pure Kotlin (ProtocolTest): the codes, the payload every message is written in, the start list, an orb's state as 66 bytes, the round trips and the clock offset
 * between two phones. The rooms and what is said in them: Rooms.kt.
 *
 * Everything that comes from the network goes through the parse functions here before it reaches the game: anyone in a room may send
 * anything.
 */
package com.woodlandweave.run.net

import com.woodlandweave.run.sim.ORB_COLOURS
import com.woodlandweave.run.sim.PodSample
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

// ───────── codes and names ─────────

/** The letters of codes and ids: no 0/o, 1/l (read aloud or typed, they are not mixed up). */
private const val ALPHABET = "abcdefghijkmnpqrstuvwxyz23456789"
private val rnd = SecureRandom()

/** A new random code of [n] letters: a room's code (20: about 100 bits, it is the room's secret), a device id (12), a race's id (20). */
fun newCode(n: Int = 20): String = String(CharArray(n) { ALPHABET[rnd.nextInt(ALPHABET.length)] })

fun validCode(c: String, n: Int = 20) = c.length == n && c.all { it in ALPHABET }

/** A name as shown: trimmed, no control characters, at most 20 characters; empty becomes "Racer". */
fun cleanName(n: String): String = n.filter { !it.isISOControl() }.trim().take(20).ifEmpty { "Racer" }

// ───────── messages ─────────

/** key=value;key=value with the values URL-encoded: the payload of every message (at most [KV_MAX] characters). */
fun encodeKv(m: Map<String, String>): String = m.entries.joinToString(";") { (k, v) -> k + "=" + URLEncoder.encode(v, "UTF-8") }

const val KV_MAX = 9000

/** The other way; null for anything malformed or too long. */
fun decodeKv(s: String): Map<String, String>? {
    if (s.length > KV_MAX) return null
    if (s.isEmpty()) return emptyMap()
    val out = LinkedHashMap<String, String>()
    for (part in s.split(';')) {
        val i = part.indexOf('='); if (i <= 0) return null
        val k = part.substring(0, i); if (!k.all { it.isLetterOrDigit() }) return null
        out[k] = runCatching { URLDecoder.decode(part.substring(i + 1), "UTF-8") }.getOrNull() ?: return null
    }
    return out
}

/** The laps, the difficulty (0..2) and the course of a race. */
data class RaceRules(val laps: Int, val difficulty: Int, val course: Int, val track: Int = 0)

/** An orb colour from the network: 0 until [ORB_COLOURS], anything else (or nothing: an older phone) is [fallback]. */
fun cleanColour(raw: String?, fallback: Int = 0): Int = raw?.toIntOrNull()?.takeIf { it in 0 until ORB_COLOURS } ?: fallback

/** One racer on the start list: device, name, grid slot and the colour of the orb (0 until [ORB_COLOURS]). */
data class Entry(val dev: String, val name: String, val slot: Int, val colour: Int = 0)

/**
 * The start list with every orb in a colour of its own, as far as the colours go: in the order of the list (the host first) each racer keeps the
 * colour asked for if it is still free, otherwise it gets the first free one. With more racers than colours the rest keep what they asked for.
 */
fun uniqueColours(entries: List<Entry>): List<Entry> {
    val used = HashSet<Int>()
    return entries.map { e ->
        val want = e.colour.coerceIn(0, ORB_COLOURS - 1)
        val got = if (want !in used) want else (0 until ORB_COLOURS).firstOrNull { it !in used } ?: want
        used += got
        e.copy(colour = got)
    }
}

/**
 * The start, from the one who keeps the clock (Rooms.kt: the one who began to play): the race, the moment of the go in the host's clock (ms), and the grid. Every phone
 * turns the moment into its own clock with its measured offset to the host's. [round]: the how-manieth race it is in the room's game.
 */
data class Start(val id: String, val goAtHostMs: Long, val entries: List<Entry>, val rules: RaceRules, val round: Int = 0)
fun encodeStart(v: Start) = encodeKv(mapOf(
    "id" to v.id, "go" to "${v.goAtHostMs}", "laps" to "${v.rules.laps}", "diff" to "${v.rules.difficulty}", "course" to "${v.rules.course}", "track" to "${v.rules.track}", "round" to "${v.round}",
    "grid" to v.entries.joinToString(",") { "${it.dev}:${it.slot}:${URLEncoder.encode(it.name, "UTF-8")}:${it.colour}" }))
fun parseStart(s: String): Start? {
    val m = decodeKv(s) ?: return null
    val id = m["id"]?.takeIf { validCode(it) } ?: return null
    val go = m["go"]?.toLongOrNull() ?: return null
    val laps = m["laps"]?.toIntOrNull()?.takeIf { it in 1..9 } ?: return null
    val diff = m["diff"]?.toIntOrNull()?.takeIf { it in 0..2 } ?: return null
    val course = m["course"]?.toIntOrNull()?.takeIf { it in 0..99 } ?: return null
    val entries = (m["grid"] ?: return null).split(',').map { e ->
        val p = e.split(':'); if (p.size != 3 && p.size != 4) return null   // (3: the list of a phone from before the orbs' colours)
        val dev = p[0].takeIf { validCode(it, 12) } ?: return null
        val slot = p[1].toIntOrNull()?.takeIf { it in 0..7 } ?: return null
        Entry(dev, cleanName(runCatching { URLDecoder.decode(p[2], "UTF-8") }.getOrDefault("")), slot, cleanColour(p.getOrNull(3), slot % ORB_COLOURS))
    }
    if (entries.isEmpty() || entries.size > 8 || entries.map { it.slot }.toSet().size != entries.size) return null
    val track = m["track"]?.toIntOrNull()?.takeIf { it in 0..99 } ?: 0
    return Start(id, go, entries, RaceRules(laps, diff, course, track), m["round"]?.toIntOrNull()?.takeIf { it in 0..100_000 } ?: 0)
}

// ───────── an orb's state ─────────

/** The fast channel's packets begin with what they are: a state, or a look at the round trip and its answer. */
const val FAST_STATE: Byte = 3
const val FAST_PING: Byte = 4
const val FAST_PONG: Byte = 5
const val STATE_BYTES = 66

/**
 * What puts an orb into another phone's picture, live: what it is (1), flags (1), laps (1), cuts (1), sequence (4), race time ms (4), x, y, z (float), speed x, y, z (cm/s, 2 each), heading (2), nose and up
 * (2 each axis, 1/32000), time in the air, boost left, gathering left, shot, hit (ms, 2 each, -1 none), energy (1), line (1), its sample there (2), the main line's (2), side (cm, 2), finish ms (4).
 */
fun encodeState(p: PodSample, seq: Int): ByteArray {
    val b = ByteBuffer.allocate(STATE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    fun ms(v: Double) = if (v < 0) -1 else (v * 1000).toInt().coerceIn(0, 32000)
    fun s(v: Double, k: Double) { b.putShort((v * k).coerceIn(-32000.0, 32000.0).toInt().toShort()) }
    val flags = (if (p.crossed) 1 else 0) or (if (p.turbo) 2 else 0) or (if (p.finishTime >= 0) 4 else 0) or (if (p.held) 8 else 0)
    b.put(FAST_STATE).put(flags.toByte()).put(p.lap.coerceIn(0, 120).toByte()).put(p.resets.toByte()).putInt(seq).putInt((p.t * 1000).toInt())
    b.putFloat(p.x.toFloat()).putFloat(p.y.toFloat()).putFloat(p.z.toFloat())
    s(p.vx, 100.0); s(p.vy, 100.0); s(p.vz, 100.0); s(atan2(sin(p.heading), cos(p.heading)), 10000.0)
    s(p.nx, 32000.0); s(p.ny, 32000.0); s(p.nz, 32000.0); s(p.ux, 32000.0); s(p.uy, 32000.0); s(p.uz, 32000.0)
    b.putShort(ms(p.air).toShort()).putShort(ms(p.turboLeft).toShort()).putShort(ms(p.ignite).toShort()).putShort(ms(p.shotT).toShort()).putShort(ms(p.caughtT).toShort())
    b.put((p.energy.coerceIn(0.0, 1.0) * 200).toInt().toByte()).put(p.line.coerceIn(0, 120).toByte()).putShort(p.spot.coerceIn(0, 32000).toShort()).putShort(p.index.coerceIn(0, 32000).toShort())
    s(p.side, 100.0); b.putInt(if (p.finishTime >= 0) (p.finishTime * 1000).toInt() else -1)
    return b.array()
}

/** A state from the wire, checked (size, finite and sane numbers); null for anything else. Second: its sequence number. */
fun decodeState(bytes: ByteArray): Pair<PodSample, Int>? {
    if (bytes.size != STATE_BYTES || bytes[0] != FAST_STATE) return null
    val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN); b.get()
    val flags = b.get().toInt(); val lap = b.get().toInt(); val cuts = b.get().toInt(); val seq = b.int; val t = b.int / 1000.0
    val x = b.float.toDouble(); val y = b.float.toDouble(); val z = b.float.toDouble()
    fun s(k: Double) = b.short / k
    val vx = s(100.0); val vy = s(100.0); val vz = s(100.0); val h = s(10000.0)
    val nx = s(32000.0); val ny = s(32000.0); val nz = s(32000.0); val ux = s(32000.0); val uy = s(32000.0); val uz = s(32000.0)
    fun ms(): Double { val v = b.short.toInt(); return if (v < 0) -1.0 else v / 1000.0 }
    val air = ms(); val turbo = ms(); val ignite = ms(); val shot = ms(); val hit = ms(); val energy = (b.get().toInt() and 255) / 200.0; val line = b.get().toInt(); val spot = b.short.toInt(); val index = b.short.toInt(); val side = s(100.0); val fin = b.int
    if (!x.isFinite() || !y.isFinite() || !z.isFinite() || abs(y) > 2000 || abs(x) > 1e6 || abs(z) > 1e6 || t < -20 || t > 86400 || lap < 0 || line < 0 || index < 0 || spot < 0) return null
    return PodSample(t, x, z, h, vx, vz, lap, index, flags and 1 != 0, flags and 2 != 0, if (flags and 4 != 0 && fin >= 0) fin / 1000.0 else -1.0, y, vy, nx, ny, nz, ux, uy, uz,
        max(0.0, air), max(0.0, turbo), max(0.0, ignite), shot, hit, energy.coerceIn(0.0, 1.0), line, spot, side, flags and 8 != 0, cuts) to seq
}

/** The round trip on the fast channel: our clock at sending comes back with the other's at answering (ms). */
fun fastPing(t0: Long): ByteArray = ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN).put(FAST_PING).putLong(t0).array()
fun fastPong(ping: ByteArray, t1: Long): ByteArray? = if (ping.size != 9) null else ByteBuffer.allocate(17).order(ByteOrder.LITTLE_ENDIAN).put(FAST_PONG).put(ping, 1, 8).putLong(t1).array()
fun readPong(b: ByteArray): Pair<Long, Long>? = if (b.size != 17 || b[0] != FAST_PONG) null else ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).let { it.get(); it.long to it.long }

// ───────── the clock ─────────

/** A ping: our clock at sending. A pong: that, and the other's clock at answering. */
fun encodePing(t0: Long) = encodeKv(mapOf("t0" to "$t0"))
fun parsePing(s: String): Long? = decodeKv(s)?.get("t0")?.toLongOrNull()
fun encodePong(t0: Long, t1: Long) = encodeKv(mapOf("t0" to "$t0", "t1" to "$t1"))
fun parsePong(s: String): Pair<Long, Long>? { val m = decodeKv(s) ?: return null; return (m["t0"]?.toLongOrNull() ?: return null) to (m["t1"]?.toLongOrNull() ?: return null) }

/**
 * The other phone's clock against ours, from ping-pongs (NTP's way: its clock at answering minus the middle of our send and receive),
 * trusting the round trips that were quickest (the least delayed one way or the other).
 */
class ClockSync {
    private val samples = ArrayList<Pair<Long, Long>>()   // (offset, round trip)
    /** A pong back: sent at [t0] (ours), answered at [t1] (theirs), received at [t2] (ours). */
    fun add(t0: Long, t1: Long, t2: Long) {
        val rtt = t2 - t0
        if (rtt < 0 || rtt > 10_000) return
        samples += (t1 - (t0 + t2) / 2) to rtt
        if (samples.size > 16) samples.removeAt(0)
    }
    val count get() = samples.size
    /** Their clock minus ours (ms): the mean of the three quickest round trips; 0 with none. */
    val offset: Long get() = samples.sortedBy { it.second }.take(3).let { q -> if (q.isEmpty()) 0L else q.sumOf { it.first } / q.size }
    /** The quickest round trip (ms), -1 with none. */
    val rtt: Long get() = samples.minOfOrNull { it.second } ?: -1L
}
