package com.mozian.imposter.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mozian.imposter.R
import com.mozian.imposter.data.RoomState
import com.mozian.imposter.data.Sounds
import kotlinx.coroutines.delay

private fun Context.findActivity(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) { if (c is Activity) return c; c = c.baseContext }
    return null
}

@Composable
private fun ticker(): Long {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(250) } }
    return now
}

@Composable
fun RoomScreen(app: AppState, roomId: String) {
    val s = app.state
    val ctx = LocalContext.current
    val phase = s?.round?.phase
    DisposableEffect(phase) {
        val a = ctx.findActivity()
        if (phase == "card") a?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else a?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { }
    }
    DisposableEffect(Unit) { app.startPolling(roomId); onDispose { app.stopPolling() } }

    if (s == null) {
        Box(Modifier.fillMaxSize().background(Palette.Bg), contentAlignment = Alignment.Center) {
            Text("بندخل الروم…", color = Palette.TextDim, style = MaterialTheme.typography.titleMedium)
        }
        return
    }

    val now = ticker()
    val remaining = (s.round?.phaseEndsAt ?: 0L) - (now + app.api.clockSkewMs)
    var showSettings by remember { mutableStateOf(false) }
    var showChat by remember { mutableStateOf(false) }

    // The room's own sounds: a new round, the end of it, and the turn moving to the next player.
    // Opening a room mid-round is not a start, so the first look only records where the room is.
    var lastRoundId by remember { mutableStateOf<String?>(null) }
    var lastTurnId by remember { mutableStateOf<String?>(null) }
    var endedRoundId by remember { mutableStateOf<String?>(null) }
    val roundId = s.round?.id
    val turnNow = s.round?.currentTurnUserId
    LaunchedEffect(roundId, s.round?.phase, turnNow) {
        val r = s.round ?: return@LaunchedEffect
        if (lastRoundId == null) {
            lastRoundId = r.id
            lastTurnId = r.currentTurnUserId
        } else if (lastRoundId != r.id) {
            lastRoundId = r.id
            lastTurnId = r.currentTurnUserId
            Sounds.play(R.raw.s_start)
        }
        if (r.phase == "result" && endedRoundId != r.id) {
            endedRoundId = r.id
            Sounds.play(R.raw.s_end)
        }
        if (r.phase == "turns" && r.currentTurnUserId != null && r.currentTurnUserId != lastTurnId) {
            lastTurnId = r.currentTurnUserId
            // The turn moving is one sound; the turn landing on him is another, so he hears it
            // from across the room without looking at the phone.
            Sounds.play(if (r.currentTurnUserId == s.me.userId) R.raw.s_myturn else R.raw.s_turn)
        }
    }

    // Someone walking into the room: the first look only records who is already here.
    var knownPlayers by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(s.players.map { it.userId }) {
        val ids = s.players.map { it.userId }.toSet()
        val known = knownPlayers
        if (known == null) knownPlayers = ids
        else if (ids.minus(known).isNotEmpty()) { knownPlayers = ids; Sounds.play(R.raw.s_join) }
    }

    Box(Modifier.fillMaxSize().background(Palette.Bg)) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // RTL row: the first child sits on the right. Gear right, counter next, then the room,
            // and the back arrow last, which puts it on the physical left edge.
            Box(
                modifier = Modifier.padding(end = 8.dp).size(38.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface).clickable { showSettings = true },
                contentAlignment = Alignment.Center
            ) { Text("⚙", fontSize = 18.sp, color = Palette.Text) }
            if (s.round != null) {
                Text(
                    if (s.room.status == "ended") "خلصت" else "جولة ${arabicNum(s.round.number)}",
                    style = MaterialTheme.typography.titleMedium, color = Palette.Gold
                )
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Wordmark(96)
                Text("${s.room.name} · كود ${s.room.code} · ${playersText(s.players.size)}",
                    style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                val ends = s.room.endsAtMs
                if (s.room.status == "playing" && ends != null) {
                    val left = ((ends - (now + app.api.clockSkewMs)) / 1000).coerceAtLeast(0)
                    val mm = arabicNum((left / 60).toInt())
                    val ss = arabicNum((left % 60).toInt()).padStart(2, '٠')
                    Text("فاضل $mm:$ss", style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
                }
            }
            BackButton(onBack = { app.backToHome() }, size = 38.dp, fontSize = 19.sp)
        }

        if (s.room.paused) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).clip(RoundedCornerShape(14.dp))
                    .background(Palette.Crimson.copy(alpha = 0.18f)).padding(12.dp)
            ) {
                Text("الجولة واقفة مؤقتاً · ${s.nameOf(s.room.pauseBy)} خرج. بنستناه يرجع (دقيقة واحدة).",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
            ErrorBanner(app.error) { app.clearError() }
            EarlyResultNotice(s, now)
            RowSpacer(8)
            when (s.round?.phase) {
                null -> Lobby(app, s)
                "card" -> CardPhase(app, s, remaining)
                "turns" -> TurnsPhase(app, s, remaining)
                "gap" -> GapPhase(app, s)
                "voting" -> VotingPhase(app, s, remaining)
                "guess" -> GuessPhase(app, s, remaining)
                "result" -> ResultPhase(app, s)
                else -> Lobby(app, s)
            }
            if (s.round?.phase == "turns" || s.round?.phase == "gap") {
                RowSpacer(12)
                EarlyVoteBar(app, s)
            }
            RowSpacer(20)
        }

        // once the room is over the chat has nothing left to carry, and the breakdown needs the space
        if (s.room.status != "ended") ChatBar(app, s, openHistory = { showChat = true })
    }
    if (showSettings) RoomSettingsSheet(app, s, close = { showSettings = false })
    if (showChat) ChatHistorySheet(s, close = { showChat = false })
    }
}

