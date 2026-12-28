/*
 * Woodland Weave Run - sim/Ghost.kt
 * A time trial's run, small enough to be kept by the dozen and sent to a friend (6.0.0): the course, the difficulty, the time, whose it was, and the orb's way ten times a second, packed
 * ([Ghost.pack], some 8 kB a minute). It is raced against as a faint orb ([ghostAt]) and can be watched again ([Ghost.tape]). What comes from outside is checked in [Ghost.unpack]. Pure Kotlin (GhostTest).
 */
package com.woodlandweave.run.sim

import com.woodlandweave.run.world.CourseCatalog
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class Ghost(val track: Int, val difficulty: Int, val timeMs: Int, val bestLapMs: Int, val name: String, val colour: Int, val at: Long, private val p: IntArray) {
    val time get() = timeMs / 1000.0
    val n get() = p.size / F
    private fun v(i: Int, k: Int) = p[i.coerceIn(0, n - 1) * F + k]

    /** Where the run was at [t] s of its race: smooth through its marks. */
    fun sample(t: Double): PodSample {
        val u = ((t - FROM) / STEP).coerceIn(0.0, n - 1.0); val i = min(u.toInt(), n - 2).coerceAtLeast(0); val f = u - i
        val cut = v(i, 7) != v(i + 1, 7)
        if (cut) return mark(if (f < .5) i else i + 1, t)
        fun c(k: Int): Double {   // (Catmull-Rom; not over a cut)
            val b = v(i, k).toDouble(); val c = v(i + 1, k).toDouble(); val a = if (v(i - 1, 7) == v(i, 7)) v(i - 1, k).toDouble() else b; val d = if (v(i + 2, 7) == v(i, 7)) v(i + 2, k).toDouble() else c
            return (b + .5 * f * (c - a + f * (2 * a - 5 * b + 4 * c - d + f * (3 * (b - c) + d - a)))) / 100
        }
        fun g(k: Int): Double {   // (and how fast that goes, m/s)
            val b = v(i, k).toDouble(); val c = v(i + 1, k).toDouble(); val a = if (v(i - 1, 7) == v(i, 7)) v(i - 1, k).toDouble() else b; val d = if (v(i + 2, 7) == v(i, 7)) v(i + 2, k).toDouble() else c
            return .5 * (c - a + f * (2 * (2 * a - 5 * b + 4 * c - d) + 3 * f * (3 * (b - c) + d - a))) / 100 / STEP
        }
        fun m(k: Int) = (v(i, k) + (v(i + 1, k) - v(i, k)) * f) / 100.0
        val vx = g(0); val vy = g(1); val vz = g(2); val near = if (f < .5) i else i + 1; val fl = v(near, 6); val sp = max(kotlin.math.sqrt(vx * vx + vy * vy + vz * vz), 1e-6)
        val still = sp < 1.0; val h = atan2(-vx, -vz)
        return PodSample(t, c(0), c(2), if (still) atan2(-v(near, 8) / 100.0, -v(near, 9) / 100.0) else h, vx, vz, fl shr 4 and 15, 0, fl and 1 != 0, fl and 2 != 0, if (t >= time) time else -1.0, c(1), vy,
            if (still) v(near, 8) / 100.0 else vx / sp, if (still) 0.0 else vy / sp, if (still) v(near, 9) / 100.0 else vz / sp, m(3), m(4), m(5), if (fl and 4 != 0) .5 else 0.0, held = fl and 8 != 0, resets = v(near, 7))
    }
    private fun mark(i: Int, t: Double): PodSample { val fl = v(i, 6); val x = v(i, 8) / 100.0; val z = v(i, 9) / 100.0
        return PodSample(t, v(i, 0) / 100.0, v(i, 2) / 100.0, atan2(-x, -z), 0.0, 0.0, fl shr 4 and 15, 0, fl and 1 != 0, fl and 2 != 0, if (t >= time) time else -1.0, v(i, 1) / 100.0, 0.0, x, 0.0, z, v(i, 3) / 100.0, v(i, 4) / 100.0, v(i, 5) / 100.0, held = fl and 8 != 0, resets = v(i, 7)) }

    /** The run as a tape to be watched. The course must be the one in play. */
    fun tape(): RaceTape {
        val out = RaceTape(track, RaceTrack.laps); val b = Rival(RivalSpec("me", name, RivalKind.GHOST, 0, colour)); val q = PodTape("me", name, colour); out.pods += q
        var t = FROM; var lap = 0; var turbo = 0.0; var shot = -1.0; val end = FROM + (n - 1) * STEP
        while (t <= end) {
            ghostAt(b, this, t); val r = b.race
            // (its boosts begin where the mark does: the shot and what is left of it are made up from that)
            if (r.turbo > 0 && turbo <= 0) shot = 0.0 else if (shot >= 0) { shot += 1.0 / 30; if (shot > 1.9) shot = -1.0 }
            turbo = r.turbo; r.shotT = shot
            q.add(sampleOf(b, t)); if (r.lap > lap) { lap = r.lap; out.lapEnds += min(t, time) }
            t += 1.0 / 30
        }
        return out
    }

    fun pack(): ByteArray {
        val raw = ByteArrayOutputStream(); val o = DataOutputStream(raw)
        o.writeInt(MAGIC); o.writeByte(track + 32 * rev(track)); o.writeByte(difficulty); o.writeInt(timeMs); o.writeInt(bestLapMs); o.writeUTF(name.take(20)); o.writeByte(colour); o.writeLong(at); o.writeShort(n)
        val z = DataOutputStream(DeflaterOutputStream(raw)); val was = IntArray(F)
        // field by field, as the change of the change: a steady flight is mostly zeros
        for (k in 0 until F) { var a = 0; var d = 0; for (i in 0 until n) { val e = p[i * F + k] - a; val c = if (k < 6 || k > 7) e - d else e; d = e; a = p[i * F + k]; var u = (c shl 1) xor (c shr 31); while (u and 127.inv() != 0) { z.writeByte((u and 127) or 128); u = u ushr 7 }; z.writeByte(u) }; was[k] = a }
        z.close(); return raw.toByteArray()
    }

    companion object {
        /** x, y, z (cm); up x 3, flags (1 crossed, 2 boost, 4 in the air, 8 held, 16.. laps), cuts, the way it looks from above x 2. */
        const val F = 10
        /** So often (s) a mark; from so long before the go. */
        const val STEP = 0.1; const val FROM = -0.5
        /** Which way of that course it was ridden on: a run on an older one leads through the rocks (Infinity is another way since 8.2.0). */
        private fun rev(track: Int) = if (track == CourseCatalog.INFINITY) 1 else 0
        private const val MAGIC = 0x57574731; private const val MOST = 9100

        /** The player's run on [t], finished at [time]. Null: there is none on it. */
        fun of(t: RaceTape, difficulty: Int, name: String, colour: Int, at: Long): Ghost? {
            val me = t.pods.firstOrNull() ?: return null; val time = t.lapEnds.lastOrNull() ?: return null; if (me.n < 30) return null
            val n = min(MOST, ((min(me.to, time + 2.5) - FROM) / STEP).toInt() + 1); val p = IntArray(n * F)
            for (i in 0 until n) { val s = me.at(FROM + i * STEP)!!; val k = i * F; fun q(v: Double) = (v * 100).roundToInt()
                p[k] = q(s.x); p[k + 1] = q(s.y); p[k + 2] = q(s.z); p[k + 3] = q(s.ux); p[k + 4] = q(s.uy); p[k + 5] = q(s.uz)
                p[k + 6] = (if (s.crossed) 1 else 0) or (if (s.turbo) 2 else 0) or (if (s.air > .05) 4 else 0) or (if (s.held) 8 else 0) or (s.lap.coerceIn(0, 15) shl 4); p[k + 7] = s.resets - me.sample(0).resets
                p[k + 8] = q(-kotlin.math.sin(s.heading)); p[k + 9] = q(-kotlin.math.cos(s.heading)) }
            val laps = t.lapEnds.mapIndexed { k, e -> e - (if (k == 0) 0.0 else t.lapEnds[k - 1]) }
            return Ghost(t.track, difficulty, (time * 1000).roundToInt(), ((laps.minOrNull() ?: time) * 1000).roundToInt(), name, colour, at, p)
        }

        /** Null for anything that is not a whole, sane run on a course there is ([tracks]). */
        fun unpack(b: ByteArray, tracks: Int): Ghost? = runCatching {
            if (b.size > 200_000) return null
            val i = DataInputStream(b.inputStream()); if (i.readInt() != MAGIC) return null
            val kind = i.readUnsignedByte(); val track = kind % 32; if (kind / 32 != rev(track)) return null; val diff = i.readUnsignedByte(); val ms = i.readInt(); val lap = i.readInt(); val name = i.readUTF(); val col = i.readUnsignedByte(); val at = i.readLong(); val n = i.readUnsignedShort()
            if (track >= tracks || diff > 2 || ms !in 1000..900_000 || lap !in 0..ms || name.length > 40 || n !in 10..MOST) return null
            val z = InflaterInputStream(i).buffered(); val p = IntArray(n * F)
            for (k in 0 until F) { var a = 0; var d = 0; for (q in 0 until n) { var u = 0; var sh = 0; while (true) { val c = z.read(); if (c < 0 || sh > 28) return null; u = u or ((c and 127) shl sh); if (c < 128) break; sh += 7 }
                val c = (u ushr 1) xor -(u and 1); val e = if (k < 6 || k > 7) c + d else c; d = e; a += e; p[q * F + k] = a } }
            for (q in 0 until n) if (abs(p[q * F].toLong()) > 100_000_000 || abs(p[q * F + 1].toLong()) > 100_000 || abs(p[q * F + 2].toLong()) > 100_000_000 || p[q * F + 6] !in 0..255) return null
            Ghost(track, diff, ms, lap, name.filter { !it.isISOControl() }.trim().take(20).ifEmpty { "Racer" }, col.coerceIn(0, ORB_COLOURS - 1), at, p)
        }.getOrNull()
    }
}

