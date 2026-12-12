package com.mozian.imposter.ui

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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mozian.imposter.R
import com.mozian.imposter.data.PublicRoom
import androidx.compose.foundation.layout.PaddingValues
import com.mozian.imposter.data.MyRoom

@Composable
fun HomeScreen(app: AppState, preview: Boolean = false) {

    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }
    var askPassword by remember { mutableStateOf<PublicRoom?>(null) }

    // A still is a still: no call goes out from a preview, so no failed call paints a banner on it.
    if (!preview) LaunchedEffect(Unit) {
        app.refreshRooms(); app.refreshBalance(); app.claimWelcome(); app.claimGift()
        app.loadCategories()
    }

    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
    // A tall screen spreads the three actions through the free height; a short one keeps them at
    // their natural size and lets the room list scroll instead of pushing a button off the edge.
    val tall = maxHeight > 560.dp
    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().padding(20.dp)
    ) {
        // Top row, pinned left-to-right: the account picture on the far left with the name and
        // player number beside it, the coins and the gear on the far right. Tapping the picture or
        // the name opens the profile.
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
        ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.clickable { app.clearError(); app.screen = Screen.Profile },
                contentAlignment = Alignment.Center
            ) { Avatar(app.name.ifBlank { "؟" }, 0, size = 56, ring = Palette.Gold, url = app.avatar) }
            Column(
                Modifier.weight(1f).padding(horizontal = 12.dp)
                    .clickable { app.clearError(); app.screen = Screen.Profile }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(app.name.ifBlank { "لاعب" }, style = MaterialTheme.typography.titleLarge,
                        color = Palette.Text, maxLines = 1)
                    if (app.verified) {
                        Spacer(Modifier.width(5.dp))
                        VerifiedBadge(size = 14.dp)
                    }
                }
                if (app.myPlayerId.isNotBlank()) {
                    Text(app.myPlayerId, style = MaterialTheme.typography.labelMedium,
                        color = Palette.TextDim, maxLines = 1)
                }
            }
            CoinPill(app.balance)
            Box(
                modifier = Modifier.padding(start = 8.dp).size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Palette.Surface).clickable { app.screen = Screen.Settings },
                contentAlignment = Alignment.Center
            ) { Text("⚙", fontSize = 20.sp, color = Palette.Text) }
        }
        }

        // The logo and the four actions travel together as one block, centred in whatever height
        // is left under the top row, so the gap above them and below them is the same.
        Spacer(Modifier.weight(1f))
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Wordmark(168) }
        RowSpacer(14)
        ErrorBanner(app.error) { app.clearError() }
        RowSpacer(6)
        Box(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(Palette.Surface).padding(16.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                PrimaryButton(Say.g("اعمل روم", "اعملي روم"), color = Palette.Gold) { app.clearError(); showCreate = true }
                GhostButton(Say.g("ادخل بكود", "ادخلي بكود")) { app.clearError(); showJoin = true }
                GhostButton("الأصدقاء") { app.openFriends() }
                Box {
                    GhostButton("الرومات") { app.openRooms() }
                    val open = app.myRooms.size + app.rooms.size
                    if (open > 0) {
                        Box(
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 14.dp)
                                .clip(RoundedCornerShape(50)).background(Palette.Gold)
                                .padding(horizontal = 9.dp, vertical = 3.dp)
                        ) {
                            Text(arabicNum(open), style = MaterialTheme.typography.labelMedium,
                                color = Palette.BgDeep)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.weight(1f))
    }

    if (showCreate) CreateRoomDialog(app) { showCreate = false }
    if (showJoin) JoinRoomDialog(app) { showJoin = false }
    askPassword?.let { room -> RoomPasswordDialog(app, room) { askPassword = null } }
    }
}

@Composable
private fun ListLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
        modifier = Modifier.padding(top = 2.dp, bottom = 2.dp))
}

