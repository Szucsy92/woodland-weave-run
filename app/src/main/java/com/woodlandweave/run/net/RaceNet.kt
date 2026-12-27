/*
 * Woodland Weave Run - net/RaceNet.kt
 * The multiplayer (rooms since 6.0.0): what goes on in the rooms of this phone, over the phone-to-phone link (Transport.kt, after OurPlace), in the words of Protocol.kt and Rooms.kt.
 *
 *  - While the game is open the phone is in all of its saved rooms: it sees who else is there. At every connection each side greets the other (name, colour, the mark of the picture); what has changed
 *    since the last time is taken over, a new picture is fetched.
 *  - [play]: into a room's game. Until the others are there the course is open to drive about on; then the course is chosen (RoomPlay: the other one first, then in turn), every phone builds it and says it
 *    is ready, and the one who began gives the start: the moment of the go in his clock, which every phone turns into its own. The countdown ends on all of them together.
 *  - In the race each phone sends its orb's whole state with every picture it draws (66 bytes, the unreliable channel, on a thread of its own); the others' states go straight into a RemoteTrack each, which
 *    the game reads in every frame. The round trip is measured all the while. The finish goes reliably as well.
 *  - A time trial's run can be sent to one friend to be beaten ([dare]); it waits here until his phone is there, and so does the answer.
 *
 * Everything runs on the main thread but [RoomListener.onFast] (the network's). The game's thread calls [sendState], reads [tracks], [session], [pendingStart] and [playing], and calls [startConsumed],
 * [finished], [raceOver], [leavePlay], [dareDone] (posted).
 */
package com.woodlandweave.run.net

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.woodlandweave.run.sim.Ghost
import com.woodlandweave.run.sim.PodSample
import com.woodlandweave.run.sim.RACE_COUNTDOWN
import com.woodlandweave.run.sim.RACE_TOUR_SHORT
import com.woodlandweave.run.sim.RemoteTrack
import com.woodlandweave.run.world.CourseCatalog
import com.woodlandweave.run.world.CourseWorlds
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/** What is kept: who you are, the rooms, the times sent and got (SharedPreferences). */
class NetStore(context: Context) {
    private val p = context.getSharedPreferences("net", Context.MODE_PRIVATE)
    fun profile(): Profile {
        val dev = p.getString("dev", null)?.takeIf { validCode(it, 12) } ?: newCode(12).also { p.edit().putString("dev", it).apply() }
        return Profile(dev, cleanName(p.getString("name", "") ?: ""), 0, cleanMark(p.getString("picture", "")))
    }
    fun setName(n: String) = p.edit().putString("name", cleanName(n)).apply()
    fun setPicture(mark: String) = p.edit().putString("picture", mark).apply()
    /** The rooms. Friends from before there were rooms each become a room of two, with the same code on both phones. */
    fun rooms(): List<SavedRoom> {
        val l = readRooms(p.getString("rooms", "") ?: "").toMutableList(); val old = p.getString("friends", null) ?: return l; val mine = p.getString("code", null)
        if (mine != null && validCode(mine)) for (line in old.lines()) { val t = line.split('\t'); if (t.size == 2 && validCode(t[0])) { val c = friendRoom(mine, t[0]); if (l.none { it.code == c }) l += SavedRoom(c, cleanRoom(t[1]), false, System.currentTimeMillis()) } }
        p.edit().remove("friends").putString("rooms", writeRooms(l)).apply(); return l
    }
    fun saveRooms(l: List<SavedRoom>) = p.edit().putString("rooms", writeRooms(l)).apply()
    fun lines(key: String): List<String> = (p.getString(key, "") ?: "").lines().filter { it.isNotEmpty() }
    fun saveLines(key: String, l: List<String>) = p.edit().putString(key, l.joinToString("\n")).apply()
}

