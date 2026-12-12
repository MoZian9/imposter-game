package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import org.json.JSONObject

/**
 * The admin panel. Every screen here is a view over one server entry point: the app sends an
 * action, the server checks the admin table itself and writes the log line. Nothing on this side
 * decides who may do what.
 *
 * The pages are listed in [ADMIN_PAGES]; adding a new power later is one entry here and one branch
 * in imp_admin_do.
 */

/** One player as the admin sees him: enough to be sure it is the right account before touching it. */
data class AdminPlayer(
    val id: String, val name: String, val playerId: String?, val balance: Int, val verified: Boolean
)

/** One line of the record: who did what, to whom, for what reason, and when. */
data class AdminLogRow(
    val id: Long, val action: String, val admin: String, val target: String,
    val amount: Int?, val reason: String?, val at: String
)

/** The pages of the panel, in the order they appear. */
enum class AdminPage(val title: String, val note: String) {
    Coins("الكوينز", "زوّد أو اخصم من أي لاعب"),
    Announce("الإشعارات", "رسالة لكل اللاعبين"),
    Verify("التوثيق", "علّم حساب أو شيل العلامة"),
    Log("السجل", "كل عملية اتعملت")
}

/** The panel's front door: a short list, not a wall of controls. */
@Composable
fun AdminScreen(app: AppState, preview: Boolean = false, onBack: () -> Unit) {
    var page by remember { mutableStateOf<AdminPage?>(null) }
    when (val p = page) {
        null -> AdminHome(app, preview) { page = it } 
        AdminPage.Coins -> AdminCoins(app, preview, back = { page = null })
        AdminPage.Announce -> AdminAnnounce(app, preview) { page = null }
        AdminPage.Verify -> AdminVerify(app, preview, back = { page = null })
        AdminPage.Log -> AdminLog(app, preview) { page = null }
    }
    if (page == null) {
        // the back arrow on the panel's own front door leaves the panel entirely
        LaunchedEffect(Unit) { }
    }
}

@Composable
private fun AdminHome(app: AppState, preview: Boolean, open: (AdminPage) -> Unit) {
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        ScreenHeader("لوحة الأدمن", onBack = { app.adminOpen = false }, titleStyle = MaterialTheme.typography.headlineLarge)
        RowSpacer(18)
        ADMIN_PAGES.forEach { p ->
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                    .background(Palette.Surface).clickable { open(p) }.padding(16.dp)
            ) {
                Column {
                    Text(p.title, style = MaterialTheme.typography.titleMedium, color = Palette.Text,
                        fontWeight = FontWeight.Black)
                    RowSpacer(3)
                    Text(p.note, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                }
            }
            RowSpacer(10)
        }
        RowSpacer(10)
        CreditLine()
    }
}

/** Search a player by name or by the number he gives his friends. Nothing else is searched. */
@Composable
private fun AdminSearch(app: AppState, preview: Boolean, onPick: (AdminPlayer) -> Unit) {
    var query by remember { mutableStateOf("") }
    Column {
        Field(query, {
            query = it
            if (it.trim().length >= 2) app.adminSearch(it) else app.adminResults = emptyList()
        }, "ابحث بالاسم أو رقم اللاعب", placeholder = "اكتب اسم اللاعب أو رقمه")
        RowSpacer(10)
        if (app.adminResults.isEmpty()) {
            Text(if (query.trim().length >= 2) "مفيش لاعب بالاسم أو الرقم ده." else "اكتب حرفين على الأقل.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        } else {
            app.adminResults.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(Palette.Surface).clickable { onPick(p) }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = Palette.Text)
                            if (p.verified) { Spacer(Modifier.width(5.dp)); VerifiedBadge(size = 14.dp) }
                        }
                        Text(p.playerId ?: "—", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("الرصيد", style = MaterialTheme.typography.labelSmall, color = Palette.TextDim)
                        Text(arabicNum(p.balance), style = MaterialTheme.typography.titleMedium, color = Palette.Gold,
                            fontWeight = FontWeight.Black)
                    }
                }
                RowSpacer(8)
            }
        }
        ErrorBanner(app.error) { app.clearError() }
    }
}

