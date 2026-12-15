package com.mozian.imposter.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.R
import com.mozian.imposter.data.Friend
import com.mozian.imposter.data.Sounds
import com.mozian.imposter.data.MyRoom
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
fun FriendsScreen(
    app: AppState,
    listState: LazyListState = rememberLazyListState(),
    previewNameOpen: Boolean = false,
    /** Only for a still capture: opens the first friend's status word, which the dot does on a tap. */
    previewStatusOpen: Boolean = false
) {

    LaunchedEffect(Unit) { if (!app.friendsLoaded) app.loadFriends() }
    // What he typed is not kept: coming back to this screen starts with an empty search.
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { app.clearFriendSearch() }
    }
    // Both sides of a friendship see it without closing the screen: the other player accepting
    // has to show up here on its own.
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(6000)
            if (!app.busy) app.loadFriends()
        }
    }
    // A friend request being answered: someone he had asked shows up in the list for the first time.
    var knownFriends by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(app.friends.map { it.id }) {
        val ids = app.friends.map { it.id }.toSet()
        val known = knownFriends
        if (known == null) knownFriends = ids
        else if (ids.minus(known).isNotEmpty()) { knownFriends = ids; Sounds.play(R.raw.s_friend) }
    }
    // Someone asking to be his friend: a new face in the requests, heard as its own knock.
    var knownRequests by remember { mutableStateOf<Set<String>?>(null) }
    LaunchedEffect(app.friendRequests.map { it.id }) {
        val ids = app.friendRequests.map { it.id }.toSet()
        val known = knownRequests
        if (known == null) knownRequests = ids
        else if (ids.minus(known).isNotEmpty()) { knownRequests = ids; Sounds.play(R.raw.s_request) }
    }
    LaunchedEffect(app.friendNote) {
        if (app.friendNote != null) { delay(5000); app.friendNote = null }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
    ) {
        // No coin pill here: this page is about people, and the balance lives on the home screen
        // and the profile. The header is the same one every other section wears, full width, so
        // the back arrow is the left edge exactly as it is everywhere else.
        Box(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)
        ) {
            ScreenHeader("الأصدقاء", onBack = { app.backToHome() })
        }

        LazyColumn(
            state = listState,
            // weight, not fillMaxSize: the list stops at the bottom of the screen instead of
            // running past it, and the extra bottom padding keeps the last friend clear of the edge.
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 48.dp),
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
                        SearchRow(hit, app.busy, { app.addFriendById(hit.id) },
                                  { app.cancelFriendRequest(hit.id) })
                    }
                }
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
                        Text(Say.g("أضفه", "أضيفيه"), style = MaterialTheme.typography.labelMedium, color = Palette.Mint,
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
                        if (app.selectedFriends.isEmpty()) Say.g("اختار الكل", "اختاري الكل") else "إلغاء التحديد",
                        style = MaterialTheme.typography.labelMedium, color = Palette.Gold,
                        modifier = Modifier.clickable {
                            if (app.selectedFriends.isEmpty()) app.selectAllFriends() else app.clearFriendSelection()
                        }.padding(6.dp)
                    )
                }
            }
            if (app.selectedFriends.isNotEmpty()) {
                item {
                    Column {
                        PrimaryButton(
                            Say.g("ابعت ${arabicNum(app.friendSendAmount)} \u2066Coin\u2069 لـ ${arabicNum(app.selectedFriends.size)}",
                                "ابعتي ${arabicNum(app.friendSendAmount)} \u2066Coin\u2069 لـ ${arabicNum(app.selectedFriends.size)}"),
                            enabled = !app.busy,
                            color = Palette.Gold
                        ) { app.sendCoins() }
                        // The daily limit belongs here, beside the sending itself: it is only a
                        // question at the moment he is about to send, never a standing line in the
                        // middle of the page.
                        RowSpacer(6)
                        Text(
                            if (app.dailyAvailable)
                                Say.g("معاك النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069 للأصدقاء، وبتاخد أول ما تفتح اللعبة.",
                                    "معاكي النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069 للأصدقاء، وبتاخدي أول ما تفتحي اللعبة.")
                            else
                                Say.g("خدت النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069، والباقي بعد نص الليل بتوقيت القاهرة.",
                                    "خدتي النهاردة ${arabicNum(app.friendDailyAmount)} \u2066Coin\u2069، والباقي بعد نص الليل بتوقيت القاهرة."),
                            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
                        )
                    }
                }
            }

            if (app.friends.isEmpty()) {
                item {
                    Text(
                        if (app.friendsLoaded) Say.g("لسه مفيش أصدقاء. اكتب يوزر صاحبك فوق وضيفه.", "لسه مفيش أصدقاء. اكتبي يوزر صاحبك فوق وضيفيه.")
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
                        // no room of his own means no invite button at all, just the status
                        showInvite = app.myRooms.isNotEmpty(),
                        onSelect = { app.toggleFriend(f.id) },
                        onSend = { app.sendCoinsTo(f.id) },
                        onInvite = { app.inviteFriend(f) },
                        onRemove = { app.removeFriend(f.id) },
                        onBlock = { app.blockFriend(f.id) },
                        previewNameOpen = previewNameOpen && f.id == app.friends.firstOrNull()?.id,
                        previewStatusOpen = previewStatusOpen && f.id == app.friends.firstOrNull()?.id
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

    app.invitePickerFor?.let { f ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { if (!app.busy) app.invitePickerFor = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
                InviteRoomPickerSheet(app, f, app.invitePickerRooms) { app.invitePickerFor = null }
            }
        }
    }
}

@Composable
private fun FriendRow(
    f: Friend,
    selected: Boolean,
    busy: Boolean,
    showInvite: Boolean,
    onSelect: () -> Unit,
    onSend: () -> Unit,
    onInvite: () -> Unit,
    onRemove: () -> Unit,
    onBlock: () -> Unit,
    previewNameOpen: Boolean = false,
    previewStatusOpen: Boolean = false
) {
    var nameTaps by remember { mutableStateOf(0) }
    var nameAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    // The full name is its own layer above the game, not a label inside the row, so a long name can
    // never be squeezed by the row and never clipped by the card.
    LaunchedEffect(nameTaps, nameAnchor) {
        if (nameTaps > 0 && nameAnchor != androidx.compose.ui.geometry.Rect.Zero) {
            RevealState.show(f.name, Palette.Text, nameAnchor)
        } else if (previewNameOpen && nameAnchor != androidx.compose.ui.geometry.Rect.Zero) {
            RevealState.show(f.name, Palette.Text, nameAnchor)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // The narrowest phone still has to show a long name in full. Everything that is not the
        // name lives on its own line or in a fixed-width rail, so nothing squeezes it.
        val narrow = maxWidth < 360.dp
        val gap = if (narrow) 6.dp else 12.dp
        Row(
            // Selected or not is the row itself: a gold edge and a warm fill. The old empty ring
            // that sat on the far edge read as a stray circle, so it is gone.
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                .background(if (selected) Palette.Gold.copy(alpha = 0.12f) else Palette.Surface)
                .border(if (selected) 1.5.dp else 0.dp,
                    if (selected) Palette.Gold else Color.Transparent, RoundedCornerShape(18.dp))
                .clickable(enabled = !busy) { onSelect() }
                .padding(start = if (narrow) 10.dp else 12.dp, end = if (narrow) 10.dp else 14.dp,
                    top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Top
        ) {
            // Right to left, the way an Arabic row reads: the face, then who he is, then his
            // status dot right beside the name, then the two actions at the far end.
            Avatar(f.name, f.name.length, if (narrow) 30 else 38, url = f.avatar)
            Spacer(Modifier.width(gap))
            // The name owns this column: name, then the player id, then what can be sent today.
            Column(Modifier.weight(1f).padding(top = 2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // A long name keeps its first word and gets dots; tapping shows the whole name
                    // beside it for three seconds, the same way the status dot shows its word.
                    val words = f.name.trim().split(" ").filter { it.isNotBlank() }
                    val kept = if (words.size > 2) words.first() else words.joinToString(" ")
                    val cut = words.size > 2
                    val nameTap: () -> Unit = { if (cut) nameTaps += 1 }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.onGloballyPositioned { nameAnchor = it.boundsInWindow() }
                    ) {
                        Text(kept, style = MaterialTheme.typography.titleSmall, color = Palette.Text,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                                .clickable(enabled = cut) { nameTap() })
                        if (cut) Text("…", style = MaterialTheme.typography.titleSmall, color = Palette.Text,
                            maxLines = 1, modifier = Modifier.padding(start = 2.dp).clickable { nameTap() })
                        if (f.verified) {
                            Spacer(Modifier.width(4.dp))
                            VerifiedBadge(size = 14.dp)
                        }
                    }
                    if (!narrow) {
                        Spacer(Modifier.width(6.dp))
                        CopyChip(f.name, size = 12)
                    }
                }
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        f.playerId ?: "لاعب",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim, maxLines = 1,
                        softWrap = false, fontSize = if (narrow) 11.sp else 12.sp,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!f.playerId.isNullOrBlank()) {
                        Spacer(Modifier.width(4.dp))
                        CopyChip(f.playerId, size = 12)
                    }
                }
                Spacer(Modifier.height(8.dp))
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
                    Text("استلم الكوينز النهاردة", style = MaterialTheme.typography.labelMedium,
                        color = Palette.TextDim, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(if (narrow) 2.dp else 6.dp))
            // The dot belongs to the person, so it sits right next to the name, not out on the edge
            // with the buttons.
            Box(Modifier.padding(top = 2.dp)) { StatusDot(f.state, busy, openOnStart = previewStatusOpen) }
            Spacer(Modifier.width(if (narrow) 2.dp else 6.dp))
            // A fixed rail: the invite, then the two actions. It never takes room from the name.
            Column(
                modifier = Modifier.width(if (narrow) 58.dp else 72.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (showInvite) {
                    InviteChip(busy, f.inRoom, onInvite)
                    Spacer(Modifier.height(6.dp))
                }
                // Two real buttons, as wide as their own words, and clearly different: removing a
                // friend is quiet and grey, blocking him is the dangerous one and wears red.
                ActionPill(Say.g("امسح", "امسحي"), Palette.TextDim, Palette.SurfaceHi, !busy) { onRemove() }
                Spacer(Modifier.height(5.dp))
                ActionPill("بلوك", Palette.Danger, Palette.Danger.copy(alpha = 0.16f), !busy) { onBlock() }
            }
        }
    }
}

/** A small, tappable pill: as wide as its word, never stretched, and always a button. */
@Composable
fun ActionPill(text: String, color: Color, background: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (enabled) background else background.copy(alpha = 0.5f))
            .clickable(enabled = enabled) { onClick() }
            .padding(horizontal = 12.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1
        )
    }
}