/** One of his own rooms, inside the same card, above the public list. */
@Composable
private fun MyRoomRow(m: MyRoom, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Gold.copy(alpha = 0.12f)).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Text("${playersText(m.players)} · ${m.code}", style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim)
        }
        Text(Say.g("ادخل", "ادخلي"), style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
    }
}

@Composable
private fun RoomRow(r: PublicRoom, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.SurfaceHi.copy(alpha = 0.55f)).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Text("${playersText(r.players)} · ${minutesText(r.roundSeconds / 60)} · ${if (r.status == "playing") "شغالة" else "في الانتظار"}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
        if (r.hidden) Text("مخفية", style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
            modifier = Modifier.padding(start = 6.dp)
                .clip(RoundedCornerShape(8.dp)).background(Palette.Bg).padding(horizontal = 8.dp, vertical = 3.dp))
        if (r.hasPassword) Text("🔒", fontSize = 16.sp)
        Text(r.code, style = MaterialTheme.typography.titleLarge, color = Palette.Gold, modifier = Modifier.padding(start = 10.dp))
    }
}

/**
 * Tapping a locked room in the list asks for its password before anything else happens. A wrong one
 * keeps this open with the server's answer under the field; the right one walks straight in.
 */
@Composable
fun RoomPasswordDialog(app: AppState, room: PublicRoom, close: () -> Unit) {
    var password by remember { mutableStateOf("") }
    Dialog(onDismissRequest = close) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).padding(20.dp)
        ) {
            Text("الروم مقفول", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(6)
            Text("${room.name} · ${room.code}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            RowSpacer(14)
            Field(password, { password = it }, "باسورد الروم", password = true)
            RowSpacer(10)
            ErrorBanner(app.error) { app.clearError() }
            PrimaryButton(if (app.busy) "لحظة…" else "دخول",
                enabled = password.isNotBlank() && !app.busy, color = Palette.Gold) {
                app.joinRoom(room.code, password)
            }
            RowSpacer(8)
            GhostButton("إلغاء") { app.clearError(); close() }
        }
    }
}

/** A fixed slot for a line under a field: the space is taken whether the line shows or not. */
@Composable
private fun NoteSpace(text: String?, color: androidx.compose.ui.graphics.Color) {
    Box(Modifier.fillMaxWidth().height(40.dp).padding(top = 4.dp)) {
        if (text != null) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
        }
    }
}

@Composable
private fun CreateRoomDialog(app: AppState, close: () -> Unit) {
    Dialog(
        onDismissRequest = close,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false, decorFitsSystemWindows = false
        )
    ) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp).imePadding()) {
            CreateRoomSheet(app, close)
        }
    }
}

/**
 * The create-room sheet. Everything it offers is visible at a normal phone size: the choices wrap
 * inside the width instead of running off it, the body scrolls only if the phone is very short, and
 * the two buttons stay pinned at the bottom so they are never scrolled away.
 */