/** Coins: a player, an amount, a reason, and the balance before and after on the confirm card. */
@Composable
private fun AdminCoins(app: AppState, preview: Boolean, back: () -> Unit,
                       startPicked: AdminPlayer? = null) {
    var picked by remember { mutableStateOf(startPicked) }
    var amount by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    val value = AdminRules.amount(amount)

    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        ScreenHeader("الكوينز", onBack = back, titleStyle = MaterialTheme.typography.headlineLarge)
        RowSpacer(16)
        val p = picked
        if (p == null) {
            AdminSearch(app, preview) { picked = it; app.clearError() }
        } else {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Palette.Surface).padding(16.dp)) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(p.name, style = MaterialTheme.typography.titleLarge, color = Palette.Text)
                        if (p.verified) { Spacer(Modifier.width(6.dp)); VerifiedBadge(size = 16.dp) }
                    }
                    Text(p.playerId ?: "—", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                    RowSpacer(6)
                    Text("الرصيد دلوقتي: ${arabicNum(p.balance)}", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
                }
            }
            RowSpacer(14)
            Field(amount, { amount = it.filter { c -> c.isDigit() || c == '-' } }, "المبلغ (بالسالب للخصم)")
            RowSpacer(10)
            Field(reason, { reason = it }, "السبب (اختياري)")
            RowSpacer(14)
            PrimaryButton("راجع وابعت", enabled = AdminRules.canSubmit(value),
                color = Palette.Gold) { confirm = true }
            RowSpacer(8)
            GhostButton("غيّر اللاعب") { picked = null; amount = ""; reason = "" }
            RowSpacer(10)
            ErrorBanner(app.error) { app.clearError() }
            app.adminNote?.let {
                Text(it, color = Palette.Mint, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
    if (confirm && picked != null) {
        val after = AdminRules.after(picked!!.balance, value)
        AdminConfirm(
            title = if (value > 0) "تزويد ${arabicNum(value)}" else "خصم ${arabicNum(-value)}",
            lines = listOf(
                "اللاعب: \u2068${picked!!.name}\u2069",
                "الرصيد قبل: ${arabicNum(picked!!.balance)}",
                "الرصيد بعد: ${arabicNum(after)}"
            ) + if (reason.trim().isEmpty()) emptyList() else listOf("السبب: ${reason.trim()}"),
            enabled = AdminRules.allowed(picked!!.balance, value),
            danger = AdminRules.danger(value),
            warning = if (!AdminRules.allowed(picked!!.balance, value)) "الرصيد ما ينفعش ينزل تحت الصفر." else null,
            onCancel = { confirm = false },
            onGo = {
                confirm = false
                app.adminCoins(picked!!.id, value, reason.trim()) {
                    picked = picked?.copy(balance = after); amount = ""; reason = ""
                }
            }
        )
    }
}

/** The one confirmation card every admin action uses: what will change, and by how much.
 *
 * The button is red only when the action takes something away; giving coins or marking an account
 * is the gold of the rest of the app, so nothing safe wears the colour of a warning.
 */
@Composable
fun AdminConfirmPreview(title: String, lines: List<String>, enabled: Boolean, warning: String?,
                        danger: Boolean = false) =
    AdminConfirm(title, lines, enabled, warning, danger, onCancel = {}, onGo = {})

@Composable
private fun AdminConfirm(title: String, lines: List<String>, enabled: Boolean, warning: String?,
                         danger: Boolean, onCancel: () -> Unit, onGo: () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onCancel) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).padding(20.dp)
        ) {
            Text(title, style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
            RowSpacer(10)
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = Palette.Text); RowSpacer(4) }
            if (warning != null) { RowSpacer(6); Text(warning, color = Palette.Danger, style = MaterialTheme.typography.bodyMedium) }
            RowSpacer(14)
            PrimaryButton("أيوه، نفّذ", enabled = enabled,
                color = if (danger) Palette.CrimsonDeep else Palette.Gold,
                contentColor = if (danger) Palette.Text else Palette.BgDeep) { onGo() }
            RowSpacer(8)
            GhostButton("لا، رجّعني") { onCancel() }
        }
    }
}