/**
 * Where a friend is, as one coloured dot: green when his game is open, orange when he is sitting in
 * a room, red when he is not in the game. A soft ring and a lit core give it depth, and the in-a-room
 * state pulses slowly so it reads alive. Tapping it shows the word above the row for three seconds
 * and then the label fades on its own, the same reveal the full name uses.
 */
@Composable
fun StatusDot(state: String, busy: Boolean, openOnStart: Boolean = false) {
    val inRoom = state == "room"
    val tint = when (state) {
        "room" -> Palette.InRoom
        "on" -> Palette.Online
        else -> Palette.Offline
    }
    var taps by remember { mutableStateOf(0) }
    var dotAnchor by remember { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    val word = when (state) {
        "room" -> "في روم"
        "on" -> "فاتح اللعبة"
        else -> "قافل"
    }
    LaunchedEffect(taps, dotAnchor) {
        if ((taps > 0 || openOnStart) && dotAnchor != androidx.compose.ui.geometry.Rect.Zero) {
            // beside the dot, level with it: the word belongs to that dot, not to the top of the page
            RevealState.show(word, tint, dotAnchor, beside = true)
        }
    }
    // The pulse belongs to the in-a-room state only; a free friend sits still.
    val pulse = rememberInfiniteTransition(label = "statusDotPulse")
    val pulseAlpha by pulse.animateFloat(
        initialValue = 0.20f, targetValue = 0.80f,
        animationSpec = infiniteRepeatable(tween(1600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "statusDotPulseAlpha"
    )
    val ringAlpha = if (inRoom) pulseAlpha else 0.55f

    Column(horizontalAlignment = Alignment.End) {
        // 48dp of touch area around a 14dp core, so it is easy to hit with a thumb
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .onGloballyPositioned { dotAnchor = it.boundsInWindow() }
                .clickable(enabled = !busy) { taps += 1 },
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(34.dp).background(tint.copy(alpha = ringAlpha * 0.32f), CircleShape))
            Box(Modifier.size(24.dp).border(1.5.dp, tint.copy(alpha = ringAlpha), CircleShape))
            Box(
                Modifier.size(14.dp).background(
                    Brush.linearGradient(listOf(lerp(tint, Color.White, 0.45f), tint)), CircleShape
                )
            )
        }
    }
}

/** The invite chip. Hidden entirely when he has no room to invite into, dimmed when the friend is busy. */
@Composable
private fun InviteChip(busy: Boolean, inRoom: Boolean, onInvite: () -> Unit) {
    Box(
        modifier = Modifier.clip(RoundedCornerShape(10.dp))
            .background(if (inRoom) Palette.SurfaceHi else Palette.Mint.copy(alpha = 0.18f))
            .clickable(enabled = !busy) { onInvite() }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text("دعوة", color = if (inRoom) Palette.TextDim else Palette.Mint,
            style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

/** One search result: who they are, and where you already stand with them. */
@Composable
private fun SearchRow(hit: PlayerHit, busy: Boolean, onAdd: () -> Unit, onCancel: () -> Unit) {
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
            else -> Say.g("أضف", "أضيفي") to Palette.Gold
        }
        // "طلب مرسل" is tappable: the same chip takes the request back, so a request sent by
        // mistake is not a dead end that waits for the other player.
        val action: (() -> Unit)? = when {
            busy || hit.blocked || hit.isFriend -> null
            hit.requested -> onCancel
            else -> onAdd
        }
        Box(
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                .background(tint.copy(alpha = 0.16f))
                .clickable(enabled = action != null) { action?.invoke() }
                .padding(horizontal = 14.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) { Text(label, color = tint, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Black) }
    }
}

/** More than one open room: he picks which one the invite is for. */
@Composable
fun InviteRoomPickerSheet(app: AppState, friend: Friend, rooms: List<MyRoom>, close: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Palette.Surface).padding(20.dp)
    ) {
        Text("تبعت الدعوة على أنهي روم؟", style = MaterialTheme.typography.headlineSmall, color = Palette.Text)
        RowSpacer(8)
        Text("${friend.name} هيشوف اسمك واسم الروم وكوده.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(14)
        rooms.forEach { r ->
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(Palette.SurfaceHi)
                    .clickable(enabled = !app.busy) { app.sendInvite(friend.id, r.id, friend.name) }
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(r.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                    Text("كود \u2066${r.code}\u2069 · ${arabicNum(r.players)} من ${arabicNum(r.maxPlayers)} ${playersNoun(r.maxPlayers)}",
                        style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                }
                Text("دعوة", style = MaterialTheme.typography.labelMedium, color = Palette.Mint,
                    fontWeight = FontWeight.Black)
            }
            RowSpacer(8)
        }
        RowSpacer(6)
        GhostButton("إلغاء") { close() }
    }
}

/** The invite as the friend receives it: who sent it, which room, and the two answers. */
@Composable
fun InviteNotice(app: AppState, invite: com.mozian.imposter.data.Invite) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Palette.SurfaceHi, Palette.Surface)))
                .padding(20.dp)
        ) {
            Text("دعوة لروم", style = MaterialTheme.typography.headlineSmall, color = Palette.Gold)
            RowSpacer(10)
            Text("${invite.fromName} باعتلك دعوة للروم.",
                style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
            RowSpacer(10)
            Text(
                "${invite.roomName} · كود \u2066${invite.roomCode}\u2069 · ${arabicNum(invite.players)} من ${arabicNum(invite.maxPlayers)} ${playersNoun(invite.maxPlayers)}",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
            )
            RowSpacer(16)
            PrimaryButton(if (app.busy) "لحظة…" else "قبول", enabled = !app.busy, color = Palette.Gold) {
                app.answerInvite(invite.id, true)
            }
            RowSpacer(8)
            GhostButton("رفض") { app.answerInvite(invite.id, false) }
        }
    }
}