/** Someone in a room as the screen shows them. */
data class MemberUi(val dev: String, val name: String, val colour: Int, val picture: String, val online: Boolean, val playing: Boolean, val direct: Boolean = false)
data class RoomUi(val code: String, val name: String, val mine: Boolean, val members: List<MemberUi>)
/** A time to beat that a friend has sent; [bestMs]: what was made of it so far (0: not tried). */
data class DareUi(val dare: Dare, val bestMs: Int, val here: Boolean) { val won get() = bestMs in 1 until dare.ms }
/** One that was sent; [got]: his phone has it; [answerMs]: his best (0 none yet). */
data class SentUi(val dare: Dare, val toName: String, val got: Boolean, val answerMs: Int)

/** The game in a room: who plays, whose turn it is, what has been chosen, whom we wait for. */
data class PlayUi(
    val code: String, val room: String, val players: List<MemberUi>, val chooser: String? = null, val myTurn: Boolean = false, val track: Int = -1, val difficulty: Int = 1,
    /** After a race: the next one is wanted (else it is asked for). */
    val wantsNext: Boolean = true, val waitFor: List<String> = emptyList(), val racing: Boolean = false, val inRace: Boolean = false, val startsAtMs: Long? = null, val round: Int = 0,
)

data class NetUi(val name: String = "", val picture: String = "", val rooms: List<RoomUi> = emptyList(), val play: PlayUi? = null, val dares: List<DareUi> = emptyList(), val sent: List<SentUi> = emptyList(), val message: String? = null)

/** A race with friends: its id, the rules, the grid, the go in our clock. */
class Session(val id: String, val rules: RaceRules, val entries: List<Entry>, val goAtLocalMs: Long) {
    /** Who left it, and who is over the line (ms), by device. */
    val gone: MutableSet<String> = ConcurrentHashMap.newKeySet(); val done = ConcurrentHashMap<String, Int>()
}

class RaceNet(context: Context, private val relays: List<String>, private val turn: TurnConfig?) {
    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val work = Executors.newSingleThreadExecutor { Thread(it, "wwr-net").apply { isDaemon = true } }
    private val store = NetStore(app)
    val pictures = Pictures(app)
    private val runs = File(app.filesDir, "dares").apply { mkdirs() }
    @Volatile var me: Profile = store.profile(); private set
    /** The colour of my orb (the setting): it goes out in the greeting. */
    @Volatile var myColour = com.woodlandweave.run.ui.OrbChoice.DEFAULT
        set(v) { if (field != v) { field = v; main.post { greetAll() } } }

    /** One room we are in. */
    private inner class Live(var saved: SavedRoom) { lateinit var room: PeerRoom; val play = RoomPlay(me.dev); val clocks = HashMap<String, ClockSync>(); val online = HashSet<String>(); var said = 0L; var saidWhat: Seat? = null; var asked = 0L }
    private var rooms = store.rooms()
    private val live = LinkedHashMap<String, Live>()
    private var at: Live? = null                                  // the room we play in
    private var transport: WebRtcTransport? = null
    private var started = false
    private val blobs = BlobIn()

    private val _ui = MutableStateFlow(NetUi(me.name, me.picture))
    val ui: StateFlow<NetUi> = _ui
    val hasRooms get() = rooms.isNotEmpty()

    // the race, as the game's thread sees it
    @Volatile var session: Session? = null; private set
    val tracks = ConcurrentHashMap<String, RemoteTrack>()
    @Volatile var pendingStart: Session? = null; private set
    /** We are in a room's game (waiting, choosing, racing). */
    @Volatile var playing = false; private set
    @Volatile private var racers: List<String> = emptyList(); @Volatile private var line: PeerRoom? = null
    private var seq = 0

    // ───────── on / off ─────────
    /** The game is open: into every room. */
    fun start() {
        main.removeCallbacks(stopLater); if (started) return
        started = true
        val t = transport ?: runCatching { WebRtcTransport(app, relays, turn) }.getOrNull()?.also { transport = it }
        if (t == null) { note("Multiplayer is not available on this phone"); return }
        for (r in rooms) join(r)
        main.removeCallbacks(beat); main.post(beat); publish()
    }
    /** The game is not in front any more. Not at once out of the rooms: the code is just being sent to someone, and the game he comes to has to be there. A race goes on: the others race too. */
    fun stop() { main.removeCallbacks(stopLater); main.postDelayed(stopLater, AWAY_MS) }
    private val stopLater = object : Runnable { override fun run() { if (session != null && !finishedMine) main.postDelayed(this, 20_000) else doStop() } }
    private fun doStop() { if (!started) return; started = false; main.removeCallbacks(beat); for (l in live.values) { l.play.stand(); sayDirect(l); l.room.leave() }; live.clear(); at = null; playing = false; session = null; pendingStart = null; publish() }
    fun shutdown() { main.removeCallbacksAndMessages(null); doStop() }

