/*
 * Woodland Weave Run - ui/RoomsUi.kt
 * The multiplayer's screens (rooms, 6.0.0), the time trials' log, and the few buttons over a race that is seen again:
 *  - [MultiContent]: who you are (picture, name), your rooms and who is in them, a new room, into a room by its code, and the times friends have sent to be beaten;
 *  - [RoomStrip]: in a room's game, while one drives about: whom we wait for, whose turn it is to choose, what was chosen; [PickContent]: the courses; [RoomResult]: after a race with friends;
 *  - [TimesContent]: every time trial, to be watched, raced against, sent or thrown away; [TrialResult]: how one ended; [FilmRow], [ReplayOverlay]: the race again.
 */
package com.woodlandweave.run.ui

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.woodlandweave.run.GameEngine
import com.woodlandweave.run.RaceHud
import com.woodlandweave.run.ReplayUi
import com.woodlandweave.run.TrialUi
import com.woodlandweave.run.UiState
import com.woodlandweave.run.data.Trials
import com.woodlandweave.run.net.MemberUi
import com.woodlandweave.run.net.NetUi
import com.woodlandweave.run.net.PlayUi
import com.woodlandweave.run.net.RaceNet
import com.woodlandweave.run.net.RoomUi
import com.woodlandweave.run.net.showCode
import com.woodlandweave.run.sim.CoursePick
import com.woodlandweave.run.sim.Difficulty
import com.woodlandweave.run.sim.raceClock
import com.woodlandweave.run.world.CourseCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Here = Color(0xFF7DFF6A); private val Lemon = Color(0xFFEAFF40); private val Card = Color(0xD90E1420); private val Round = RoundedCornerShape(10.dp)
private val Levels = listOf("Easy", "Normal", "Hard")
private fun courseName(t: Int) = CourseCatalog.specs[CourseCatalog.norm(t)].name
private fun clock(ms: Int) = raceClock(ms / 1000.0)
/** "0.42 s faster" / "slower". */
private fun gap(ms: Int, than: Int) = "%.2f s %s".format(java.util.Locale.ENGLISH, kotlin.math.abs(ms - than) / 1000.0, if (ms < than) "faster" else "slower")

/** A player's picture, round, in a ring of the orb's colour; without one the first letter of the name. A green dot: here now. */
@Composable
private fun Face(name: String, colour: Int, mark: String, size: Dp, net: RaceNet?, here: Boolean? = null, onClick: (() -> Unit)? = null) {
    val picture by produceState<ImageBitmap?>(null, mark) { value = withContext(Dispatchers.IO) { net?.pictures?.file(mark)?.let { f -> runCatching { BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() } } }
    val shape = RoundedCornerShape(size / 2); val p = picture
    Box(Modifier.size(size).then(if (onClick != null) Modifier.clip(shape).clickable(onClick = onClick) else Modifier)) {
        Box(Modifier.fillMaxSize().clip(shape).background(podColour(colour).copy(alpha = .28f)).border(1.5.dp, podColour(colour), shape), contentAlignment = Alignment.Center) {
            if (p != null) Image(p, contentDescription = name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) else Text(name.take(1).uppercase(), color = TextC, fontSize = (size.value * .42f).sp, fontWeight = FontWeight.Medium)
        }
        if (here != null) Box(Modifier.align(Alignment.BottomEnd).size(size * .3f).clip(RoundedCornerShape(size * .15f)).background(Color(0xFF101A2C)).padding(1.5.dp).clip(RoundedCornerShape(size * .15f)).background(if (here) Here else Color(0xFF6B7280)))
    }
}

@Composable
private fun Small(text: String, colour: Color = Muted, modifier: Modifier = Modifier) = Text(text, color = colour, fontSize = 11.sp, modifier = modifier)

/** The head of a panel: back or close, and what it is. */
@Composable
private fun Head(title: String, onClose: () -> Unit, back: Boolean = false) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    if (back) IconBtn("←", onClose) else Spacer(Modifier.width(34.dp))
    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { Title(title) }
    if (back) Spacer(Modifier.width(34.dp)) else IconBtn("✕", onClose)
}

