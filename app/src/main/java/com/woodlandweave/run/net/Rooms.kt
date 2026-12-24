/*
 * Woodland Weave Run - net/Rooms.kt
 * Rooms (6.0.0), after OurPlace's: a room is a secret code of 20 letters (its topic and its key come from it). Whoever makes one shares the code; whoever has it is in. It stays on both phones until
 * it is deleted there. Pure Kotlin (RoomsTest, RoomPlayTest):
 *  - the saved rooms with who has been seen in them, a room's link and code and how to read them back from any text;
 *  - the greeting ([Hello]) at every connection: the name, the colour, and a mark of the picture. What has changed since the last time is taken over; a new picture is asked for;
 *  - what is sent in pieces ([Blob]: a picture, a time trial's run);
 *  - playing in a room ([RoomPlay]): every phone keeps saying where it stands ([Seat]), and each works out the same from it: who plays, whose turn it is to choose the course (the other one first,
 *    then in turn), and whether all are ready. A message lost on the way does no harm: the next one says it again;
 *  - a time trial to beat ([Dare]) and what became of it ([DareResult]).
 */
package com.woodlandweave.run.net

import com.woodlandweave.run.sim.ORB_COLOURS
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Base64

/** You: your device id, your name, the mark of your picture ("" none). */
data class Profile(val dev: String, val name: String, val colour: Int = 0, val picture: String = "")

/** Someone who has been in a room: what they were like the last time, and when that was (ms). */
data class Member(val dev: String, val name: String, val colour: Int = 0, val picture: String = "", val seen: Long = 0)

/** A room on this phone. [mine]: made here. */
data class SavedRoom(val code: String, val name: String, val mine: Boolean, val made: Long, val members: List<Member> = emptyList())

fun cleanRoom(n: String): String = n.filter { !it.isISOControl() }.trim().take(24)

// ───────── codes and links ─────────

/** The code as it is read and typed: abcde-fghij-... */
fun showCode(c: String) = c.uppercase().chunked(5).joinToString("-")
fun roomToken(code: String) = "room:$code"
/** The room's link (what is after # never reaches a server, even if it is opened in a browser). */
fun roomLink(r: SavedRoom) = "weaveracer://room#${r.code}~${URLEncoder.encode(r.name, "UTF-8")}"
fun shareRoom(r: SavedRoom) = "Race me in Woodland Weave! Room \"${r.name}\": ${roomLink(r)}\nOr type the code under Multiplayer, Join: ${showCode(r.code)}"

/** The code (and the room's name, "" when it is not said) in any text: a link, a whole message, a code with or without dashes. Null: there is none. */
fun readRoom(text: String): Pair<String, String>? {
    Regex("room#([a-z2-9]{20})(?:~([^\\s]*))?").find(text)?.let { m -> if (validCode(m.groupValues[1])) return m.groupValues[1] to cleanRoom(runCatching { URLDecoder.decode(m.groupValues[2], "UTF-8") }.getOrDefault("")) }
    Regex("(?<![A-Za-z0-9])([A-Za-z2-9]{5})[- ]([A-Za-z2-9]{5})[- ]([A-Za-z2-9]{5})[- ]([A-Za-z2-9]{5})(?![A-Za-z0-9])").findAll(text).forEach { m -> val c = m.groupValues.drop(1).joinToString("").lowercase(); if (validCode(c)) return c to "" }
    val bare = text.trim().lowercase().replace("-", "").replace(" ", ""); return if (validCode(bare)) bare to "" else null
}

/** The room of two who were friends before there were rooms: the same code on both phones, from both friend codes. */
fun friendRoom(a: String, b: String): String {
    val h = MessageDigest.getInstance("SHA-256").digest(("friends:" + listOf(a, b).sorted().joinToString(":")).toByteArray()); val abc = "abcdefghijkmnpqrstuvwxyz23456789"
    return String(CharArray(20) { abc[(h[it].toInt() and 255) % abc.length] })
}

