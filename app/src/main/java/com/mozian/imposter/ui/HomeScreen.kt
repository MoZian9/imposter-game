package com.mozian.imposter.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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

@Composable
fun HomeScreen(app: AppState) {
    var showCreate by remember { mutableStateOf(false) }
    var showJoin by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { app.refreshRooms(); app.refreshBalance() }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().padding(20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Wordmark(118)
            Column(
                Modifier.weight(1f).padding(start = 12.dp)
                    .clickable { app.clearError(); app.screen = Screen.Profile }
            ) {
                Text("أهلاً", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                Text(app.name.ifBlank { "لاعب" }, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            }
            CoinPill(app.balance)
            Box(
                modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp))
                    .background(Palette.Surface).clickable { app.screen = Screen.Settings },
                contentAlignment = Alignment.Center
            ) { Text("⚙", fontSize = 20.sp, color = Palette.Text) }
        }

        RowSpacer(18)
        ErrorBanner(app.error)
        RowSpacer(6)

        PrimaryButton("اعمل روم", color = Palette.Gold) { app.clearError(); showCreate = true }
        RowSpacer(10)
        GhostButton("ادخل بكود") { app.clearError(); showJoin = true }
        RowSpacer(10)
        GhostButton("الأصدقاء") { app.openFriends() }
        RowSpacer(22)

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("رومات مفتوحة", style = MaterialTheme.typography.titleMedium, color = Palette.Text, modifier = Modifier.weight(1f))
            Text("تحديث", style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                modifier = Modifier.clickable { app.refreshRooms() }.padding(6.dp))
        }
        RowSpacer(8)

        if (app.rooms.isEmpty()) {
            Text("مفيش رومات مفتوحة دلوقتي. اعمل واحد وابعت الكود لأصحابك.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 18.dp))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(app.rooms) { r -> RoomRow(r) { app.joinRoom(r.code, null) } }
            }
        }
    }

    if (showCreate) CreateRoomDialog(app) { showCreate = false }
    if (showJoin) JoinRoomDialog(app) { showJoin = false }
}

@Composable
private fun RoomRow(r: PublicRoom, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Text("${r.players} لاعبين · ${r.roundSeconds / 60} دقايق · ${if (r.status == "playing") "شغالة" else "في الانتظار"}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
        if (r.hasPassword) Text("🔒", fontSize = 16.sp)
        Text(r.code, style = MaterialTheme.typography.titleLarge, color = Palette.Gold, modifier = Modifier.padding(start = 10.dp))
    }
}

@Composable
private fun CreateRoomDialog(app: AppState, close: () -> Unit) {
    var roomName by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("together") }
    var seconds by remember { mutableStateOf(300) }
    var password by remember { mutableStateOf("") }
    var isPublic by remember { mutableStateOf(true) }
    var maxPlayers by remember { mutableStateOf(20) }
    var customTime by remember { mutableStateOf("") }
    var locked by remember { mutableStateOf(false) }

    Dialog(onDismissRequest = close) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).padding(20.dp)
        ) {
            Text("روم جديدة", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(14)
            Field(roomName, { roomName = it }, "اسم الروم")
            RowSpacer(10)
            Text("طريقة اللعب", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            RowSpacer(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Choice("مع بعض", mode == "together") { mode = "together" }
                Choice("أونلاين", mode == "remote") { mode = "remote" }
            }
            RowSpacer(12)
            Text("وقت الجولة", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            RowSpacer(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(300, 600, 900, 1200).forEach { sec ->
                    Choice("${sec / 60} د", seconds == sec && customTime.isBlank()) { seconds = sec; customTime = "" }
                }
            }
            RowSpacer(8)
            Field(customTime, { customTime = it.filter { ch -> ch.isDigit() } }, "أو اكتب الوقت بالدقايق", keyboard = 2)
            RowSpacer(12)
            Text("أقصى عدد لاعبين: $maxPlayers", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
            RowSpacer(6)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(3, 4, 6, 8, 12, 16, 20).forEach { n ->
                    Choice("$n", maxPlayers == n) { maxPlayers = n }
                }
            }
            RowSpacer(12)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("الروم مقفولة بباسورد", style = MaterialTheme.typography.bodyMedium, color = Palette.Text, modifier = Modifier.weight(1f))
                Switch(checked = locked, onCheckedChange = { locked = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Palette.BgDeep, checkedTrackColor = Palette.Gold))
            }
            if (locked) {
                RowSpacer(8)
                Field(password, { password = it }, "باسورد الروم", password = true)
            }
            RowSpacer(10)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("تظهر في الرومات المفتوحة", style = MaterialTheme.typography.bodyMedium, color = Palette.Text, modifier = Modifier.weight(1f))
                Switch(checked = isPublic, onCheckedChange = { isPublic = it },
                    colors = SwitchDefaults.colors(checkedThumbColor = Palette.BgDeep, checkedTrackColor = Palette.Gold))
            }
            RowSpacer(14)
            ErrorBanner(app.error)
            PrimaryButton(if (app.busy) "لحظة…" else "اعمل الروم", enabled = !app.busy, color = Palette.Gold) {
                val secs = customTime.toIntOrNull()?.let { (it * 60).coerceIn(300, 7200) } ?: seconds
                app.createRoom(roomName, mode, secs, if (locked) password.ifBlank { null } else null, isPublic, maxPlayers)
                close()
            }
            RowSpacer(8)
            GhostButton("إلغاء", close)
        }
    }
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
            Text("ادخل بكود", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(14)
            Field(code, { code = it.uppercase() }, "كود الروم")
            RowSpacer(10)
            Field(password, { password = it }, "باسورد الروم (لو فيه)", password = true)
            RowSpacer(14)
            ErrorBanner(app.error)
            PrimaryButton(if (app.busy) "لحظة…" else "دخول", enabled = !app.busy, color = Palette.Gold) {
                app.joinRoom(code, password.ifBlank { null })
                close()
            }
            RowSpacer(8)
            GhostButton("إلغاء", close)
        }
    }
}

@Composable
private fun Choice(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(14.dp))
            .background(if (selected) Palette.Gold else Palette.SurfaceHi)
            .border(1.dp, if (selected) Palette.Gold else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable { onClick() }.padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium,
            color = if (selected) Palette.BgDeep else Palette.Text, fontWeight = FontWeight.Bold)
    }
}