    private fun join(r: SavedRoom) {
        val t = transport ?: return; if (live.containsKey(r.code)) return
        val l = Live(r); live[r.code] = l; l.room = t.join(roomToken(r.code), me.dev, ears(l))
    }

    // ───────── the rooms ─────────
    /** A new room; its code is the secret to share. */
    fun createRoom(name: String): String { val r = SavedRoom(newCode(), cleanRoom(name).ifEmpty { "${me.name}'s room" }.take(24), true, System.currentTimeMillis()); keep(r); return r.code }
    /** Into the room whose link or code is in [text]; null when there is none in it. */
    fun joinRoom(text: String): String? {
        val (code, name) = readRoom(text) ?: return null; if (rooms.none { it.code == code }) { keep(SavedRoom(code, name.ifEmpty { "Room ${code.take(5).uppercase()}" }, false, System.currentTimeMillis())); note("You are in") }; return code
    }
    private fun keep(r: SavedRoom) { rooms = rooms + r; store.saveRooms(rooms); if (started) join(r) else start(); publish() }
    fun renameRoom(code: String, name: String) { val n = cleanRoom(name); if (n.isNotEmpty()) change(code) { it.copy(name = n) } }
    /** Out of the room for good (on this phone: the others keep it). */
    fun deleteRoom(code: String) { if (at?.saved?.code == code) leavePlayNow(); rooms = rooms.filter { it.code != code }; store.saveRooms(rooms); live.remove(code)?.room?.leave(); publish() }
    private fun change(code: String, f: (SavedRoom) -> SavedRoom) { rooms = rooms.map { if (it.code == code) f(it) else it }; live[code]?.let { l -> rooms.firstOrNull { it.code == code }?.let { l.saved = it } }; store.saveRooms(rooms); publish() }
    fun shareText(code: String) = rooms.firstOrNull { it.code == code }?.let { shareRoom(it) } ?: ""

    // ───────── who you are ─────────
    fun setName(n: String) { if (cleanName(n) == me.name) return; store.setName(n); me = store.profile(); publish(); main.removeCallbacks(greetLater); main.postDelayed(greetLater, 900) }
    fun setPicture(uri: Uri) { work.execute { val m = pictures.make(uri); main.post { if (m.isEmpty()) note("That picture cannot be read") else { store.setPicture(m); me = store.profile(); greetAll(); publish() } } } }
    fun clearPicture() { store.setPicture(""); me = store.profile(); greetAll(); publish() }
    private val greetLater = Runnable { greetAll() }
    private fun hello() = encodeHello(Hello(me.dev, me.name, myColour, me.picture))
    private fun greetAll() { for (l in live.values) if (l.online.isNotEmpty()) l.room.send("hello", hello()) }

