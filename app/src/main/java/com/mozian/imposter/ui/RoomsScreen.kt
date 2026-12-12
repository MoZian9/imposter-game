package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.data.MyRoom
import com.mozian.imposter.data.PublicRoom

/**
 * The rooms list, on a screen of its own: the home carries one button and the count, and this is
 * where the list lives, scrolling over the whole screen instead of inside a card.
 */
@Composable
fun RoomsScreen(app: AppState) {
    LaunchedEffect(Unit) { app.refreshRooms() }
    var askPassword by remember { mutableStateOf<PublicRoom?>(null) }
    Column(Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 14.dp)) {
            ScreenHeader("الرومات", onBack = { app.backToHome() }, action = {
                Text(
                    "تحديث", style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                    modifier = Modifier.clickable { app.refreshRooms() }.padding(4.dp)
                )
            })
        }

        if (app.myRooms.isEmpty() && app.rooms.isEmpty()) {
            // nothing to scroll: the sentence sits in the middle of the screen, not at its top
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    Say.g("مفيش رومات مفتوحة دلوقتي. اعمل واحد وابعت الكود لأصحابك.",
                        "مفيش رومات مفتوحة دلوقتي. اعملي واحد وابعتي الكود لأصحابك."),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (app.myRooms.isNotEmpty()) {
                    item { ListLabel("روماتي") }
                    items(app.myRooms) { m ->
                        MyRoomRow(m) { app.joinRoom(m.code, null) }
                    }
                    item { ListLabel("كل الرومات") }
                }
                items(app.rooms) { r ->
                    RoomRow(r) {
                        // a locked room asks for its password first; an open one goes straight in
                        if (r.hasPassword) { app.clearError(); askPassword = r }
                        else app.joinRoom(r.code, null)
                    }
                }
            }
        }
    }
    askPassword?.let { room -> RoomPasswordDialog(app, room) { askPassword = null } }
}

@Composable
private fun ListLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp))
}

/** One of his own rooms: a lighter panel and the gold word that takes him in. */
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
            .background(Palette.Surface).clickable { onClick() }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(r.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            Text("${playersText(r.players)} · ${minutesText(r.roundSeconds / 60)} · ${if (r.status == "playing") "شغالة" else "في الانتظار"}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
        if (r.hidden) Text("مخفية", style = MaterialTheme.typography.labelMedium, color = Palette.Gold)
        else if (r.hasPassword) Text("🔒", fontSize = 16.sp)
        Text(r.code, style = MaterialTheme.typography.titleMedium, color = Palette.Gold,
            modifier = Modifier.padding(start = 10.dp))
    }
}