/** Verification: the same search, then a switch that turns the mark on or off. */
@Composable
private fun AdminVerify(app: AppState, preview: Boolean, back: () -> Unit,
                        startPicked: AdminPlayer? = null, startReason: String = "") {
    var picked by remember { mutableStateOf(startPicked) }
    var reason by remember { mutableStateOf(startReason) }
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        ScreenHeader("التوثيق", onBack = back, titleStyle = MaterialTheme.typography.headlineLarge)
        RowSpacer(16)
        val p = picked
        if (p == null) {
            AdminSearch(app, preview) { picked = it; app.clearError() }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, style = MaterialTheme.typography.titleLarge, color = Palette.Text)
                if (p.verified) { Spacer(Modifier.width(6.dp)); VerifiedBadge(size = 18.dp) }
            }
            Text(p.playerId ?: "—", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            RowSpacer(12)
            Field(reason, { reason = it }, "السبب (اختياري)")
            RowSpacer(12)
            PrimaryButton(
                if (p.verified) "شيل العلامة" else "علّم الحساب",
                enabled = true,
                color = if (p.verified) Palette.CrimsonDeep else Palette.Gold,
                contentColor = if (p.verified) Palette.Text else Palette.BgDeep
            ) {
                app.adminVerify(p.id, !p.verified, reason.trim()) {
                    picked = p.copy(verified = !p.verified); reason = ""
                }
            }
            RowSpacer(8)
            GhostButton("غيّر اللاعب") { picked = null; reason = "" }
            RowSpacer(10)
            ErrorBanner(app.error) { app.clearError() }
            app.adminNote?.let { Text(it, color = Palette.Mint, style = MaterialTheme.typography.bodyLarge) }
        }
    }
}

/** The broadcast: a title, a body, a confirmation, and the last few that went out. */
@Composable
private fun AdminAnnounce(app: AppState, preview: Boolean, back: () -> Unit) {
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!preview) app.loadAnnouncementsHistory() }
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        ScreenHeader("الإشعارات", onBack = back, titleStyle = MaterialTheme.typography.headlineLarge)
        RowSpacer(16)
        Field(title, { title = it }, "العنوان (اختياري)")
        RowSpacer(10)
        Field(body, { body = it }, "الرسالة")
        RowSpacer(14)
        PrimaryButton("ابعت لكل اللاعبين", enabled = body.trim().isNotEmpty(), color = Palette.Gold) { confirm = true }
        RowSpacer(10)
        ErrorBanner(app.error) { app.clearError() }
        app.adminNote?.let { Text(it, color = Palette.Mint, style = MaterialTheme.typography.bodyLarge); RowSpacer(8) }
        if (app.announcementsHistory.isNotEmpty()) {
            SectionTitle("آخر اللي اتبعت")
            app.announcementsHistory.take(10).forEach { a ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface).padding(12.dp)) {
                    Column {
                        if (!a.title.isNullOrBlank()) Text(a.title, style = MaterialTheme.typography.titleSmall, color = Palette.Gold)
                        Text(a.body, style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
                        RowSpacer(4)
                        Text("${a.by} · شافها ${arabicNum(a.seen)}", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
                    }
                }
                RowSpacer(8)
            }
        }
    }
    if (confirm) {
        AdminConfirm(
            title = "إشعار لكل اللاعبين",
            lines = listOfNotNull(
                title.trim().takeIf { it.isNotEmpty() }?.let { "العنوان: $it" },
                "الرسالة: ${body.trim()}"
            ),
            enabled = true, warning = null, danger = false,
            onCancel = { confirm = false },
            onGo = { confirm = false; app.sendAnnouncement(title.trim(), body.trim()) { title = ""; body = "" } }
        )
    }
}