    // ───────── what is heard in a room ─────────
    private fun ears(l: Live) = object : RoomListener {
        override fun onPeerJoin(peerId: String) { if (!validCode(peerId, 12)) return; l.online += peerId; l.room.send("hello", hello(), listOf(peerId)); if (l === at) say(l); publish() }
        override fun onPeerLeave(peerId: String) { l.online -= peerId; l.clocks.remove(peerId); if (session == null) l.play.left(peerId); publish() }
        override fun onMessage(action: String, data: String, peerId: String) {
            when (action) {
                "hello" -> parseHello(data)?.takeIf { it.dev == peerId }?.let { h ->
                    val m = meet(l.saved, h, System.currentTimeMillis()) { it.isEmpty() || pictures.has(it) }
                    if (m.askPicture) l.room.send("pic?", h.picture, listOf(peerId))
                    rooms = rooms.map { if (it.code == l.saved.code) m.room else it }; l.saved = m.room; store.saveRooms(rooms)
                    l.online += peerId; deliver(peerId); publish()
                }
                "pic?" -> if (data == me.picture) sendPieces(l, "pic", data, peerId) { pictures.bytes(data) }
                "blob" -> parseBlob(data)?.let { b -> blobs.add(peerId, b)?.let { whole -> if (b.kind == "pic") work.execute { if (pictures.take(b.id, whole)) main.post { publish() } } else gotRun(b.id, whole, l, peerId) } }
                "seat" -> parseSeat(data)?.takeIf { it.dev == peerId }?.let { s -> l.play.heard(s, System.currentTimeMillis()); left(s); step(l); publish() }
                "start" -> parseStart(data)?.let { st -> val host = l.play.starter?.dev; if (l === at && (host == null || host == peerId)) begin(l, st, st.goAtHostMs - (l.clocks[peerId]?.offset ?: 0L)) }
                "fin" -> { val m = decodeKv(data) ?: return; val s = session ?: return; val ms = m["ms"]?.toIntOrNull() ?: return; if (m["id"] == s.id && ms in 1000..3_600_000) s.done[peerId] = ms }
                "ping" -> parsePing(data)?.let { t0 -> l.room.send("pong", encodePong(t0, System.currentTimeMillis()), listOf(peerId)) }
                "pong" -> parsePong(data)?.let { (t0, t1) -> l.clocks.getOrPut(peerId) { ClockSync() }.add(t0, t1, System.currentTimeMillis()) }
                "dare" -> parseDare(data)?.takeIf { it.from == peerId && it.to == me.dev && it.track < CourseCatalog.count }?.let { gotDare(it, l, peerId) }
                "dare!" -> parseResult(data)?.takeIf { it.to == me.dev }?.let { gotResult(it, l, peerId) }
                "got" -> delivered(data, peerId)
            }
        }
        override fun onFast(bytes: ByteArray, peerId: String) {   // (the network's thread)
            val now = System.nanoTime() / 1e9
            when (bytes.firstOrNull()) {
                FAST_STATE -> { if (session == null || peerId !in racers) return; val p = decodeState(bytes)?.first ?: return; val t = tracks.getOrPut(peerId) { RemoteTrack() }; synchronized(t) { t.push(p, now) } }
                FAST_PING -> fastPong(bytes, SystemClock.elapsedRealtime())?.let { l.room.sendFast(it, listOf(peerId), relay = false) }
                FAST_PONG -> readPong(bytes)?.let { (t0, _) -> val trip = (SystemClock.elapsedRealtime() - t0) / 1000.0; if (trip in 0.0..3.0) tracks[peerId]?.let { t -> t.oneWay = if (t.oneWay <= 0) trip / 2 else minOf(trip / 2, t.oneWay + .002) } }
            }
        }
    }
    private fun sendPieces(l: Live, kind: String, id: String, to: String, bytes: () -> ByteArray?) = work.execute {
        val p = cutBlob(kind, id, bytes() ?: return@execute)
        main.post { val gap = if (to in l.room.direct) 25L else 500L; for ((i, x) in p.withIndex()) main.postDelayed({ l.room.send("blob", x, listOf(to)) }, i * gap) }
    }

    // ───────── playing in a room ─────────
    /** Into the game of room [code]. */
    fun play(code: String) { start(); val l = live[code] ?: return; if (at === l) return; leavePlayNow(); at = l; playing = true; l.play.sit(System.currentTimeMillis()); say(l); publish() }
    fun choose(track: Int, difficulty: Int) { val l = at ?: return; if (l.play.choose(track, difficulty)) { step(l); say(l); publish() } }
    fun next() { val l = at ?: return; l.play.next(); step(l); say(l); publish() }
    private fun leavePlayNow() { val l = at ?: return; l.play.stand(); sayDirect(l); for (d in longArrayOf(600, 2_000)) main.postDelayed({ if (at !== l) sayDirect(l) }, d); at = null; playing = false; session = null; pendingStart = null; racers = emptyList(); tracks.clear() }
    /** Out of the game (the room stays). */
    fun leavePlay() { playing = false; main.post { leavePlayNow(); publish() } }