// ───────── how the rooms are kept ─────────

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
private fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault("")
fun writeRooms(l: List<SavedRoom>) = l.joinToString("\n") { r -> listOf(r.code, enc(r.name), if (r.mine) "1" else "0", "${r.made}", r.members.joinToString(",") { "${it.dev}:${enc(it.name)}:${it.colour}:${it.picture}:${it.seen}" }).joinToString("\t") }
fun readRooms(s: String): List<SavedRoom> = s.lines().mapNotNull { line ->
    val t = line.split('\t'); if (t.size != 5 || !validCode(t[0])) return@mapNotNull null
    SavedRoom(t[0], cleanRoom(dec(t[1])), t[2] == "1", t[3].toLongOrNull() ?: 0, t[4].split(',').mapNotNull { m -> val q = m.split(':'); if (q.size != 5 || !validCode(q[0], 12)) null else Member(q[0], cleanName(dec(q[1])), cleanColour(q[2]), cleanMark(q[3]), q[4].toLongOrNull() ?: 0) })
}.distinctBy { it.code }

// ───────── the greeting ─────────

/** Said at every connection, and again when something of it changes. [picture]: the mark (a hash) of the picture, "" for none. */
data class Hello(val dev: String, val name: String, val colour: Int, val picture: String)
fun cleanMark(m: String?) = m?.takeIf { it.length == 16 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } } ?: ""
/** The mark of a picture (or of anything): the start of its SHA-256. */
fun markOf(b: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(b).take(8).joinToString("") { "%02x".format(it) }
fun encodeHello(h: Hello) = encodeKv(mapOf("dev" to h.dev, "name" to h.name, "col" to "${h.colour}", "pic" to h.picture))
fun parseHello(s: String): Hello? { val m = decodeKv(s) ?: return null; return Hello(m["dev"]?.takeIf { validCode(it, 12) } ?: return null, cleanName(m["name"] ?: ""), cleanColour(m["col"]), cleanMark(m["pic"])) }

/** What a greeting changes in the room's list; [askPicture]: they have another picture than the one that is kept here ([have]: the marks of the pictures here). */
class Met(val room: SavedRoom, val changed: Boolean, val askPicture: Boolean)
fun meet(r: SavedRoom, h: Hello, now: Long, have: (String) -> Boolean): Met {
    val was = r.members.firstOrNull { it.dev == h.dev }; val m = Member(h.dev, h.name, h.colour, h.picture, now)
    val list = if (was == null) (r.members + m).sortedByDescending { it.seen }.take(16) else r.members.map { if (it.dev == h.dev) m else it }
    return Met(r.copy(members = list), was == null || was.copy(seen = now) != m, h.picture.isNotEmpty() && !have(h.picture))
}

// ───────── things in pieces ─────────

/** A piece of something that is too long for one message: [kind] "pic" or "run", [id], piece [i] of [n]. */
data class Blob(val kind: String, val id: String, val i: Int, val n: Int, val data: String)
const val BLOB_PIECE = 6000
private const val BLOB_MOST = 40
fun cutBlob(kind: String, id: String, bytes: ByteArray): List<String> {
    val all = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes); val p = all.chunked(BLOB_PIECE)
    return if (p.size > BLOB_MOST) emptyList() else p.mapIndexed { i, d -> encodeKv(mapOf("k" to kind, "id" to id, "i" to "$i", "n" to "${p.size}", "d" to d)) }
}
fun parseBlob(s: String): Blob? {
    val m = decodeKv(s) ?: return null; val n = m["n"]?.toIntOrNull()?.takeIf { it in 1..BLOB_MOST } ?: return null
    return Blob(m["k"]?.takeIf { it == "pic" || it == "run" } ?: return null, m["id"]?.takeIf { it.length in 8..32 && it.all { c -> c.isLetterOrDigit() } } ?: return null, m["i"]?.toIntOrNull()?.takeIf { it in 0 until n } ?: return null, n, m["d"]?.takeIf { it.length <= BLOB_PIECE } ?: return null)
}
/** Puts the pieces together again; a few things at a time from one phone. */
class BlobIn {
    private class Part(val n: Int) { val d = arrayOfNulls<String>(n) }
    private val open = LinkedHashMap<String, Part>()
    /** The whole thing, once its last piece is there. */
    fun add(from: String, b: Blob): ByteArray? {
        val key = "$from/${b.kind}/${b.id}"; val p = open.getOrPut(key) { Part(b.n) }; if (p.n != b.n) { open.remove(key); return null }
        p.d[b.i] = b.data; while (open.size > 6) open.remove(open.keys.first())
        if (p.d.any { it == null }) return null
        open.remove(key); return runCatching { Base64.getUrlDecoder().decode(p.d.joinToString("")) }.getOrNull()
    }
}