/** The record, on its own page: newest first, twenty at a time, with a filter by kind. */
@Composable
private fun AdminLog(app: AppState, preview: Boolean, back: () -> Unit) {
    var action by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (!preview) app.loadAdminLog(reset = true, action = null) }
    Column(
        Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().padding(24.dp)
    ) {
        ScreenHeader("السجل", onBack = back, titleStyle = MaterialTheme.typography.headlineLarge)
        RowSpacer(12)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<String?, String>>(
                null to "الكل", "coins" to "كوينز", "verify" to "توثيق", "announce" to "إشعار"
            ).forEach { (k, label) ->
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (action == k) Palette.Gold else Palette.Surface)
                        .clickable { action = k; app.loadAdminLog(reset = true, action = k) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(label, color = if (action == k) Palette.BgDeep else Palette.TextDim,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        RowSpacer(12)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (app.adminLog.isEmpty()) {
                Text("مفيش عمليات لسه.", color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
            }
            app.adminLog.forEach { row ->
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Palette.Surface).padding(12.dp)) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(actionTitle(row.action), color = Palette.Gold, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.weight(1f))
                            Text("\u2068${row.at.take(16).replace('T', ' ')}\u2069", color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                        }
                        RowSpacer(4)
                        Text("\u2068${row.admin}\u2069 " + if (row.admin == row.target) "عملها لنفسه"
                             else "عملها لـ \u2068${row.target}\u2069",
                            color = Palette.Text, style = MaterialTheme.typography.bodyMedium)
                        if (row.amount != null) {
                            Text(if (row.amount > 0) "+${arabicNum(row.amount)}" else "-${arabicNum(-row.amount)}",
                                color = if (row.amount > 0) Palette.Mint else Palette.Danger,
                                style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Black)
                        }
                        if (!row.reason.isNullOrBlank()) {
                            Text(row.reason, color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                RowSpacer(8)
            }
            if (app.adminLogMore) {
                RowSpacer(4)
                GhostButton("هات اللي قبله") { app.loadAdminLog(reset = false, action = action) }
            }
        }
    }
}

private fun actionTitle(a: String) = when (a) {
    "coins" -> "كوينز"
    "verify" -> "توثيق"
    "announce" -> "إشعار"
    else -> a
}

val ADMIN_PAGES = listOf(AdminPage.Coins, AdminPage.Announce, AdminPage.Verify, AdminPage.Log)

/** Only a still capture uses these two: the page as it looks with data already in it. */
@Composable
fun AdminSearchPreview(app: AppState) = AdminSearch(app, preview = true) { }

@Composable
fun AdminLogPreview(app: AppState) = AdminLog(app, preview = true) { }

@Composable
fun AdminVerifyPreview(app: AppState, player: AdminPlayer, reason: String) =
    AdminVerify(app, preview = true, back = {}, startPicked = player, startReason = reason)

@Composable
fun AdminAnnouncePreview(app: AppState) = AdminAnnounce(app, preview = true) { }

@Composable
fun AdminCoinsPreview(app: AppState, player: AdminPlayer) =
    AdminCoins(app, preview = true, back = {}, startPicked = player)

/**
 * The rules the panel checks before it lets a coin action go, kept apart from the screen so they can
 * be tested on the JVM. The server checks the same three things again; this side only keeps the
 * button from inviting a refusal.
 */
object AdminRules {
    fun amount(text: String): Int = text.trim().toIntOrNull() ?: 0
    /** The reason is a note the admin may leave empty; only the amount has to be a real change. */
    fun canSubmit(amount: Int): Boolean = amount != 0
    fun after(balance: Int, amount: Int): Int = balance + amount
    fun allowed(balance: Int, amount: Int): Boolean = after(balance, amount) >= 0
    fun danger(amount: Int): Boolean = amount < 0
}