/** Puts [b] where the ghost was at [t] s of its race, and finds its place on the course. */
fun ghostAt(b: PodBody, g: Ghost, t: Double) {
    val p = g.sample(t); val r = b.race; val sp = r.orb.spot; val far = abs(p.x - b.x) + abs(p.z - b.z) > 25
    if (RaceTrack.grand != null) {   // (on another stage: only if it is just before or behind the passage it is in our world too)
        val q = RaceTrack; val on = min(p.lap, q.laps - 1); val by = on - q.leg; val w = q.world; w.route.find(p.x, p.y + ORB_R, p.z, sp, false); val a = w.route.arc(sp); val near = kotlin.math.hypot(w.main.x[w.main.at(a)] - p.x, w.main.z[w.main.at(a)] - p.z) < 60
        val here = by == 0 || near && (by == 1 && a > q.goal - 30 && reaches(q.raced(q.leg, a)) || by == -1 && a < q.start + 30 && a > 12)
        r.time = max(0.0, t); r.finished = t >= g.time; r.finishTime = if (r.finished) g.time else -1.0; val raced = if (here) q.raced(q.leg, a) else q.legsBefore(on) + q.legMetres(on) * .5
        if (!here && b is Rival) { hide(b, raced); r.lap = p.lap; return }
        place(b, p.copy(index = (q.arcOf(on, raced).coerceAtLeast(0.0) / com.woodlandweave.run.world.LINE_STEP).toInt(), turboLeft = if (p.turbo) 1.0 else 0.0)); if (r.finished) r.lap = max(r.lap, q.laps); return
    }
    RaceTrack.world.route.find(p.x, p.y + ORB_R, p.z, sp, r.orb.placed && !far)
    val arc = RaceTrack.world.route.arc(sp)
    place(b, p.copy(line = sp.line, spot = sp.i, side = sp.side, index = RaceTrack.world.main.at(arc), turboLeft = if (p.turbo) 1.0 else 0.0)); r.arc = arc; r.time = max(0.0, t)
    r.finished = t >= g.time; r.finishTime = if (r.finished) g.time else -1.0; if (r.finished) r.lap = max(r.lap, RaceTrack.laps)
}
