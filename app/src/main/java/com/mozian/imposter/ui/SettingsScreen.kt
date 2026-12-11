package com.mozian.imposter.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mozian.imposter.data.Notices
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Settings, as a short list of sections rather than one long page. Each row opens its own screen;
 * deleting the account and signing out ask straight away, because those two are one tap from the
 * end of the account and never deserve a quiet corner of a scrolling page.
 */
@Composable
fun SettingsScreen(app: AppState, preview: Boolean = false,
                   scrollState: ScrollState = rememberScrollState(),
                   previewNotifAllowed: Boolean? = null,
                   previewPage: String? = null,
                   previewDialog: String? = null,
                   onDone: () -> Unit) {
    var page by remember { mutableStateOf<String?>(previewPage) }
    val ctx = LocalContext.current

    when (page) {
        null -> SettingsHome(
            app = app, preview = preview, scrollState = scrollState,
            previewNotifAllowed = previewNotifAllowed, startDialog = previewDialog, onDone = onDone,
            open = { page = it })
        "account" -> AccountPage(app, preview, rememberScrollState()) { page = null }
        "sounds" -> SoundsPage(app, rememberScrollState()) { page = null }
        "notifications" -> NotificationsPage(app, preview, previewNotifAllowed, rememberScrollState()) { page = null }
        "updates" -> UpdatesPage(app, rememberScrollState()) { page = null }
        "about" -> AboutPage(rememberScrollState()) { page = null }
        "help" -> HelpPage(app, rememberScrollState()) { page = null }
    }
}

@Composable
private fun SettingsHome(app: AppState, preview: Boolean, scrollState: ScrollState,
                         previewNotifAllowed: Boolean?, startDialog: String?, onDone: () -> Unit,
                         open: (String) -> Unit) {
    var showDelete by remember { mutableStateOf(startDialog == "delete") }
    var showLogout by remember { mutableStateOf(startDialog == "logout") }
    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(scrollState).padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface)
                    .clickable(enabled = !app.nameBlocked) { onDone() },
                contentAlignment = Alignment.Center
            ) { Text("→", color = if (app.nameBlocked) Palette.TextDim else Palette.Text, fontSize = 20.sp) }
            Text(
                "الإعدادات",
                style = MaterialTheme.typography.headlineLarge, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        RowSpacer(18)
        SectionRow("الحساب", "الاسم، الصورة، رقم اللاعب، الباسورد") { open("account") }
        RowSpacer(8)
        SectionRow("الأصوات", if (app.soundsOn) "مفتوحة" else "مقفولة") { open("sounds") }
        RowSpacer(8)
        SectionRow("الإشعارات", "إشعارات صاحبك فاتح، وإعدادات التليفون") { open("notifications") }
        RowSpacer(8)
        SectionRow("التحديثات", "النسخة الحالية ${com.mozian.imposter.BuildConfig.VERSION_NAME}") { open("updates") }
        RowSpacer(8)
        SectionRow("عن اللعبة", "الإصدار ومين عملها") { open("about") }
        RowSpacer(8)
        SectionRow("مساعدة", "اتصل بالمطور") { open("help") }
        RowSpacer(8)
        SectionRow("حذف الحساب", "بيمسح كل حاجة للأبد", tint = Palette.Danger) { app.clearError(); showDelete = true }
        RowSpacer(8)
        SectionRow("تسجيل خروج", "تخرج من حسابك على الجهاز ده", tint = Palette.TextDim) { showLogout = true }
        RowSpacer(24)
        ErrorBanner(app.error) { app.clearError() }
        CreditLine()
    }
    if (showDelete) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { if (!app.busy) showDelete = false }) {
            DeleteAccountSheet(app, close = { showDelete = false })
        }
    }
    if (showLogout) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showLogout = false }) {
            LogoutSheet(close = { showLogout = false }) { showLogout = false; app.signOut() }
        }
    }
}

/** One row of the list: what the section is, and a short word about what is inside it. */
@Composable
private fun SectionRow(title: String, subtitle: String?, tint: Color = Palette.Text, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = tint)
            if (subtitle != null) {
                RowSpacer(2)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
        }
        Text("‹", color = Palette.TextDim, fontSize = 24.sp)
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                .background(Palette.Surface).clickable { onBack() },
            contentAlignment = Alignment.Center
        ) { Text("→", color = Palette.Text, fontSize = 20.sp) }
        Text(title, style = MaterialTheme.typography.headlineMedium, color = Palette.Text,
            modifier = Modifier.padding(start = 12.dp))
    }
}