// ───────── the rooms ─────────

@Composable
internal fun MultiContent(n: NetUi, net: RaceNet, engine: GameEngine, pickPicture: () -> Unit, onClose: () -> Unit) {
    var page by remember { mutableStateOf("") }   // "" the rooms, "new", "join", or a room's code
    val room = n.rooms.firstOrNull { it.code == page }
    fun enter(code: String) { net.play(code); engine.startPractice(); onClose() }
    Column(Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        when {
            page == "new" -> NewRoom(net, { page = "" }) { page = it }
            page == "join" -> JoinRoom(net, { page = "" }) { page = it }
            room != null -> OneRoom(room, net, { page = "" }, ::enter)
            else -> {
                Head("multiplayer", onClose); Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Face(n.name, net.myColour, n.picture, 46.dp, net, onClick = pickPicture)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                var name by remember { mutableStateOf(n.name) }
                                Field(name, { name = it.take(20); net.setName(it) }, "Your name", Modifier.fillMaxWidth())
                                Row(Modifier.padding(top = 3.dp)) {
                                    Small(if (n.picture.isEmpty()) "Add a picture" else "Another picture", TextC, Modifier.clickable(onClick = pickPicture).padding(vertical = 4.dp))
                                    if (n.picture.isNotEmpty()) Small("Remove", modifier = Modifier.clickable { net.clearPicture() }.padding(start = 14.dp, top = 4.dp, bottom = 4.dp))
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("＋ New room", on = true) { page = "new" }; Pill("Join with a code", on = false) { page = "join" } }
                        n.message?.let { Small(it, Lemon, Modifier.padding(top = 8.dp)) }
                        if (n.dares.isNotEmpty() || n.sent.isNotEmpty()) Dares(n, net, engine, onClose)
                    }
                    Column(Modifier.weight(1.1f).heightIn(max = 236.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (n.rooms.isEmpty()) Small("No rooms yet. Make one and send its code to a friend, or join theirs. A room stays until you delete it.")
                        for (r in n.rooms) RoomRow(r, net, onOpen = { page = r.code }, onPlay = { enter(r.code) })
                    }
                }
            }
        }
    }
}

/** What there is to say about a room in a few words. */
private fun state(r: RoomUi): String {
    val at = r.members.filter { it.playing }; val here = r.members.filter { it.online }
    return when { at.isNotEmpty() -> at.joinToString { it.name } + (if (at.size == 1) " is waiting for you" else " are playing"); here.isNotEmpty() -> here.joinToString { it.name } + (if (here.size == 1) " is here" else " are here"); r.members.isEmpty() -> "Nobody has come yet"; else -> "Nobody is here now" }
}

@Composable
private fun RoomRow(r: RoomUi, net: RaceNet, onOpen: () -> Unit, onPlay: () -> Unit) {
    val busy = r.members.any { it.playing }
    Row(Modifier.fillMaxWidth().clip(Round).background(if (busy) Color(0x267DFF6A) else Lit).clickable(onClick = onOpen).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.name, color = TextC, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1); Small(state(r), if (busy) Here else Muted)
        }
        for (m in r.members.take(4)) { Face(m.name, m.colour, m.picture, 26.dp, net, m.online); Spacer(Modifier.width(4.dp)) }
        Pill(if (busy) "Join" else "Play", on = true, onClick = onPlay)
    }
}

@Composable
private fun NewRoom(net: RaceNet, onBack: () -> Unit, onMade: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    Head("new room", onBack, back = true); Spacer(Modifier.height(10.dp))
    Small("Give it a name. It stays, for you and for whoever comes in, until you each delete it."); Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) { Field(name, { name = it.take(24) }, "The room's name", Modifier.weight(1f)); Spacer(Modifier.width(8.dp)); Pill("Create", on = true) { onMade(net.createRoom(name)) } }
}