/**
 * The whole room's chat, from the first line of the room up to now. Preset lines clear themselves
 * after five seconds, so what is left here is what people actually wrote.
 */
@Composable
internal fun ChatHistorySheet(s: RoomState, close: () -> Unit) {
    // opens at the newest line and scrolls up freely from there
    val st = remember { androidx.compose.foundation.lazy.LazyListState(
        firstVisibleItemIndex = (s.messages.size - 1).coerceAtLeast(0)) }
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)).clickable { close() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp).fillMaxHeight(0.82f)
                .clip(RoundedCornerShape(26.dp)).background(Palette.Surface).clickable { }.padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الشات", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
                Spacer(Modifier.weight(1f))
                Text("من أول الروم · ${messagesText(s.messages.size)}",
                    style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            }
            RowSpacer(10)
            if (s.messages.isEmpty()) {
                Text("لسه محدش كتب حاجة.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            } else {
                LazyColumn(state = st, modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(s.messages) { m ->
                        if (m.system) {
                            Text(m.text, style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
                        } else {
                            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                .background(Palette.SurfaceHi).padding(horizontal = 10.dp, vertical = 7.dp)) {
                                Text(m.name, style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                                Text(m.text, style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
                            }
                        }
                    }
                }
            }
            RowSpacer(10)
            GhostButton(Say.g("اقفل", "اقفلي")) { close() }
        }
    }
}