@Composable
private fun PageShell(scrollState: ScrollState, title: String, onBack: () -> Unit,
                      content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
            .navigationBarsPadding().verticalScroll(scrollState).padding(24.dp)
    ) {
        PageHeader(title, onBack)
        RowSpacer(18)
        content()
        RowSpacer(18)
        CreditLine()
    }
}

@Composable
private fun AccountPage(app: AppState, preview: Boolean, scrollState: ScrollState, onBack: () -> Unit) {
    var name by remember { mutableStateOf(app.name) }
    var gender by remember { mutableStateOf(app.gender) }
    var avatar by remember { mutableStateOf(app.avatar) }
    var saved by remember { mutableStateOf(false) }
    LaunchedEffect(saved) {
        if (saved) { kotlinx.coroutines.delay(5000); saved = false }
    }
    // every change saves itself; nothing here needs a second tap or a password
    LaunchedEffect(name, gender, avatar) {
        kotlinx.coroutines.delay(700)
        if (name.trim().length >= 2) app.saveProfile(name, gender, avatar) { saved = true }
    }
    val picker = if (preview) null else rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.uploadAvatar(uri) { avatar = it }
    }
    PageShell(scrollState, "الحساب", onBack) {
        Text("الاسم", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Field(name, { v ->
            name = v
            if (app.nameBlocked || app.error != null) { app.nameBlocked = false; app.clearError() }
        }, "")
        RowSpacer(18)
        Text("الصورة", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name.ifBlank { "؟" }, 0, size = 56, ring = Palette.Gold, url = avatar)
            RowSpacer(10)
            GhostButton(if (app.busy) "بنرفع…" else Say.g("اختار صورة من الموبايل", "اختاري صورة من الموبايل")) {
                picker?.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            if (avatar != null) {
                RowSpacer(8)
                GhostButton("شيل الصورة") { app.removeAvatar { avatar = null } }
            }
        }
        RowSpacer(18)
        Text("النوع", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("male" to "ولد", "female" to "بنت").forEach { (k, label) ->
                Box(modifier = Modifier.clickable { gender = k }) {
                    Pill(label, if (gender == k) Palette.Gold else Palette.TextDim)
                }
            }
        }
        RowSpacer(18)
        Text("رقم اللاعب", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text("بيدور عليه صحابك عشان يضيفوك.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(app.myPlayerId ?: "—", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(10)
            CopyChip(app.myPlayerId, size = 14)
        }
        RowSpacer(18)
        Text("كلمة السر", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        GhostButton("غيّر الباسورد بكود على الإيميل") { app.clearError(); app.screen = Screen.Reset }
        RowSpacer(14)
        ErrorBanner(app.error) { app.clearError() }
        val saveLabel = when {
            app.busy -> "بنحفظ…"
            saved -> "اتحفظ ✓"
            else -> ""
        }
        if (saveLabel.isNotEmpty()) {
            Text(saveLabel, color = if (saved) Palette.Mint else Palette.TextDim,
                style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun SoundsPage(app: AppState, scrollState: ScrollState, onBack: () -> Unit) {
    PageShell(scrollState, "الأصوات", onBack) {
        Text("أصوات الروم والأحداث. نفس الإعداد اللي جوه الروم، مفتوح هنا يفتح هناك.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(10)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(true to "مفتوحة", false to "مقفولة").forEach { (on, label) ->
                Box(modifier = Modifier.clickable { app.setSounds(on) }) {
                    Pill(label, if (app.soundsOn == on) Palette.Gold else Palette.TextDim)
                }
            }
        }
    }
}

@Composable
private fun NotificationsPage(app: AppState, preview: Boolean, previewNotifAllowed: Boolean?,
                              scrollState: ScrollState, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var notifAllowed by remember {
        mutableStateOf(previewNotifAllowed ?: Notices.allowed(ctx))
    }
    var notifAsked by remember { mutableStateOf(Notices.asked(ctx)) }
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(life) {
        life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            if (previewNotifAllowed == null) {
                notifAllowed = Notices.allowed(ctx)
                notifAsked = Notices.asked(ctx)
            }
        }
    }
    val askNotifications = if (preview) null else rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        Notices.markAsked(ctx)
        notifAsked = true
        notifAllowed = granted
    }
    val scope = rememberCoroutineScope()
    var friendOnlineNotif by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (!preview) {
            val on = withContext(Dispatchers.IO) {
                runCatching { app.api.rpc("imp_push_prefs", JSONObject()).optBoolean("friend_online", true) }
                    .getOrDefault(true)
            }
            friendOnlineNotif = on
        }
    }
    val setFriendOnlineNotif: (Boolean) -> Unit = { on ->
        friendOnlineNotif = on
        if (!preview) scope.launch(Dispatchers.IO) {
            runCatching { app.api.rpc("imp_push_prefs_set", JSONObject().put("p_friend_online", on)) }
        }
    }
    PageShell(scrollState, "الإشعارات", onBack) {
        Text("إشعارات لما صاحبك يفتح", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
        RowSpacer(4)
        Text("لما صاحبك يفتح اللعبة وإنت قافل، يوصلك إشعار بيه. الإعداد ده على حسابك، فبيشتغل على أي تليفون.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(true to "مفتوح", false to "مقفول").forEach { (on, label) ->
                Box(modifier = Modifier.clickable { setFriendOnlineNotif(on) }) {
                    Pill(label, if (friendOnlineNotif == on) Palette.Gold else Palette.TextDim)
                }
            }
        }
        RowSpacer(22)
        Text("إشعارات التليفون", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
        RowSpacer(4)
        Text(
            if (notifAllowed) "الإشعارات مفتوحة. الهدايا والدعوات بتوصلك حتى والتطبيق مقفول."
            else "الإشعارات مقفولة. افتحها عشان الهدايا والدعوات توصلك.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (notifAllowed) Palette.Mint else Palette.Danger
        )
        RowSpacer(8)
        if (!notifAllowed && android.os.Build.VERSION.SDK_INT >= 33 && !notifAsked) {
            GhostButton("اسمح بالإشعارات") {
                askNotifications?.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
            RowSpacer(8)
        }
        if (!notifAllowed) {
            GhostButton("افتح إعدادات الإشعارات") { Notices.openSettings(ctx) }
        }
    }
}

@Composable
private fun UpdatesPage(app: AppState, scrollState: ScrollState, onBack: () -> Unit) {
    PageShell(scrollState, "التحديثات", onBack) {
        Text("النسخة الحالية: ${com.mozian.imposter.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyLarge, color = Palette.Text)
        RowSpacer(10)
        GhostButton(if (!app.updateChecked) Say.g("اتأكد من التحديثات", "اتأكدي من التحديثات")
                    else Say.g("اتأكد تاني", "اتأكدي تاني")) {
            app.clearError(); app.showUpdateCard = true; app.requestUpdateCheck()
        }
        RowSpacer(8)
        Text(
            when {
                !app.updateChecked -> "بندور على أحدث نسخة…"
                app.updateCheckFailed ->
                    Say.g("معرفناش نتأكد من التحديث. اتأكد من النت ودوس اتأكد تاني.",
                          "معرفناش نتأكد من التحديث. اتأكدي من النت ودوسي اتأكدي تاني.")
                app.latestVersion > com.mozian.imposter.BuildConfig.VERSION_CODE ->
                    "فيه نسخة أحدث (${app.latestName})."
                else -> "إنت على أحدث نسخة."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                app.updateCheckFailed -> Palette.Danger
                app.updateChecked && app.latestVersion <= com.mozian.imposter.BuildConfig.VERSION_CODE -> Palette.Mint
                else -> Palette.Gold
            }
        )
    }
}

@Composable
private fun AboutPage(scrollState: ScrollState, onBack: () -> Unit) {
    PageShell(scrollState, "عن اللعبة", onBack) {
        Text("Imposter", style = MaterialTheme.typography.headlineLarge, color = Palette.Gold)
        RowSpacer(6)
        Text("النسخة ${com.mozian.imposter.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
        RowSpacer(14)
        Text("Developed By Zian", style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
    }
}

@Composable
private fun HelpPage(app: AppState, scrollState: ScrollState, onBack: () -> Unit) {
    var showContact by remember { mutableStateOf(false) }
    PageShell(scrollState, "مساعدة", onBack) {
        Text(Say.g("لو عندك مشكلة أو اقتراح، ابعت رسالة لصاحب اللعبة.",
                   "لو عندك مشكلة أو اقتراح، ابعتي رسالة لصاحب اللعبة."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(10)
        GhostButton(Say.g("ابعت رسالة", "ابعتي رسالة")) { app.clearContact(); showContact = true }
    }
    if (showContact) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showContact = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            ContactSheet(app, close = { showContact = false })
        }
    }
}

/** Signing out: yes or no, nothing else to decide. */
@Composable
private fun LogoutSheet(close: () -> Unit, confirm: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(26.dp))
            .background(Palette.Surface).padding(20.dp)
    ) {
        Text("تسجيل الخروج؟", style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
        RowSpacer(10)
        Text("هتخرج من حسابك على الجهاز ده. حسابك وكوينزك وأصحابك هيفضلوا زي ما هم، وتقدر تدخل تاني بنفس الإيميل.",
            style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
        RowSpacer(16)
        PrimaryButton("نعم، اخرج", color = Palette.Crimson) { confirm() }
        RowSpacer(8)
        GhostButton("لا، رجّعني") { close() }
    }
}