@Composable
private fun JoinRoom(net: RaceNet, onBack: () -> Unit, onIn: (String) -> Unit) {
    var text by remember { mutableStateOf("") }; var wrong by remember { mutableStateOf(false) }
    fun go(t: String) { val c = net.joinRoom(t); if (c != null) onIn(c) else wrong = true }
    val board = LocalContext.current.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
    Head("join a room", onBack, back = true); Spacer(Modifier.height(10.dp))
    Small("Paste the message or link you were sent, or type the room's code."); Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field(text, { text = it; wrong = false }, "ABCDE-FGHIJ-KMNPQ-RSTUV", Modifier.weight(1f)); Spacer(Modifier.width(8.dp))
        Pill("Paste", on = false) { board?.primaryClip?.getItemAt(0)?.text?.toString()?.let { text = it.take(400); go(it) } }; Spacer(Modifier.width(8.dp)); Pill("Join", on = true, enabled = text.isNotBlank()) { go(text) }
    }
    if (wrong) Small("There is no room's code in that.", Lemon, Modifier.padding(top = 6.dp))
}

@Composable
private fun OneRoom(r: RoomUi, net: RaceNet, onBack: () -> Unit, onPlay: (String) -> Unit) {
    val share = sharer(net, r.code); var name by remember(r.code) { mutableStateOf(r.name) }; var sure by remember(r.code) { mutableStateOf(false) }
    Head("room", onBack, back = true); Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f)) {
            Field(name, { name = it.take(24); net.renameRoom(r.code, it) }, "The room's name", Modifier.fillMaxWidth())
            Small("Its code", modifier = Modifier.padding(top = 8.dp)); Text(showCode(r.code), color = TextC, fontSize = 15.sp, letterSpacing = 1.sp, style = TextStyle(fontFeatureSettings = "tnum"))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Send the code", on = false, onClick = share); Pill(if (r.members.any { it.playing }) "Join the game" else "Play", on = true) { onPlay(r.code) } }
            Spacer(Modifier.height(8.dp))
            if (!sure) Small("Delete this room", modifier = Modifier.clickable { sure = true }.padding(vertical = 6.dp))
            else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { Small("Delete it from this phone?", TextC); Pill("Delete", on = false) { net.deleteRoom(r.code); onBack() }; Pill("Keep", on = false) { sure = false } }
        }
        Column(Modifier.weight(1f).heightIn(max = 200.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.members.isEmpty()) Small("Nobody has come yet: send the code.")
            for (m in r.members) MemberRow(m, net)
        }
    }
}

@Composable
private fun MemberRow(m: MemberUi, net: RaceNet?, note: String? = null, onClick: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().clip(Round).background(Lit).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Face(m.name, m.colour, m.picture, 30.dp, net, m.online)
    Text(m.name, color = TextC, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 10.dp)); Small(note ?: if (m.playing) "on the course" else if (m.online) (if (m.direct) "here" else "here, slow link") else "")
}

/** The system's share sheet with the room's link and code. */
@Composable
private fun sharer(net: RaceNet, code: String): () -> Unit {
    val context = LocalContext.current
    return { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, net.shareText(code)), "Send the room's code")) }
}