@Composable
private fun Lobby(app: AppState, s: RoomState) {
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
            .padding(20.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("كود الروم", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.room.code, style = MaterialTheme.typography.displayLarge, color = Palette.Gold)
                Spacer(Modifier.width(8.dp))
                CopyChip(s.room.code, size = 16)
            }
            // Before the first sync there is nothing real to show, and "٠ دقائق" is a lie about a
            // room that has a timer: an em dash until the server's own number arrives.
            Text("${if (s.room.roundSeconds > 0) minutesText(s.room.roundSeconds / 60) else "—"} · ${if (s.room.mode == "remote") "أونلاين" else "مع بعض"}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
    RowSpacer(16)
    SectionTitle("اللاعبين (${if (s.players.isEmpty()) "—" else arabicNum(s.players.size)})")
    RowSpacer(8)
    val nowMs = ticker()
    s.players.forEachIndexed { i, p ->
        Column(Modifier.fillMaxWidth()) {
        // What he said out loud, as a bubble over his head, like a card game.
        val said = s.messages.lastOrNull { it.userId == p.userId && it.text.isNotBlank() }
        if (said != null && nowMs - said.at in 0..20000L) {
            Box(
                Modifier.padding(start = 54.dp, bottom = 2.dp).widthIn(max = 240.dp)
                    .clip(RoundedCornerShape(16.dp)).background(Palette.Gold)
                    .padding(horizontal = 12.dp, vertical = 7.dp)
            ) {
                Text(said.text, style = MaterialTheme.typography.labelLarge, color = Palette.BgDeep, maxLines = 2)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(16.dp))
                .background(if (p.isMe) Palette.SurfaceHi else Palette.Surface).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(p.name, i, size = 38, url = p.avatar)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name + if (p.isMe) Say.g(" (أنت)", " (إنتي)") else "", style = MaterialTheme.typography.titleMedium,
                        color = Palette.Text)
                    if (p.verified) {
                        Spacer(Modifier.width(5.dp))
                        VerifiedBadge(size = 14.dp)
                    }
                    Spacer(Modifier.width(6.dp))
                    CopyChip(p.name)
                }
                if (!p.playerId.isNullOrBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.playerId, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                        Spacer(Modifier.width(6.dp))
                        CopyChip(p.playerId)
                    }
                }
            }
            if (p.isOwner) Pill("صاحب الروم", Palette.Gold)
            if (!p.online) Text(" offline", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        }
        }
    }
    // How many imposters play is chosen when the room is made, so it is not changed in here.
    RowSpacer(18)
    if (s.me.isOwner) {
        val need = 3 - s.players.size
        PrimaryButton(
            if (need > 0) "محتاجين ${playersText(need)} كمان" else "ابدأ الجولة (${playersText(s.players.size)})",
            enabled = need <= 0, color = Palette.Gold
        ) { app.startRound() }
        RowSpacer(8)
        GhostButton(Say.g("اقفل الروم", "اقفلي الروم")) { app.cancelRoom(); app.leaveRoom() }
    } else {
        Text(Say.g("استنى صاحب الروم يبدأ الجولة", "استني صاحب الروم يبدأ الجولة"), style = MaterialTheme.typography.bodyLarge,
            color = Palette.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
internal fun CardPhase(app: AppState, s: RoomState, remaining: Long, startRevealed: Boolean = false) {
    val r = s.round ?: return
    var revealed by remember(r.id) { mutableStateOf(startRevealed) }
    TimerText(remaining)
    RowSpacer(10)
    Box(
        modifier = Modifier.fillMaxWidth().height(300.dp).clip(RoundedCornerShape(28.dp))
            .background(
                if (r.isImposter) Brush.verticalGradient(listOf(Palette.Crimson.copy(alpha = 0.55f), Palette.Surface))
                else Brush.verticalGradient(listOf(Palette.Plum, Palette.Surface))
            )
            // Hold to show, release to hide, for the imposter exactly as for a player. tryAwaitRelease
            // also returns when the finger slides off the card, so the hide never depends on where
            // the finger ends up.
            .pointerInput(r.id, r.isImposter) {
                detectTapGestures(onPress = {
                    revealed = true
                    try { tryAwaitRelease() } finally { revealed = false }
                })
            }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (r.isImposter && revealed) {
                Text(Say.g("أنت الـ", "إنتي الـ"), style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
                Text("Imposter", style = MaterialTheme.typography.displayLarge, color = Palette.Gold, fontSize = 52.sp)
                RowSpacer(10)
                Text(Say.g("متعرفش الكلمة. اسمع الناس كويس وادّي إجابة مقنعة.", "متعرفيش الكلمة. اسمعي الناس كويس وادّي إجابة مقنعة."),
                    style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim, textAlign = TextAlign.Center)
            } else if (revealed) {
                Text(r.category ?: "", style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
                RowSpacer(6)
                Text(r.word ?: "…", style = MaterialTheme.typography.displayMedium, color = Palette.Text, textAlign = TextAlign.Center)
            } else {
                Text("الكلمة", style = MaterialTheme.typography.headlineMedium, color = Palette.TextDim)
                RowSpacer(8)
                Text(Say.g("اضغط باستمرار تشوفها", "اضغطي باستمرار تشوفيها"), style = MaterialTheme.typography.bodyLarge, color = Palette.Gold)
            }
        }
    }
    RowSpacer(12)
    Text("ممنوع تصوّر الشاشة دي", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Composable
private fun GapPhase(app: AppState, s: RoomState) {
    val r = s.round ?: return
    val next = r.nextTurnUserId
    val mine = next != null && next == s.me.userId
    val left = (r.phaseEndsAt - (System.currentTimeMillis() + app.api.clockSkewMs)).coerceAtLeast(0)
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
            .padding(22.dp)
    ) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("الدور الجاي", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            RowSpacer(6)
            Text(if (mine) Say.g("أنت", "إنتي") else s.nameOf(next),
                style = MaterialTheme.typography.headlineLarge, color = Palette.Gold)
            RowSpacer(8)
            Text(if (mine) Say.g("استعد، دورك جاي", "استعدي، دورك جاي") else "استنوا لحظة…",
                style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            RowSpacer(10)
            Text("${((left + 999) / 1000)}", style = MaterialTheme.typography.headlineLarge, color = Palette.Text)
        }
    }
}

@Composable
private fun TurnsPhase(app: AppState, s: RoomState, remaining: Long) {
    val r = s.round ?: return
    val mine = r.currentTurnUserId == s.me.userId
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("دور", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            Text(if (mine) Say.g("أنت", "إنتي") else s.nameOf(r.currentTurnUserId),
                style = MaterialTheme.typography.headlineLarge, color = if (mine) Palette.Gold else Palette.Text)
        }
        TimerText((r.turnEndsAt - (System.currentTimeMillis() + app.api.clockSkewMs)).coerceAtLeast(0))
    }
    RowSpacer(12)
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(r.turnOrder) { t ->
            val isNow = t.userId == r.currentTurnUserId
            Box(
                modifier = Modifier.clip(RoundedCornerShape(14.dp))
                    .background(if (isNow) Palette.Gold else Palette.Surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(t.name, style = MaterialTheme.typography.labelMedium,
                    color = if (isNow) Palette.BgDeep else Palette.TextDim)
            }
        }
    }
    RowSpacer(14)
    SectionTitle("الإجابات")
    RowSpacer(6)
    r.answers.forEach { a ->
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
            .background(Palette.Surface).padding(12.dp)) {
            Text(s.nameOf(a.userId), style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
            Text(a.text, style = MaterialTheme.typography.bodyLarge, color = Palette.Text,
                modifier = Modifier.weight(1f).padding(start = 10.dp))
        }
    }
    RowSpacer(14)
    val together = s.room.mode == "together"
    if (mine && together) {
        Box(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(Palette.Surface).padding(16.dp)
        ) {
            Column {
                Text(Say.g("قولها بصوت عالي", "قوليها بصوت عالي"), style = MaterialTheme.typography.titleLarge, color = Palette.Gold)
                Text(Say.g("إنت معاهم في نفس المكان، مش لازم تكتب حاجة.",
                      "إنتي معاهم في نفس المكان، مش لازم تكتبي حاجة."),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
        }
        RowSpacer(10)
        // He said the word out loud, so the turn moves on his tap instead of the clock.
        GhostButton("عدّي الدور", fontSize = 16.sp) { app.passTurn() }
        RowSpacer(4)
        Text(Say.g("دوس لو خلصت كلمتك، الدور بيروح للي بعدك.", "دوسي لو خلصتي كلمتك، الدور بيروح للي بعدك."),
            style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
    } else if (mine) {
        // the turn comes back around, so he answers again on his next turn
        var answer by remember(r.id, r.turnIndex) { mutableStateOf("") }
        Text(Say.g("اكتب جملتك قبل ما الوقت يخلص", "اكتبي جملتك قبل ما الوقت يخلص"), style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
        RowSpacer(6)
        Field(answer, { answer = it }, "إجابتك")
        RowSpacer(10)
        PrimaryButton("خلصت", enabled = answer.isNotBlank(), color = Palette.Gold) {
            app.submitAnswer(answer.trim()); answer = ""; Sounds.play(R.raw.s_msg)
        }
    }
}

@Composable
private fun VotingPhase(app: AppState, s: RoomState, remaining: Long) {
    val r = s.round ?: return
    var picked by remember(r.id) { mutableStateOf<String?>(r.myVote) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text("مين الـ Imposter؟", style = MaterialTheme.typography.headlineLarge, color = Palette.Gold,
            modifier = Modifier.weight(1f))
        TimerText(remaining.coerceAtLeast(0))
    }
    Text("ده آخر الروم. التصويت مفتوح ٣٠ ثانية، وكل واحد يصوّت مرة.",
        style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
    RowSpacer(4)
    Text(
        if (remaining > 0) "${arabicNum(r.votedCount)} من ${arabicNum(s.players.count { it.isActive })} صوّتوا"
        else "الوقت خلص · مستنيين اللي لسه ما صوّتش، وبعدها النتيجة تظهر للكل",
        style = MaterialTheme.typography.labelMedium,
        color = if (remaining > 0) Palette.Gold else Palette.Crimson
    )
    RowSpacer(14)
    s.players.filter { it.isActive }.forEachIndexed { i, p ->
        val sel = picked == p.userId
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(18.dp))
                .background(if (sel) Palette.Gold.copy(alpha = 0.22f) else Palette.Surface)
                .border(1.dp, if (sel) Palette.Gold else Color.Transparent, RoundedCornerShape(18.dp))
                .clickable(enabled = r.myVote == null && !p.isMe) { picked = p.userId }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Avatar(p.name, i, size = 36, url = p.avatar)
            Text(p.name + if (p.isMe) Say.g(" (أنت)", " (إنتي)") else "", style = MaterialTheme.typography.titleMedium,
                color = Palette.Text, modifier = Modifier.weight(1f).padding(start = 10.dp))
            if (sel) Text("✓", color = Palette.Gold, fontSize = 18.sp)
        }
    }
    RowSpacer(14)
    if (r.myVote == null) {
        PrimaryButton("أكّد التصويت", enabled = picked != null, color = Palette.Gold) {
            picked?.let { app.vote(it) }
        }
    } else {
        Text("صوتك اتسجل ✓", style = MaterialTheme.typography.titleMedium, color = Palette.Mint,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun GuessPhase(app: AppState, s: RoomState, remaining: Long) {
    val r = s.round ?: return
    if (r.isImposter) {
        var g by remember(r.id) { mutableStateOf("") }
        Text("اتكشفت! خمّن الكلمة", style = MaterialTheme.typography.headlineLarge, color = Palette.Gold)
        Text("صح: +20 · غلط: -20", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(14)
        Field(g, { g = it }, "تخمينك")
        RowSpacer(10)
        PrimaryButton(Say.g("ابعت التخمين", "ابعتي التخمين"), enabled = g.isNotBlank(), color = Palette.Gold) { app.guess(g.trim()) }
    } else {
        Text("${s.nameOf(r.result?.imposterId)} اتكشف وبيحاول يخمّن الكلمة…",
            style = MaterialTheme.typography.headlineMedium, color = Palette.Text, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 40.dp))
    }
    RowSpacer(12)
    TimerText(remaining)
}

/**
 * One line per player on the result screen: what he did this round and what it earned him.
 * It is built from the round itself, so nobody is left out of the breakdown.
 */
private fun outcomeOf(r: com.mozian.imposter.data.RoundResult, userId: String): Pair<String, androidx.compose.ui.graphics.Color> {
    if (r.isImposter(userId)) {
        val g = r.guessOf(userId)
        val base = when {
            g == null -> "ما خمّنش الكلمة"
            g.correct -> "خمّن الكلمة صح"
            else -> "خمّن غلط"
        }
        val tail = if (r.caught) "" else " · محدش كشفه"
        val tone = if (g?.correct == true) Palette.Mint else Palette.TextDim
        return (base + tail) to tone
    }
    val v = r.voteOf(userId)
    return when {
        v == null -> "ما صوّتش" to Palette.Crimson
        r.isImposter(v.targetId) -> "صوّت صح" to Palette.Mint
        else -> "صوّت غلط" to Palette.Crimson
    }
}

@Composable
private fun ResultPhase(app: AppState, s: RoomState) {
    val r = s.round?.result ?: return
    LaunchedEffect(r.imposterId) { app.refreshBalance() }
    val imposter = s.nameOf(r.imposterId)
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.verticalGradient(listOf(if (r.caught) Palette.Mint.copy(alpha = 0.25f) else Palette.Crimson.copy(alpha = 0.3f), Palette.Surface)))
            .padding(20.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Text(if (r.caught) "الكداب اتكشف!" else "الكداب فاز!", style = MaterialTheme.typography.headlineLarge,
                color = if (r.caught) Palette.Mint else Palette.Crimson)
            RowSpacer(8)
            val many = r.imposters.size > 1
            if (many) Text("الكدابين", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            r.imposters.forEach { id ->
                Text(s.nameOf(id), style = if (many) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.displayMedium,
                    color = Palette.Gold)
            }
            RowSpacer(6)
            Text("الكلمة كانت: ${r.word ?: "—"} · ${r.category ?: ""}", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            RowSpacer(6)
            r.imposters.forEach { id ->
                val g = r.guessOf(id)
                val line = when {
                    g == null -> "ما خمّنش الكلمة"
                    g.correct -> "خمّن \"${g.text}\" صح ✓"
                    else -> "خمّن \"${g.text}\" وغلط"
                }
                Text(line, style = MaterialTheme.typography.bodyLarge,
                    color = if (g?.correct == true) Palette.Mint else Palette.TextDim,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp), textAlign = TextAlign.Center)
            }
        }
    }
    RowSpacer(10)
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        CoinTicker(app.balance, size = 18, fontSize = 17.sp)
    }
    RowSpacer(16)
    SectionTitle("Coins")
    RowSpacer(6)
    s.players.sortedByDescending { it.score }.forEachIndexed { i, p ->
        val d = r.deltas[p.userId] ?: 0
        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(14.dp))
            .background(if (p.isMe) Palette.SurfaceHi else Palette.Surface).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("${i + 1}", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                // Every player in the room says what he did and what it cost or paid him.
                val (line, tone) = outcomeOf(r, p.userId)
                Text(line, style = MaterialTheme.typography.labelMedium, color = tone,
                    modifier = Modifier.fillMaxWidth(), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Text(
                if (d > 0) "+$d" else if (d < 0) "$d" else "٠",
                color = if (d > 0) Palette.Mint else if (d < 0) Palette.Crimson else Palette.TextDim,
                style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(end = 8.dp))
            Text("${p.score}", style = MaterialTheme.typography.titleLarge, color = Palette.Gold)
        }
    }
    RowSpacer(16)
    if (s.room.status == "ended") {
        Text("خلص وقت الروم", style = MaterialTheme.typography.titleMedium, color = Palette.Gold,
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), textAlign = TextAlign.Center)
    }
    // The owner always has both choices here, whoever is left in the room.
    if (s.me.isOwner) {
        // Side by side, so both are on screen at once and neither hides under the chat bar.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1.2f)) {
                PrimaryButton("العب تاني", color = Palette.Gold) { app.startRound() }
            }
            Box(Modifier.weight(1f)) {
                GhostButton(Say.g("اقفل الروم", "اقفلي الروم"), fontSize = 16.sp) { app.cancelRoom(); app.leaveRoom() }
            }
        }
    } else {
        Text(Say.g("استنى صاحب الروم يبدأ لعبة جديدة", "استني صاحب الروم يبدأ لعبة جديدة"), style = MaterialTheme.typography.bodyMedium,
            color = Palette.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

/**
 * The owner may ask to end the game now; it only opens when a majority of the room agrees.
 * Nobody else sees a button to ask.
 */
@Composable
private fun EarlyVoteBar(app: AppState, s: RoomState) {
    val r = s.round ?: return
    val req = r.voteRequest
    if (req == null) {
        // Any player can ask for the early vote; it only opens when the room's majority agrees.
        GhostButton("خلص اللعبة بدري · تصويت") { app.clearError(); app.requestEarly() }
        return
    }
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).padding(14.dp)
    ) {
        Column {
            Text("${s.nameOf(req.by)} طلب تصويت بدري", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
            RowSpacer(4)
            Text("${arabicNum(req.yes)} موافق · ${arabicNum(req.no)} رافض · محتاجين ${arabicNum(req.needed)}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            RowSpacer(8)
            // The player who asked sees every answer; everyone else sees the count above.
            if (req.by == s.me.userId || s.me.isOwner) {
            s.players.filter { it.isActive }.forEach { p ->
                val c = req.consents.firstOrNull { it.userId == p.userId }
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.name, style = MaterialTheme.typography.bodyMedium, color = Palette.Text,
                        modifier = Modifier.weight(1f))
                    Text(
                        when (c?.yes) {
                            true -> "موافق ✓"
                            false -> "رافض ✕"
                            null -> "لسه ما ردش"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = when (c?.yes) { true -> Palette.Mint; false -> Palette.Crimson; null -> Palette.TextDim }
                    )
                }
            }
            }
            RowSpacer(10)
            when (req.myConsent) {
                true -> Text("وافقت ✓", style = MaterialTheme.typography.titleMedium, color = Palette.Mint)
                false -> Text(Say.g("رفضت · لو غيرت رأيك دوس موافق", "رفضتي · لو غيرتي رأيك دوسي موافق"), style = MaterialTheme.typography.bodyMedium,
                    color = Palette.TextDim)
                null -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("موافق", color = Palette.Gold) { app.consentEarly(true) }
                    }
                    Box(Modifier.weight(1f)) {
                        GhostButton("لأ") { app.consentEarly(false) }
                    }
                }
            }
            if (req.myConsent == false) {
                RowSpacer(8)
                GhostButton("موافق") { app.consentEarly(true) }
            }
        }
    }
}

/**
 * The room's answer to an early-vote request. Everyone in the room sees it, and it clears itself
 * after five seconds so it never sits on the screen.
 */
@Composable
private fun EarlyResultNotice(s: RoomState, now: Long) {
    val er = s.round?.earlyResult ?: return
    val start = remember(er.atMs) { now }
    if (now - start > 5000) return
    val accent = if (er.opened) Palette.Mint else Palette.Crimson
    Box(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).padding(14.dp)
    ) {
        Column {
            Text(if (er.opened) "الروم وافق على التصويت البدري" else "التصويت البدري اترفض",
                style = MaterialTheme.typography.titleMedium, color = accent)
            RowSpacer(4)
            Text(
                if (er.opened) "وقفنا وقت الروم وبدأنا نصوّت على مين الجاسوس"
                else "${arabicNum(er.yes)} موافق و${arabicNum(er.no)} رافض · محتاجين ${arabicNum(er.needed)} · اللعبة مكمّلة",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            if (er.by == s.me.userId || s.me.isOwner) {
                RowSpacer(8)
                s.players.filter { it.isActive }.forEach { p ->
                    val c = er.consents.firstOrNull { it.userId == p.userId }
                    Row(Modifier.fillMaxWidth().padding(vertical = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, style = MaterialTheme.typography.bodyMedium, color = Palette.Text,
                            modifier = Modifier.weight(1f))
                        Text(when (c?.yes) { true -> "موافق ✓"; false -> "رافض ✕"; null -> "ما ردش" },
                            style = MaterialTheme.typography.labelMedium,
                            color = when (c?.yes) { true -> Palette.Mint; false -> Palette.Crimson; null -> Palette.TextDim })
                    }
                }
            }
        }
    }
}

@Composable
private fun ChatBar(app: AppState, s: RoomState, openHistory: () -> Unit) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding()) {
        val last = s.messages.takeLast(3)
        if (last.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).clickable { openHistory() }) {
                last.forEach { m ->
                    if (m.system) {
                        // The room speaking, not a player: a player walking out, and who decides now.
                        Text(m.text, style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp))
                    } else {
                        Text("${m.name}: ${m.text}", style = MaterialTheme.typography.labelMedium,
                            color = Palette.TextDim,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp))
                    }
                }
                // everything said since the room opened is one tap away, and it scrolls
                Text(Say.g("اضغط تشوف الشات كله · ${messagesText(s.messages.size)}",
                        "اضغطي تشوفي الشات كله · ${messagesText(s.messages.size)}"),
                    style = MaterialTheme.typography.labelSmall, color = Palette.TextDim,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            }
        }
        // While a round is on its turns, only the player whose turn it is may write, once. Everyone else
        // sees a closed bar: no field and no ready-made lines. The lobby, voting and result chat are open.
        val rd = s.round
        val turnsOn = rd != null && rd.phase in setOf("card", "turns", "gap")
        val myTurnOpen = rd != null && rd.phase == "turns" && rd.currentTurnUserId == s.me.userId && !rd.mySentThisTurn
        val chatClosed = turnsOn && !myTurnOpen
        if (chatClosed) {
            Text(
                if (rd != null && rd.phase == "turns" && rd.currentTurnUserId == s.me.userId)
                    Say.g("بعت في دورك، الشات اتقفل لحد دورك الجاي", "بعتّي في دورك، الشات اتقفل لحد دورك الجاي")
                else Say.g("الشات مقفول، تكتب في دورك بس", "الشات مقفول، تكتبي في دورك بس"),
                style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)
            )
        }
        // The together room talks out loud, and this is its written surface: type anything.
        if (s.room.mode == "together" && !chatClosed) {
            var text by remember { mutableStateOf("") }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 6.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(Modifier.weight(1f)) { Field(text, { text = it }, Say.g("اكتب رسالة", "اكتبي رسالة")) }
                Spacer(Modifier.width(8.dp))
                // A compact send mark next to the field, not the full width button.
                Box(
                    Modifier.padding(bottom = 6.dp).height(56.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (text.isNotBlank()) Palette.Gold else Palette.SurfaceHi)
                        .clickable(enabled = text.isNotBlank()) {
                            app.sendChat(text.trim())
                            text = ""
                            Sounds.play(R.raw.s_msg)
                        }
                        .padding(horizontal = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(Say.g("ابعت", "ابعتي"), style = MaterialTheme.typography.labelLarge, fontSize = 16.sp,
                        color = if (text.isNotBlank()) Palette.BgDeep else Palette.TextDim)
                }
            }
        }
        if (!chatClosed) LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(s.phrases) { p ->
                Box(
                    modifier = Modifier.clip(RoundedCornerShape(20.dp)).background(Palette.Surface)
                        .clickable { app.sendPhrase(p.id); Sounds.play(R.raw.s_phrase) }
                        .padding(horizontal = 14.dp, vertical = 9.dp)
                ) { Text(p.text, style = MaterialTheme.typography.labelMedium, color = Palette.Text) }
            }
        }
    }
}