@Composable
fun CreateRoomSheet(
    app: AppState,
    close: () -> Unit,
    initialMode: String = "together",
    initialMaxPlayers: Int = 3,
    initialImposters: Int = 1,
    initialCustomTime: String = "",
    initialLocked: Boolean = false
) {
    var roomName by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(initialMode) }
    var seconds by remember { mutableStateOf(300) }
    var password by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }
    var playersText by remember { mutableStateOf(initialMaxPlayers.toString()) }
    var impCount by remember { mutableStateOf(initialImposters) }
    var customTime by remember { mutableStateOf(initialCustomTime) }
    // No pick means every category; the server draws from the whole list then.
    var pickedCats by remember { mutableStateOf(setOf<String>()) }
    // Whatever the server has words for right now; the built-in list is only a first-run stand-in
    // for a phone that has never reached the server.
    val cats = if (app.wordCategories.isNotEmpty()) app.wordCategories else WordCategories
    var locked by remember { mutableStateOf(initialLocked) }
    var localError by remember { mutableStateOf<String?>(null) }
    val maxPlayers = playersText.trim().toIntOrNull() ?: 0
    val playersOk = maxPlayers >= 1
    val typedMinutes = customTime.trim().toIntOrNull()
    val minutes = if (customTime.isBlank()) seconds / 60 else (typedMinutes ?: -1)
    val impLimit = imposterLimitFor(maxPlayers)

    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Palette.Surface)
    ) {
        Column(
            modifier = Modifier.weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp).padding(top = 12.dp)
        ) {
            Text("روم جديدة", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(8)
            Field(roomName, { roomName = it }, "اسم الروم")
            RowSpacer(6)
            // Right under the name, where it is visible without scrolling: lock the room, and the
            // password box appears only when the lock is on.
            SwitchRow("الروم مقفولة بباسورد", locked) { locked = it }
            if (locked) {
                RowSpacer(8)
                Field(password, { password = it }, "باسورد الروم", password = true)
            }
            RowSpacer(8)

            Label("طريقة اللعب")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("مع بعض", mode == "together", Modifier.weight(1f)) { mode = "together" }
                Choice("أونلاين", mode == "remote", Modifier.weight(1f)) { mode = "remote" }
            }
            RowSpacer(8)

            Label("وقت الجولة")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(300, 600, 900, 1200).forEach { sec ->
                    Choice(minutesText(sec / 60), seconds == sec && customTime.isBlank(), Modifier.weight(1f)) {
                        seconds = sec; customTime = ""
                    }
                }
            }
            RowSpacer(8)
            Field(customTime, { latinDigits(it).filter { ch -> ch.isDigit() }.take(3) },
                Say.g("أو اكتب الوقت بالدقيقة", "أو اكتبي الوقت بالدقيقة"), keyboard = 2)
            // Every line under a field keeps its space whether or not it has something to say,
            // so the sheet never changes height while he types.
            NoteSpace(if (customTime.isNotBlank() && (minutes < 1 || minutes > 120))
                "الوقت من دقيقة لـ ١٢٠ دقيقة." else null, Palette.Crimson)
            RowSpacer(8)

            Label("الفئات")
            cats.chunked(2).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { c ->
                        CategoryChip(c, c in pickedCats, Modifier.weight(1f)) {
                            pickedCats = if (c in pickedCats) pickedCats - c else pickedCats + c
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
                RowSpacer(6)
            }
            Text(
                if (pickedCats.isEmpty()) Say.g("من غير ما تختار حاجة، الكلمات بتيجي من كل الفئات.", "من غير ما تختاري حاجة، الكلمات بتيجي من كل الفئات.")
                else Say.g("هتلعب بكلمات ${categoriesText(pickedCats.size)}.",
                           "هتلعبي بكلمات ${categoriesText(pickedCats.size)}."),
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            RowSpacer(8)

            // Any headcount he wants, typed: he may have exactly five friends.
            Field(playersText, { v ->
                // Arabic-Indic digits are the same number as Latin ones here.
                playersText = latinDigits(v).filter { it.isDigit() }.take(3)
                val n = playersText.trim().toIntOrNull() ?: 0
                if (n >= 1 && impCount > imposterLimitFor(n)) impCount = imposterLimitFor(n)
            }, "أقصى عدد لاعبين", keyboard = 2)
            // No room at all below three players: he cannot create it until the number changes.
            NoteSpace(if (playersText.isNotBlank() && maxPlayers < 3)
                Say.g("الروم محتاجة ٣ لاعبين على الأقل. غيّر الرقم لـ ٣ أو أكتر عشان تعمل الروم.", "الروم محتاجة ٣ لاعبين على الأقل. غيّري الرقم لـ ٣ أو أكتر عشان تعملي الروم.") else null,
                Palette.Crimson)
            RowSpacer(8)

            Label(if (impLimit <= 1) "المحتال: واحد" else "عدد المحتالين (لحد ${arabicNum(impLimit)})")
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (1..impLimit).forEach { n ->
                    Choice(arabicNum(n), impCount == n, Modifier.weight(1f)) { impCount = n }
                }
            }
            RowSpacer(8)

            SwitchRow("تظهر في الرومات المفتوحة", isPublic) { isPublic = it }
        }

        Column(Modifier.padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 16.dp)) {
            ErrorBanner(app.error) { app.clearError() }
            localError?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Crimson)
                RowSpacer(6)
            }
            PrimaryButton(if (app.busy) "لحظة…" else Say.g("اعمل الروم", "اعملي الروم"),
                enabled = !app.busy && maxPlayers >= 3 && minutes in 1..120, color = Palette.Gold) {
                // The minutes he types are the minutes the room runs: nothing rounds them.
                if (maxPlayers < 3) {
                    localError = Say.g("الروم محتاجة ٣ لاعبين على الأقل. غيّر الرقم لـ ٣ أو أكتر.", "الروم محتاجة ٣ لاعبين على الأقل. غيّري الرقم لـ ٣ أو أكتر.")
                } else if (minutes < 1 || minutes > 120) {
                    localError = "الوقت من دقيقة لـ ١٢٠ دقيقة."
                } else {
                    localError = null
                    app.createRoom(roomName, mode, minutes * 60,
                        if (locked) password.ifBlank { null } else null, isPublic, maxPlayers, impCount,
                        // a category that vanished from the server is dropped, not sent
                        pickedCats.filter { it in cats })
                    close()
                }
            }
            RowSpacer(8)
            GhostButton("إلغاء", onClick = close)
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
        modifier = Modifier.padding(bottom = 6.dp))
}