/** The times friends have sent, and what became of the ones sent to them. */
@Composable
private fun Dares(n: NetUi, net: RaceNet, engine: GameEngine, onClose: () -> Unit) {
    Column(Modifier.padding(top = 10.dp).heightIn(max = 112.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (d in n.dares) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${d.dare.name}: ${clock(d.dare.ms)}", color = TextC, fontSize = 12.sp, maxLines = 1)
                Small("${courseName(d.dare.track)}, ${Levels[d.dare.diff]}" + (if (d.bestMs == 0) "" else if (d.won) " · beaten, ${gap(d.bestMs, d.dare.ms)}" else " · you ${clock(d.bestMs)}"), if (d.won) Here else Muted)
            }
            Pill(if (!d.here) "coming…" else if (d.bestMs == 0) "Beat it" else "Again", on = d.here && !d.won, enabled = d.here) { net.ghostOf(d.dare.id)?.let { engine.startTrial(it, d.dare.id); onClose() } }
            IconBtn("✕") { net.dropDare(d.dare.id) }
        }
        for (o in n.sent) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("To ${o.toName}: ${clock(o.dare.ms)}", color = Muted, fontSize = 12.sp, maxLines = 1)
                Small("${courseName(o.dare.track)} · " + (if (o.answerMs > 0) (if (o.answerMs < o.dare.ms) "beaten: ${clock(o.answerMs)}" else "stands (${clock(o.answerMs)})") else if (o.got) "arrived" else "on its way"), if (o.answerMs in 1 until o.dare.ms) Lemon else Muted)
            }
            IconBtn("✕") { net.dropDare(o.dare.id) }
        }
    }
}

// ───────── a room's game ─────────

/** Over the course while one drives about: whom we wait for, whose turn it is, what comes. */
@Composable
internal fun RoomStrip(p: PlayUi, net: RaceNet, onPick: () -> Unit) {
    val share = sharer(net, p.code); val at = p.startsAtMs; var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(at) { while (at != null) { now = System.currentTimeMillis(); delay(200) } }
    Box(Modifier.fillMaxSize().safeDrawingPadding().padding(top = 8.dp), contentAlignment = Alignment.TopCenter) {
        Row(Modifier.clip(Round).background(Card).border(1.dp, Edge, Round).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (m in p.players.take(5)) Face(m.name, m.colour, m.picture, 28.dp, net, m.online)
            Column(Modifier.widthIn(max = 300.dp)) {
                val (a, b) = when {
                    at != null -> "The race is on" to "${courseName(p.track.coerceAtLeast(0))} in ${((at - now) / 1000).coerceAtLeast(0)}"
                    p.players.size < 2 -> "Waiting in \"${p.room}\"" to "Drive about meanwhile, nothing counts here"
                    p.racing -> "The others are still racing" to "Drive about meanwhile"
                    p.track >= 0 -> "${courseName(p.track)}, ${Levels[p.difficulty]}" to (if (p.waitFor.isEmpty()) "Getting ready…" else "Waiting for ${p.waitFor.joinToString()}")
                    p.myTurn -> "Your turn" to "Choose the course for the next race"
                    else -> "${p.chooser} chooses the course" to "Drive about meanwhile"
                }
                Text(a, color = TextC, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1); Small(b)
            }
            if (at == null && p.players.size < 2) Pill("Send the code", on = true, onClick = share)
            if (at == null && p.myTurn && p.track < 0) Pill("Choose", on = true, onClick = onPick)
        }
    }
}

/** My turn: the courses and how hard. */
@Composable
internal fun PickContent(net: RaceNet, difficulty: Difficulty, onCourse: (Int) -> Unit, onClose: () -> Unit) {
    var level by remember { mutableStateOf(difficulty) }
    Column(Modifier.widthIn(max = 420.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Head("your choice", onClose); Spacer(Modifier.height(6.dp)); CourseCarousel(Modifier.fillMaxWidth(), onCourse)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { Seg(listOf(Difficulty.EASY to "Easy", Difficulty.NORMAL to "Normal", Difficulty.HARD to "Hard"), level, { level = it }, fill = true) }
            Spacer(Modifier.width(10.dp)); Pill("Race here", on = true) { net.choose(CourseCatalog.norm(CoursePick.index), level.ordinal); onClose() }
        }
    }
}