    private fun sayDirect(l: Live) { l.saidWhat = l.play.mine; l.said = SystemClock.elapsedRealtime(); l.room.send("seat", encodeSeat(l.play.mine)) }
    private fun say(l: Live) { if (l.saidWhat != l.play.mine || SystemClock.elapsedRealtime() - l.said >= SAY_MS) sayDirect(l) }

    private var building = ""
    /** What is to be done where the room stands now: build the course that was chosen, say that we are ready, give the start. */
    private fun step(l: Live) {
        if (l !== at) return; val p = l.play; val key = p.key
        if (key.isNotEmpty() && p.wantsNext && p.mine.race.isEmpty() && p.mine.ready != key && building != key) {
            val host = p.starter?.dev; val clock = host == me.dev || (l.clocks[host]?.count ?: 0) >= 3
            if (clock) { building = key; val k = p.picked!!.pick; work.execute { runCatching { CourseWorlds.get(CourseCatalog.norm(k)) }; main.post { building = ""; if (l === at) { p.prepared(key); say(l); step(l); publish() } } } }
        }
        if (p.go) {
            val c = p.picked!!; val id = newCode(); val track = CourseCatalog.norm(c.pick); val order = p.players
            val entries = uniqueColours(order.take(8).mapIndexed { k, s -> val m = member(l, s.dev); Entry(s.dev, m.name, k, m.colour) })
            val soon = if (order.all { it.dev == me.dev || it.dev in l.room.direct }) START_SOON_MS else START_RELAY_MS
            val st = Start(id, System.currentTimeMillis() + ((1.15 + RACE_TOUR_SHORT + RACE_COUNTDOWN) * 1000).toLong() + soon, entries, RaceRules(CourseCatalog.specs[track].laps, c.diff, 1, track), p.round); val msg = encodeStart(st)
            for (d in longArrayOf(0, 250, 800)) main.postDelayed({ if (l === at) l.room.send("start", msg) }, d)
            begin(l, st, st.goAtHostMs)
        }
    }
    private fun member(l: Live, dev: String): Member = if (dev == me.dev) Member(dev, me.name, myColour, me.picture) else l.saved.members.firstOrNull { it.dev == dev } ?: Member(dev, "Racer")

    private var lastRace = ""; @Volatile private var finishedMine = false
    private fun begin(l: Live, st: Start, goAt: Long) {
        if (st.id == lastRace || st.entries.none { it.dev == me.dev }) return
        lastRace = st.id; l.play.begin(st.id, st.round); tracks.clear(); finishedMine = false; val s = Session(st.id, st.rules, st.entries, goAt)
        racers = st.entries.map { it.dev }.filter { it != me.dev }; for (d in racers) tracks[d] = RemoteTrack().also { t -> l.clocks[d]?.rtt?.let { if (it > 0) t.oneWay = it / 2000.0 } }
        line = l.room; seq = 0; session = s; pendingStart = s; say(l); publish()
    }
    /** Whoever was in the race with us and is not any more has left it (or is over the line: then his finish says so). */
    private fun left(s: Seat) { val r = session ?: return; if (s.dev in racers && s.race != r.id && System.currentTimeMillis() > r.goAtLocalMs) main.postDelayed({ if (r.done[s.dev] == null) r.gone += s.dev }, 1_500) }

    /** The game has begun the race. */
    fun startConsumed() { pendingStart = null; main.post { publish() } }
    /** Our orb's state: with every picture, from the game's thread. */
    fun sendState(p: PodSample) { val l = line ?: return; if (session != null) l.sendFast(encodeState(p, ++seq), racers) }
    /** We are over the line. */
    fun finished(ms: Int) { finishedMine = true; val s = session ?: return; main.post { val l = at ?: return@post; for (d in longArrayOf(0, 700, 2_000)) main.postDelayed({ l.room.send("fin", encodeKv(mapOf("id" to s.id, "ms" to "$ms"))) }, d) } }
    /** Our race is over and its result is on show; the room's game goes on. */
    fun raceOver() { finishedMine = true; main.post { val l = at ?: return@post; l.play.end(); say(l); publish() } }