// ───────── playing together ─────────

/**
 * Where one phone stands in a room's game: whether it plays, and since when (ms); [round]: the races driven since they have been playing; [pick], [diff]: the course and the difficulty it has chosen, if
 * it is its turn in [pickRound] (-1 none); [ready]: what it is ready for ([RoomPlay.key]); [race]: the race it is in.
 */
data class Seat(val dev: String, val play: Boolean = false, val since: Long = 0, val round: Int = 0, val pick: Int = -1, val diff: Int = 1, val pickRound: Int = -1, val ready: String = "", val race: String = "")
fun encodeSeat(s: Seat) = encodeKv(mapOf("dev" to s.dev, "play" to (if (s.play) "1" else "0"), "since" to "${s.since}", "round" to "${s.round}", "pick" to "${s.pick}", "diff" to "${s.diff}", "pr" to "${s.pickRound}", "ready" to s.ready, "race" to s.race))
fun parseSeat(s: String): Seat? {
    val m = decodeKv(s) ?: return null; fun i(k: String, r: IntRange) = m[k]?.toIntOrNull()?.takeIf { it in r }
    return Seat(m["dev"]?.takeIf { validCode(it, 12) } ?: return null, m["play"] == "1", m["since"]?.toLongOrNull() ?: return null, i("round", 0..100_000) ?: return null, i("pick", -1..99) ?: return null, i("diff", 0..2) ?: return null,
        i("pr", -1..100_000) ?: return null, (m["ready"] ?: "").take(40), (m["race"] ?: "").let { if (validCode(it)) it else "" })
}

class RoomPlay(private val me: String) {
    var mine = Seat(me); private set
    private val others = HashMap<String, Seat>(); private val heardAt = HashMap<String, Long>()
    /** After a race one says when one wants the next; before the first there is nothing to wait for. */
    var wantsNext = true; private set
    private var aloneSince = -1L

    /** Who plays, the one who has been here longest first. */
    val players: List<Seat> get() = (others.values + mine).filter { it.play }.sortedWith(compareBy({ it.since }, { it.dev }))
    /** The one who began: he keeps the clock, and gives the start. */
    val starter: Seat? get() = players.firstOrNull()
    val round: Int get() = players.maxOfOrNull { it.round } ?: 0
    /** Whose turn it is to choose the course: the ones who came first, the one who began last, and round again. */
    val chooser: Seat? get() { val p = players; if (p.size < 2) return null; val turn = p.drop(1) + p[0]; return turn[round % turn.size] }
    val myTurn get() = chooser?.dev == me
    /** The course chosen for the next race; -1: not yet. */
    val picked: Seat? get() = chooser?.takeIf { it.pick >= 0 && it.pickRound == round }
    /** What everyone has to be ready for: this very race with these very people. */
    val key: String get() = picked?.let { c -> "$round.${c.pick}.${c.diff}.${players.size}" } ?: ""
    /** Someone still races. */
    val racing get() = players.any { it.race.isNotEmpty() }
    /** All are ready, and it is mine to give the start. */
    val go: Boolean get() { val k = key; return k.isNotEmpty() && starter?.dev == me && players.all { it.ready == k && it.race.isEmpty() } }