/** After a race with friends: the places, the race again, and on to the next. */
@Composable
internal fun RoomResult(ui: UiState, n: NetUi, net: RaceNet?, engine: GameEngine, onPick: () -> Unit) {
    val p = n.play; val r = ui.race; val over = r != null && r.finished
    Column(Modifier.widthIn(max = 380.dp).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (r == null || !over) { Title("one moment"); Small("The course is being built") }
        else { Title(r.board.firstOrNull { it.me }?.let { if (it.place == 1) "you win!" else "${it.place}. place" } ?: "race over"); Spacer(Modifier.height(8.dp)); ResultBoard(r.board); if (r.scenes > 0) FilmRow(r, engine) }
        if (over && p != null && net != null) {
            Small(when { p.players.size < 2 -> "The others have left the room's game"; p.track >= 0 -> "Next: ${courseName(p.track)}, ${Levels[p.difficulty]}"; p.myTurn -> "It is your turn to choose the next course"; else -> "${p.chooser} chooses the next course" }, modifier = Modifier.padding(vertical = 8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (p.myTurn && p.track < 0) Pill("Choose the course", on = true, onClick = onPick)
                Pill(if (p.wantsNext) "Drive about" else "Next race", on = !(p.myTurn && p.track < 0)) { net.next(); engine.startPractice() }
                Pill("Leave", on = false) { engine.exitToMenu() }
            }
        }
    }
}

// ───────── time trials ─────────

@Composable
internal fun TrialResult(t: TrialUi, onSend: () -> Unit) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(clock(t.timeMs), color = if (t.best) Lemon else TextC, fontSize = 28.sp, fontWeight = FontWeight.Light, style = TextStyle(fontFeatureSettings = "tnum"))
    val line = when {
        t.dare && t.timeMs < t.againstMs -> "${t.against} is beaten: ${gap(t.timeMs, t.againstMs)}"
        t.dare -> "${t.against} still stands: ${gap(t.timeMs, t.againstMs)}"
        t.beforeMs == 0 -> "Your first time here. It is kept."
        t.best -> "Your new best: ${gap(t.timeMs, t.beforeMs)}"
        else -> "${gap(t.timeMs, t.beforeMs)} than your best"
    }
    Small(line, if (t.best || t.dare && t.timeMs < t.againstMs) Here else Muted)
    Small("Send it to a friend to beat  ›", TextC, Modifier.clickable(onClick = onSend).padding(vertical = 6.dp))
}

/** The log: every time trial, the newest first. [sendRun]: the one that is to be sent: to whom? */
@Composable
internal fun TimesContent(engine: GameEngine, n: NetUi, net: RaceNet?, sendRun: Long?, onTimes: (Long?) -> Unit, onClose: () -> Unit) {
    var list by remember { mutableStateOf(engine.trials?.list() ?: emptyList()) }
    val send = sendRun?.let { at -> list.firstOrNull { it.at == at } }
    Column(Modifier.widthIn(max = 520.dp).fillMaxWidth()) {
        if (send != null && net != null) SendRun(send, n, net, engine, onClose)
        else TimesLog(list, engine, net != null, { engine.trials?.remove(it); list = engine.trials?.list() ?: emptyList() }, onTimes, onClose)
    }
}