    /** Twice a second: the seats, the clocks, the round trips, who is there. */
    private val beat = object : Runnable {
        private var n = 0
        override fun run() {
            if (!started) return
            n++; val now = System.currentTimeMillis()
            for (l in live.values) l.play.tick(now)
            at?.let { l ->
                step(l); say(l)
                for (d in l.online) { val c = l.clocks[d]?.count ?: 0; if (c < 8 || n % 10 == 0) l.room.send("ping", encodePing(now), listOf(d)) }
                if (session != null) l.room.sendFast(fastPing(SystemClock.elapsedRealtime()), racers, relay = false)
            }
            if (n % 40 == 0) for (l in live.values) for (d in l.online) deliver(d)
            if (n % 2 == 0) publish()
            main.postDelayed(this, 500)
        }
    }

    // ───────── times to beat ─────────
    // out: what waits to be delivered or answered; in: what we have been sent
    private class Out(val dare: Dare, val toName: String, var got: Boolean, var answerMs: Int)
    private class Got(val dare: Dare, var bestMs: Int, var told: Boolean)
    private val out: MutableList<Out> = store.lines("dares.out").mapNotNull { x -> val t = x.split('\t'); if (t.size != 4) null else parseDare(t[0])?.let { Out(it, cleanName(t[1]), t[2] == "1", t[3].toIntOrNull() ?: 0) } }.toMutableList()
    private val got: MutableList<Got> = store.lines("dares.in").mapNotNull { x -> val t = x.split('\t'); if (t.size != 3) null else parseDare(t[0])?.let { Got(it, t[1].toIntOrNull() ?: 0, t[2] == "1") } }.toMutableList()
    private fun saveDares() {
        while (out.size > 30) File(runs, out.removeAt(0).dare.id).delete(); while (got.size > 30) File(runs, got.removeAt(0).dare.id).delete()
        store.saveLines("dares.out", out.map { "${encodeDare(it.dare)}\t${it.toName}\t${if (it.got) 1 else 0}\t${it.answerMs}" }); store.saveLines("dares.in", got.map { "${encodeDare(it.dare)}\t${it.bestMs}\t${if (it.told) 1 else 0}" }); publish()
    }
    private fun runOf(id: String): ByteArray? = runCatching { File(runs, id).takeIf { it.isFile }?.readBytes() }.getOrNull()
    /** The run to be beaten of a dare that came. */
    fun ghostOf(id: String): Ghost? = runOf(id)?.let { Ghost.unpack(it, CourseCatalog.count) }

    /** "Beat that": the run [g] to [dev], now or when his phone is there. */
    fun dare(g: Ghost, dev: String, name: String) {
        val d = Dare(newCode(), dev, me.dev, me.name, myColour, g.track, g.difficulty, g.timeMs); runCatching { File(runs, d.id).writeBytes(g.pack()) }
        out += Out(d, name, false, 0); saveDares(); deliver(dev); note(if (live.values.any { dev in it.online }) "Sent to $name" else "$name gets it as soon as both games are open")
    }
    /** What was made of dare [id] ([ms]): kept if it is better than before, and told to whoever sent it. */
    fun dareDone(id: String, ms: Int) { main.post { val q = got.firstOrNull { it.dare.id == id } ?: return@post; if (q.bestMs == 0 || ms < q.bestMs) { q.bestMs = ms; q.told = false; saveDares(); deliver(q.dare.from) } } }
    fun dropDare(id: String) { out.removeAll { it.dare.id == id }; got.removeAll { it.dare.id == id }; File(runs, id).delete(); saveDares() }