    fun heard(s: Seat, now: Long) { if (s.dev != me) { others[s.dev] = s; heardAt[s.dev] = now } }
    fun left(dev: String) { others.remove(dev) }
    fun clear() { others.clear(); mine = Seat(me); wantsNext = true; aloneSince = -1 }

    fun sit(now: Long) { mine = Seat(me, true, now); wantsNext = true; aloneSince = -1 }
    fun stand() { mine = Seat(me) }
    /** My turn: this course. False: it is not. */
    fun choose(track: Int, diff: Int): Boolean { if (!myTurn) return false; mine = mine.copy(pick = track, diff = diff, pickRound = round); wantsNext = true; return true }
    fun next() { wantsNext = true }
    /** I have [key]'s course standing here and want to race on it. */
    fun prepared(k: String) { if (k == key && wantsNext && mine.race.isEmpty()) mine = mine.copy(ready = k) }
    /** The race [id], the game's [n]th, has begun. (The number comes with the start: the others may have said already that they are one further.) */
    fun begin(id: String, n: Int) { mine = mine.copy(round = n + 1, pick = -1, pickRound = -1, ready = "", race = id); wantsNext = false }
    fun end() { mine = mine.copy(race = "") }
    /** Alone for a good while: whoever comes next begins anew, and it is his turn to choose. (Whoever says nothing for [SILENT_MS] is not here.) */
    fun tick(now: Long) {
        others.keys.retainAll { now - (heardAt[it] ?: 0L) < SILENT_MS }
        if (!mine.play || players.size > 1) { aloneSince = -1; if (mine.ready.isNotEmpty() && mine.ready != key) mine = mine.copy(ready = ""); return }
        if (aloneSince < 0) aloneSince = now
        if (mine.ready.isNotEmpty()) mine = mine.copy(ready = "")
        if (now - aloneSince > ALONE_MS && (mine.round > 0 || mine.pick >= 0)) { mine = mine.copy(round = 0, pick = -1, pickRound = -1); wantsNext = true }
    }
    companion object { const val ALONE_MS = 20_000L; const val SILENT_MS = 15_000L }
}

// ───────── a time to beat ─────────

/** A time trial sent to one friend: beat it. The run itself comes as a [Blob] with the same id. */
data class Dare(val id: String, val to: String, val from: String, val name: String, val colour: Int, val track: Int, val diff: Int, val ms: Int)
fun encodeDare(d: Dare) = encodeKv(mapOf("id" to d.id, "to" to d.to, "from" to d.from, "name" to d.name, "col" to "${d.colour}", "track" to "${d.track}", "diff" to "${d.diff}", "ms" to "${d.ms}"))
fun parseDare(s: String): Dare? {
    val m = decodeKv(s) ?: return null
    return Dare(m["id"]?.takeIf { validCode(it) } ?: return null, m["to"]?.takeIf { validCode(it, 12) } ?: return null, m["from"]?.takeIf { validCode(it, 12) } ?: return null, cleanName(m["name"] ?: ""), cleanColour(m["col"]).coerceIn(0, ORB_COLOURS - 1),
        m["track"]?.toIntOrNull()?.takeIf { it in 0..99 } ?: return null, m["diff"]?.toIntOrNull()?.takeIf { it in 0..2 } ?: return null, m["ms"]?.toIntOrNull()?.takeIf { it in 1000..900_000 } ?: return null)
}
/** What the friend made of it: the time, and whether that beats it. */
data class DareResult(val id: String, val to: String, val name: String, val ms: Int, val won: Boolean)
fun encodeResult(r: DareResult) = encodeKv(mapOf("id" to r.id, "to" to r.to, "name" to r.name, "ms" to "${r.ms}", "won" to (if (r.won) "1" else "0")))
fun parseResult(s: String): DareResult? { val m = decodeKv(s) ?: return null; return DareResult(m["id"]?.takeIf { validCode(it) } ?: return null, m["to"]?.takeIf { validCode(it, 12) } ?: return null, cleanName(m["name"] ?: ""), m["ms"]?.toIntOrNull()?.takeIf { it in 1000..900_000 } ?: return null, m["won"] == "1") }