/**
 * The room's own settings: what the room is, the sound switch, and leaving with the price of it
 * said out loud before he confirms. Nothing is deducted until he taps the confirm.
 */
@Composable
internal fun RoomSettingsSheet(app: AppState, s: RoomState, close: () -> Unit, startConfirm: Boolean = false) {
    var confirmLeave by remember { mutableStateOf(startConfirm) }
    val sounds = app.soundsOn
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.65f)).clickable { close() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(18.dp).clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).clickable { }.padding(20.dp)
        ) {
            Text("إعدادات الروم", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(10)
            Text("${s.room.name} · كود ${s.room.code}", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            RowSpacer(2)
            Text(
                "${if (s.room.mode == "remote") "أونلاين" else "مع بعض"} · ${if (s.room.roundSeconds > 0) minutesText(s.room.roundSeconds / 60) else "—"} · ${playersText(s.players.size)}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
            )
            RowSpacer(14)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("الأصوات", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                    Text("صوت بداية الروم، نهايتها، تغيير الدور، وكل رسالة",
                        style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                }
                ImposterSwitch(checked = sounds, onChange = { app.setSounds(it) })
            }
            RowSpacer(16)
            if (!confirmLeave) {
                GhostButton("اخرج من الروم", fontSize = 16.sp) { confirmLeave = true }
            } else {
                // the penalty exists only while a round is running; in the lobby leaving is free
                val roundRunning = s.round != null && s.round.phase != "result"
                Text(
                    if (roundRunning) "الخروج هيكلفك ${arabicNum(s.room.leavePenalty)} من نقاطك، وتتخصم مرة واحدة بس لو أكدت."
                    else Say.g("تقدر تخرج من غير أي خصم.", "تقدري تخرجي من غير أي خصم."),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (roundRunning) Palette.Crimson else Palette.TextDim
                )
                RowSpacer(10)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        PrimaryButton("تأكيد الخروج", color = Palette.Crimson) { close(); app.leaveRoom() }
                    }
                    Box(Modifier.weight(1f)) {
                        GhostButton("رجعني") { confirmLeave = false }
                    }
                }
            }
            // Two answers only, and no third button: the sheet is dismissed by tapping outside it.
        }
    }
}
