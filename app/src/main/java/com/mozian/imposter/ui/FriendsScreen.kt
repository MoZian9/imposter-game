package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.data.Friend
import com.mozian.imposter.data.PlayerHit
import kotlinx.coroutines.delay

/**
 * Friends are for playing together only: there is no chat here, no messages, just who you
 * can send Coins to and who you can share a room with.
 *
 * The whole page below the title is one scrolling list, so a long friend list or the owner's
 * register of every player can be reached to its last row.
 */
@Composable
fun FriendsScreen(app: AppState, listState: LazyListState = rememberLazyListState()) {

    LaunchedEffect(Unit) { if (!app.friendsLoaded) app.loadFriends() }
    // Both sides of a friendship see it without closing the screen: the other player accepting
    // has to show up here on its own.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(6000)
            if (!app.busy) app.loadFriends()
        }
    }
    LaunchedEffect(app.friendNote) {
        if (app.friendNote != null) { delay(5000); app.friendNote = null }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface).clickable { app.backToHome() },
                contentAlignment = Alignment.Center
            ) { Text("→", fontSize = 20.sp, color = Palette.Text) }
            Text(
                "الأصدقاء",
                style = MaterialTheme.typography.headlineMedium,
                color = Palette.Text,
                modifier = Modifier.weight(1f).padding(start = 12.dp)
            )
            CoinPill(app.balance)
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Your own username: the thing a friend types to add you.
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(14.dp)
                ) {
                    Column {
                        Text("اليوزر بتاعك", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim)
                        RowSpacer(4)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(app.name.ifBlank { "لسه من غير يوزر" },
                                style = MaterialTheme.typography.titleLarge, color = Palette.Gold, fontWeight = FontWeight.Black)
                            if (app.name.isNotBlank()) {
                                Spacer(Modifier.width(8.dp))
                                CopyChip(app.name, size = 15)
                            }
                        }
                        if (app.myPlayerId.isNotBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(app.myPlayerId, style = MaterialTheme.typography.titleLarge, color = Palette.Gold,
                                    fontWeight = FontWeight.Black, letterSpacing = 2.sp)
                                Spacer(Modifier.width(8.dp))
                                CopyChip(app.myPlayerId, size = 15)
                            }
                        }
                    }
                }
            }

            // Search first: results come back as people, with their picture and an add button.
            item {
                Field(app.searchQuery, { app.searchPlayers(it) }, "ابحث عن صاحبك بالاسم")
            }
            if (app.searchQuery.trim().length >= 2) {
                if (app.searchResults.isEmpty()) {
                    item {
                        Text(
                            if (app.searched) "مفيش حد بالاسم ده." else "بندور…",
                            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                } else {
                    // the owner's register shows everyone; an ordinary search keeps its short list
                    val shown = if (app.searchResults.any { it.admin }) app.searchResults
                                else app.searchResults.take(6)
                    items(shown, key = { "hit-" + it.id }) { hit ->
                        SearchRow(hit, app.busy) { app.addFriendById(hit.id) }
                    }
                }
            }

            item {
                Text(
                    if (app.dailyAvailable)
                        "معاك النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069، وبتتاخد أول ما تفتح اللعبة"
                    else
                        "خدت النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069، والباقي بعد نص الليل بتوقيت القاهرة.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
                )
            }

            item { ErrorBanner(app.error) { app.clearError() } }

            app.friendNote?.let { note ->
                item {
                    Box(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Palette.Mint.copy(alpha = 0.16f)).padding(12.dp)
                    ) { Text(note, color = Palette.Mint, style = MaterialTheme.typography.bodyMedium) }
                }
            }

            if (app.friendRequests.isNotEmpty()) {
                item { SectionTitle("طلبات صداقة (${arabicNum(app.friendRequests.size)})") }
                items(app.friendRequests, key = { "req-" + it.id }) { r ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(Palette.Surface).padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(r.name, r.name.length, 34, url = r.avatar)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(r.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                            if (!r.playerId.isNullOrBlank()) {
                                Text(r.playerId, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                            }
                        }
                        Text("أضفه", style = MaterialTheme.typography.labelMedium, color = Palette.Mint,
                            fontWeight = FontWeight.Black,
                            modifier = Modifier.clickable(enabled = !app.busy) { app.addFriendById(r.id) }.padding(6.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("تجاهل", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
                            modifier = Modifier.clickable(enabled = !app.busy) { app.ignoreFriend(r.id) }.padding(6.dp))
                    }
                }
            }

            // Send to one friend, or select all and send to everyone in one go.
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("الأصدقاء (${arabicNum(app.friends.size)})", style = MaterialTheme.typography.titleMedium,
                        color = Palette.Text, modifier = Modifier.weight(1f))
                    Text(
                        if (app.selectedFriends.isEmpty()) "اختار الكل" else "إلغاء التحديد",
                        style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                        modifier = Modifier.clickable {
                            if (app.selectedFriends.isEmpty()) app.selectAllFriends() else app.clearFriendSelection()
                        }.padding(6.dp)
                    )
                }
            }
            if (app.selectedFriends.isNotEmpty()) {
                item {
                    PrimaryButton(
                        "ابعت ${arabicNum(app.friendSendAmount)} \u2066Coin\u2069 لـ ${arabicNum(app.selectedFriends.size)}",
                        enabled = !app.busy,
                        color = Palette.Gold
                    ) { app.sendCoins() }
                }
            }

            if (app.friends.isEmpty()) {
                item {
                    Text(
                        if (app.friendsLoaded) "لسه مفيش أصدقاء. اكتب يوزر صاحبك فوق وضيفه."
                        else "بنجيب القايمة…",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 14.dp)
                    )
                }
            } else {
                items(app.friends, key = { "friend-" + it.id }) { f ->
                    FriendRow(
                        f = f,
                        selected = f.id in app.selectedFriends,
                        busy = app.busy,
                        onSelect = { app.toggleFriend(f.id) },
                        onSend = { app.sendCoinsTo(f.id) },
                        onRemove = { app.removeFriend(f.id) },
                        onBlock = { app.blockFriend(f.id) }
                    )
                }
            }

            if (app.blockedFriends.isNotEmpty()) {
                item { SectionTitle("محجوبين") }
                items(app.blockedFriends, key = { "blocked-" + it.id }) { b ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(Palette.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(b.name, style = MaterialTheme.typography.titleMedium, color = Palette.TextDim,
                            modifier = Modifier.weight(1f))
                        Text("فك البلوك", style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                            modifier = Modifier.clickable(enabled = !app.busy) { app.unblockFriend(b.id) }.padding(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendRow(
    f: Friend,
    selected: Boolean,
    busy: Boolean,
    onSelect: () -> Unit,
    onSend: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).clickable(enabled = !busy) { onSelect() }
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(24.dp).clip(CircleShape)
                .background(if (selected) Palette.Gold else Color.Transparent)
                .border(2.dp, if (selected) Palette.Gold else Palette.SurfaceHi, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Text("✓", color = Palette.BgDeep, fontSize = 13.sp, fontWeight = FontWeight.Black)
        }
        Spacer(Modifier.width(10.dp))
        Avatar(f.name, f.name.length, 38, url = f.avatar)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(f.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(6.dp))
                CopyChip(f.name, size = 12)
            }
            // The ID has this line to itself, so it shows in full beside its copy mark
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    f.playerId ?: if (f.canSend) "تقدر تبعتله النهاردة" else "استلم الكوينز النهاردة",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 1,
                    softWrap = false, fontSize = 12.sp,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!f.playerId.isNullOrBlank()) {
                    Spacer(Modifier.width(4.dp))
                    CopyChip(f.playerId, size = 12)
                }
            }
        }
        Spacer(Modifier.width(8.dp))
        // Coins on top, and the two actions on their own line under it
        Column(horizontalAlignment = Alignment.End) {
            if (f.canSend) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.clip(RoundedCornerShape(12.dp))
                        .background(Palette.Gold.copy(alpha = 0.18f))
                        .clickable(enabled = !busy) { onSend() }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    CoinIcon(14)
                    Spacer(Modifier.width(4.dp))
                    Text("٢٠", color = Palette.Gold, style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Black)
                }
            } else {
                Text("استلم النهاردة", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
                    maxLines = 1)
            }
            RowSpacer(4)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("امسح", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
                    modifier = Modifier.clickable(enabled = !busy) { onRemove() }.padding(4.dp))
                Spacer(Modifier.width(6.dp))
                Text("بلوك", style = MaterialTheme.typography.labelMedium, color = Palette.Danger,
                    modifier = Modifier.clickable(enabled = !busy) { onBlock() }.padding(4.dp))
            }
        }
    }
}

/** One search result: who they are, and where you already stand with them. */
@Composable
private fun SearchRow(hit: PlayerHit, busy: Boolean, onAdd: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(hit.name, hit.name.length, 38, url = hit.avatar)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(hit.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
            if (!hit.playerId.isNullOrBlank()) {
                Text(hit.playerId, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
        }
        val (label, tint) = when {
            hit.blocked -> "محجوب" to Palette.Danger
            hit.isFriend -> "صديق ✓" to Palette.Mint
            hit.requested -> "طلب مرسل" to Palette.TextDim
            else -> "أضف" to Palette.Gold
        }
        Box(
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f))
                .clickable(enabled = !busy && !hit.blocked && !hit.isFriend && !hit.requested) { onAdd() }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = tint, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black) }
    }
}