    private var deliveredAt = HashMap<String, Long>()
    private fun deliver(dev: String) {
        val l = live.values.firstOrNull { dev in it.room.direct } ?: live.values.firstOrNull { dev in it.online } ?: return; val now = SystemClock.elapsedRealtime()
        for (o in out) if (!o.got && o.dare.to == dev && now - (deliveredAt[o.dare.id] ?: -99_999L) > 15_000) { deliveredAt[o.dare.id] = now; l.room.send("dare", encodeDare(o.dare), listOf(dev)); sendPieces(l, "run", o.dare.id, dev) { runOf(o.dare.id) } }
        for (g in got) if (!g.told && g.bestMs > 0 && g.dare.from == dev) l.room.send("dare!", encodeResult(DareResult(g.dare.id, dev, me.name, g.bestMs, g.bestMs < g.dare.ms)), listOf(dev))
    }
    private fun gotDare(d: Dare, l: Live, from: String) { if (got.none { it.dare.id == d.id }) { got += Got(d, 0, true); saveDares() }; if (runOf(d.id) != null) l.room.send("got", d.id, listOf(from)) }
    private fun gotRun(id: String, b: ByteArray, l: Live, from: String) {
        val q = got.firstOrNull { it.dare.id == id && it.dare.from == from } ?: return; if (runOf(id) != null) { l.room.send("got", id, listOf(from)); return }
        val g = Ghost.unpack(b, CourseCatalog.count) ?: return; if (g.track != q.dare.track || g.timeMs != q.dare.ms) return
        runCatching { File(runs, id).writeBytes(b) }; l.room.send("got", id, listOf(from)); note("${q.dare.name} has sent you a time to beat"); publish()
    }
    private fun gotResult(r: DareResult, l: Live, from: String) { l.room.send("got", "r${r.id}", listOf(from)); val o = out.firstOrNull { it.dare.id == r.id && it.dare.to == from } ?: return; if (o.answerMs == r.ms) return; o.answerMs = r.ms; o.got = true; note(if (r.won) "${o.toName} has beaten your time" else "${o.toName} has not beaten your time yet"); saveDares() }
    private fun delivered(what: String, from: String) { if (what.startsWith("r") && what.length == 21) got.firstOrNull { it.dare.id == what.drop(1) && it.dare.from == from }?.let { it.told = true } else out.firstOrNull { it.dare.id == what && it.dare.to == from }?.let { it.got = true }; saveDares() }

    // ───────── the screen ─────────
    private var lastNote: String? = null
    private fun note(m: String) { lastNote = m; publish(); main.postDelayed({ if (lastNote == m) { lastNote = null; publish() } }, 4_500) }
    fun say(m: String) { main.post { note(m) } }

    private fun publish() {
        fun ui(l: Live?, m: Member) = MemberUi(m.dev, m.name, m.colour, m.picture, m.dev == me.dev || l != null && m.dev in l.online, l?.play?.players?.any { it.dev == m.dev } == true, l != null && m.dev in l.room.direct)
        val p = at?.let { l ->
            val q = l.play; val key = q.key; val s = session
            PlayUi(l.saved.code, l.saved.name, q.players.map { ui(l, member(l, it.dev)) }, q.chooser?.let { if (it.dev == me.dev) me.name else member(l, it.dev).name }, q.myTurn, q.picked?.pick ?: -1, q.picked?.diff ?: 1, q.wantsNext,
                if (key.isEmpty()) emptyList() else q.players.filter { it.dev != me.dev && it.ready != key }.map { member(l, it.dev).name }, q.players.any { it.dev != me.dev && it.race.isNotEmpty() }, q.mine.race.isNotEmpty(), if (pendingStart != null) s?.goAtLocalMs else null, q.round)
        }
        _ui.value = NetUi(me.name, me.picture, rooms.map { r -> val l = live[r.code]; RoomUi(r.code, r.name, r.mine, r.members.map { ui(l, it) }.sortedByDescending { it.online }) }, p,
            got.reversed().map { DareUi(it.dare, it.bestMs, File(runs, it.dare.id).isFile) }, out.reversed().map { SentUi(it.dare, it.toName, it.got, it.answerMs) }, lastNote)
    }

    companion object {
        /** So long the rooms stay open when the game is not in front (ms). */
        const val AWAY_MS = 90_000L
        /** A seat is said again at least so often. */
        const val SAY_MS = 1_500L
        /** So long after the start is given the course's flight begins on every phone: over direct links, and over the relays. */
        const val START_SOON_MS = 900L; const val START_RELAY_MS = 3_500L
    }
}