@Composable
private fun SendRun(run: Trials.Entry, n: NetUi, net: RaceNet, engine: GameEngine, onClose: () -> Unit) {
    Head("beat this", onClose, back = true); Spacer(Modifier.height(6.dp))
    Small("${courseName(run.track)}, ${Levels[run.difficulty]}: ${clock(run.timeMs)}. Who shall try to beat it?"); Spacer(Modifier.height(8.dp))
    val people = n.rooms.flatMap { it.members }.sortedByDescending { it.online }.distinctBy { it.dev }
    if (people.isEmpty()) Small("Nobody yet: make a room under Multiplayer and send its code to a friend. Whoever has been in one of your rooms is listed here.")
    Column(Modifier.heightIn(max = 210.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (m in people) MemberRow(m, net, if (m.online) "send now" else "gets it later") { engine.trials?.run(run.at)?.let { net.dare(it, m.dev, m.name) }; onClose() }
    }
}

@Composable
private fun TimesLog(list: List<Trials.Entry>, engine: GameEngine, canSend: Boolean, onRemove: (Long) -> Unit, onTimes: (Long?) -> Unit, onClose: () -> Unit) {
    var only by remember { mutableStateOf(-1) }; val day = remember { java.text.SimpleDateFormat("d MMM HH:mm", java.util.Locale.ENGLISH) }
    Head("my times", onClose); Spacer(Modifier.height(6.dp))
    if (list.isEmpty()) Small("No time trials yet. Choose a course and tap Time trial: alone, against the clock, and from the second time on against your own best.")
    else {
        Seg(listOf(-1 to "All runs", -2 to "Best of each course"), only, { only = it }); Spacer(Modifier.height(6.dp))
        Column(Modifier.heightIn(max = 230.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            for (e in if (only == -2) list.filter { it.best }.sortedWith(compareBy({ it.track }, { it.difficulty })) else list) Row(Modifier.fillMaxWidth().clip(Round).background(Lit).padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row { Text(clock(e.timeMs), color = if (e.best) Lemon else TextC, fontSize = 14.sp, style = TextStyle(fontFeatureSettings = "tnum")); if (e.best) Small("  best", Lemon) }
                    Small("${courseName(e.track)}, ${Levels[e.difficulty]} · ${day.format(java.util.Date(e.at))}")
                }
                Pill("▶", on = false) { engine.watchRun(e.at); onClose() }; Spacer(Modifier.width(5.dp))
                Pill("Race it", on = false) { engine.trials?.run(e.at)?.let { engine.startTrial(it) }; onClose() }; Spacer(Modifier.width(5.dp))
                if (canSend) Pill("Send", on = false) { onTimes(e.at) }
                IconBtn("✕") { onRemove(e.at) }
            }
        }
    }
}

// ───────── the race again ─────────

@Composable
internal fun FilmRow(r: RaceHud, engine: GameEngine) = Row(Modifier.padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Pill("▶ Best scenes", on = false) { engine.watch(false) }; Pill(if (r.tapeLaps > 1) "▶ All laps" else "▶ Whole run", on = false) { engine.watch(true) }
}

/** What is on, and the few things to be done with it. The picture darkens at the ends of the scenes. */
@Composable
internal fun ReplayOverlay(r: ReplayUi, engine: GameEngine) {
    var fade by remember { mutableStateOf(0f) }
    LaunchedEffect(engine) { while (true) withFrameNanos { fade = engine.replayFade } }
    Box(Modifier.fillMaxSize().drawBehind { if (fade > .003f) drawRect(Color.Black.copy(alpha = fade)) }) {
        Column(Modifier.align(Alignment.TopStart).safeDrawingPadding().padding(start = 20.dp, top = 12.dp)) {
            Text("▶  ${r.title ?: if (r.laps) "THE RACE AGAIN" else "BEST SCENES"}", color = Muted, fontSize = 11.sp, letterSpacing = 2.sp)
            Text(r.label, color = TextC, fontSize = 20.sp, fontWeight = FontWeight.Light)
            Small(raceClock(r.clock) + (if (r.n > 1) "  ·  ${r.k}/${r.n}" else "") + (if (r.slow) "  ·  slow" else ""))
        }
        Row(Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 12.dp).clip(Round).background(Color(0x990E1420)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (r.n > 1) Pill("‹", on = false) { engine.skipScene(-1) }
            Pill("Other camera", on = false) { engine.nextCam() }
            if (r.n > 1) Pill("›", on = false) { engine.skipScene(1) }
            Pill("✕ Close", on = true) { engine.stopWatching() }
        }
    }
}