@Composable
private fun JoinRoomDialog(app: AppState, close: () -> Unit) {
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    Dialog(onDismissRequest = close) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).padding(20.dp)
        ) {
            Text(Say.g("ادخل بكود", "ادخلي بكود"), style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(14)
            Field(code, { code = it.uppercase() }, "كود الروم")
            RowSpacer(10)
            Field(password, { password = it }, "باسورد الروم (لو فيه)", password = true)
            RowSpacer(14)
            ErrorBanner(app.error) { app.clearError() }
            PrimaryButton(if (app.busy) "لحظة…" else "دخول",
                enabled = !app.busy && code.trim().length >= 4, color = Palette.Gold) {
                app.joinRoom(code, password.ifBlank { null })
                close()
            }
            RowSpacer(8)
            GhostButton("إلغاء", onClick = close)
        }
    }
}

/** His bands: under 5 players one imposter, 6-10 up to two, 11-15 up to four, 16-20 up to five. */
private fun imposterLimitFor(players: Int): Int = when {
    players >= 16 -> 5
    players >= 11 -> 4
    players >= 6 -> 2
    else -> 1
}

@Composable
private fun Choice(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) Palette.Gold else Palette.SurfaceHi)
            .border(1.dp, if (selected) Palette.Gold else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { onClick() }.padding(horizontal = 4.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontSize = 14.sp,
            maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
            color = if (selected) Palette.BgDeep else Palette.Text, fontWeight = FontWeight.Bold)
    }
}

/** Arabic-Indic digits typed on an Arabic keyboard are the same number as Latin ones. */
fun latinDigits(s: String): String {
    val ar = "٠١٢٣٤٥٦٧٨٩"
    return s.map { ch -> if (ch in ar) ('0' + ar.indexOf(ch)) else ch }.joinToString("")
}

/** The categories that actually hold words right now. */
val WordCategories = listOf(
    "أكل وشرب", "أماكن", "مطربين", "ممثلين", "لاعبين", "حاجات في البيت", "حاجات كهربائية"
)

/** A category he can turn on and off when he makes the room. */
@Composable
private fun CategoryChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) Palette.Gold else Palette.SurfaceHi)
            .border(1.dp, if (selected) Palette.Gold else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { onClick() }.padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, fontSize = 13.sp, maxLines = 2,
            textAlign = TextAlign.Center,
            color = if (selected) Palette.BgDeep else Palette.Text, fontWeight = FontWeight.Bold)
    }
}
