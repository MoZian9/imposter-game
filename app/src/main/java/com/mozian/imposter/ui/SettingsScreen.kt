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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.ui.text.font.FontWeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Close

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
                   previewDiscoverable: Boolean? = null,
                   previewMethods: List<String>? = null,
                   previewPassword: Boolean = false,
                   previewPasswordText: String = "",
                   previewDialog: String? = null,
                   onDone: () -> Unit) {
    // A small stack, so every back press takes exactly one step: settings -> account -> about ->
    // terms, and each arrow (or the phone's own back) walks that path back one screen at a time.
    var stack by remember { mutableStateOf(listOf<String?>(previewPage ?: app.settingsStartPage)) }
    // the profile's shortcut is good for one opening only: the gear always lands on the list
    LaunchedEffect(Unit) { app.settingsStartPage = null }
    val page = stack.lastOrNull()
    val go: (String?) -> Unit = { stack = stack + it }
    val back: () -> Unit = { if (stack.size > 1) stack = stack.dropLast(1) else onDone() }
    androidx.activity.compose.BackHandler(enabled = stack.size > 1) { back() }
    val ctx = LocalContext.current

    when (page) {
        null -> SettingsHome(
            app = app, preview = preview, scrollState = scrollState,
            previewNotifAllowed = previewNotifAllowed, startDialog = previewDialog, onDone = onDone,
            open = go)
        "account" -> AccountPage(app, preview, previewMethods, previewPassword, previewPasswordText,
            rememberScrollState()) { back() }
        "sounds" -> SoundsPage(app, rememberScrollState()) { back() }
        "notifications" -> NotificationsPage(app, preview, previewNotifAllowed, rememberScrollState()) { back() }
        "updates" -> UpdatesPage(app, rememberScrollState()) { back() }
        "privacy" -> PrivacyPage(app, preview, rememberScrollState(), previewDiscoverable) { back() }
        "about" -> AboutPage(rememberScrollState(), open = go) { back() }
        "terms" -> TermsPage(rememberScrollState()) { back() }
        "help" -> HelpPage(app, rememberScrollState()) { back() }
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
        ScreenHeader("الإعدادات", onBack = { onDone() }, titleStyle = MaterialTheme.typography.headlineLarge,
            enabled = !app.nameBlocked)
        RowSpacer(18)
        SectionRow("الحساب", "الاسم، الصورة، رقم اللاعب، الباسورد") { open("account") }
        RowSpacer(8)
        SectionRow("الأصوات", if (app.soundsOn) "مفتوحة" else "مقفولة") { open("sounds") }
        RowSpacer(8)
        SectionRow("الإشعارات", "إشعارات صاحبك فاتح، وإعدادات التليفون") { open("notifications") }
        RowSpacer(8)
        SectionRow("الخصوصية", "مين يبعتلك دعوة، ومين يلاقيك في البحث") { open("privacy") }
        RowSpacer(8)
        SectionRow("التحديثات", "النسخة الحالية ${appVersion(LocalContext.current)}") { open("updates") }
        RowSpacer(8)
        // the panel exists only for an admin: hidden entirely for everyone else, not greyed out
        if (app.isAdmin) {
            SectionRow("لوحة الأدمن", "الكوينز، الإشعارات، التوثيق، السجل",
                tint = Palette.Gold) { app.adminOpen = true }
            RowSpacer(8)
        }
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
/**
 * The version of the build that is actually installed, read from the phone itself. BuildConfig says
 * the same thing, but this cannot drift from the package that is running.
 */
fun appVersion(ctx: android.content.Context): String =
    runCatching {
        ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: com.mozian.imposter.BuildConfig.VERSION_NAME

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
        // Drawn, not typed: the "‹" character is mirrored by the bidi algorithm in an RTL row and
        // came out pointing the other way. An icon keeps the direction it was drawn with.
        Icon(
            imageVector = androidx.compose.material.icons.Icons.Filled.ChevronLeft,
            contentDescription = null,
            tint = Palette.TextDim,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun PageHeader(title: String, onBack: () -> Unit) {
    ScreenHeader(title, onBack)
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
private fun AccountPage(app: AppState, preview: Boolean, previewMethods: List<String>?,
                        previewPassword: Boolean, previewPasswordText: String,
                        scrollState: ScrollState, onBack: () -> Unit) {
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
    // Which ways in this account already has. Read from the server, never guessed from the app.
    val ctx = LocalContext.current
    var methods by remember { mutableStateOf<List<String>?>(previewMethods) }
    var showPassword by remember { mutableStateOf(previewPassword) }
    var newPass by remember { mutableStateOf(previewPasswordText) }
    var current by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (!preview) {
            // The server says what actually works: a password is a password even when the account
            // was made with Google, which the identities list alone cannot tell.
            val m = withContext(Dispatchers.IO) {
                runCatching { app.api.rpc("imp_signin_methods", JSONObject()) }.getOrNull()
            }
            if (m != null) {
                val out = ArrayList<String>()
                if (m.optBoolean("password", false)) out.add("email")
                if (m.optBoolean("google", false)) out.add("google")
                methods = out
            }
        }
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
                GenderChip(label, gender == k) { gender = k }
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
        RowSpacer(22)
        Text("طرق الدخول", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(4)
        Text(Say.g("أي طريقة مربوطة تقدر تدخل بيها على نفس الحساب ده.",
                    "أي طريقة مربوطة تقدري تدخلي بيها على نفس الحساب ده."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        val linked = methods
        if (linked != null) {
            MethodRow("الإيميل والباسورد", linked.contains("email"))
            RowSpacer(6)
            MethodRow("جوجل", linked.contains("google"))
            RowSpacer(10)
            if (!linked.contains("google")) {
                GhostButton(Say.g("اربط جوجل بالحساب ده", "اربطي جوجل بالحساب ده")) { app.linkGoogle(ctx) }
                RowSpacer(8)
            }
            // Only an account without a password is offered one here. Changing an existing one
            // lives in the password section below, so nobody thinks they are adding a new way in.
            if (!linked.contains("email")) {
                GhostButton(Say.g("حدد باسورد للدخول من غير جوجل", "حددي باسورد للدخول من غير جوجل")) { app.clearError(); showPassword = true }
                RowSpacer(8)
            }
        }
        RowSpacer(14)
        Text("كلمة السر", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text(
            if (methods?.contains("email") == true)
                Say.g("غيّر باسوردك من غير كود على الإيميل: اكتب الحالي والجديد.",
                      "غيّري باسوردك من غير كود على الإيميل: اكتبي الحالي والجديد.")
            else Say.g("مفيش باسورد على الحساب ده. حدد واحد عشان تدخل من غير جوجل.",
                       "مفيش باسورد على الحساب ده. حددي واحد عشان تدخلي من غير جوجل."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        GhostButton(if (methods?.contains("email") == true) Say.g("غيّر الباسورد", "غيّري الباسورد")
            else Say.g("حدد باسورد", "حددي باسورد")) {
            app.clearError(); showPassword = true
        }
        RowSpacer(14)
        // The fingerprint is a way in, not a privacy choice, so it lives here and only on a phone
        // that actually has one enrolled. Turning it on stores the session behind the Keystore.
        val bioCtx = LocalContext.current
        // the player's own choice, read back from the phone: off stays off after a restart
        var bioOn by remember { mutableStateOf(com.mozian.imposter.data.Biometric.enabled(bioCtx)) }
        var bioNote by remember { mutableStateOf<String?>(null) }
        if (com.mozian.imposter.data.Biometric.supported(bioCtx)) {
            SwitchRow("الدخول بالبصمة", bioOn,
                subtitle = Say.g("تفتح اللعبة ببصمة إيدك بدل ما تكتب الباسورد كل مرة.",
                    "تفتحي اللعبة ببصمة إيدك بدل ما تكتبي الباسورد كل مرة.")) { on ->
                bioNote = null
                if (on) {
                    com.mozian.imposter.data.Biometric.setEnabled(bioCtx, true)
                    com.mozian.imposter.data.Biometric.remember(bioCtx, app.api.savedRefreshToken)
                    // nothing stored means there is no session on this phone to unlock: the switch
                    // goes back off rather than promising a button that will not be there
                    bioOn = com.mozian.imposter.data.Biometric.usable(bioCtx)
                    if (!bioOn) {
                        com.mozian.imposter.data.Biometric.setEnabled(bioCtx, false)
                        bioNote = Say.g("مفيش جلسة محفوظة على الجهاز ده. سجّل دخول بالإيميل والباسورد الأول، وبعدها شغّلها.",
                            "مفيش جلسة محفوظة على الجهاز ده. سجّلي دخول بالإيميل والباسورد الأول، وبعدها شغّليها.")
                    }
                } else {
                    com.mozian.imposter.data.Biometric.setEnabled(bioCtx, false)
                    bioOn = false
                }
            }
            if (bioNote != null) {
                RowSpacer(6)
                Text(bioNote!!, style = MaterialTheme.typography.bodyMedium, color = Palette.Amber)
            }
            RowSpacer(14)
        }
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
    if (showPassword) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { if (!app.busy) showPassword = false }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(26.dp))
                    .background(Palette.Surface).padding(20.dp)
            ) {
                Text(if (methods?.contains("email") == true) Say.g("غيّر الباسورد", "غيّري الباسورد")
                    else Say.g("حدد باسورد", "حددي باسورد"),
                    style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
                RowSpacer(8)
                Text(Say.g("بعد كده تقدر تدخل بنفس الإيميل والباسورد، أو بجوجل، على نفس الحساب.",
                    "بعد كده تقدري تدخلي بنفس الإيميل والباسورد، أو بجوجل، على نفس الحساب."),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                RowSpacer(12)
                if (methods?.contains("email") == true) {
                    Field(current, { current = it }, "الباسورد الحالي", password = true, eye = true,
                        autofill = "password")
                    RowSpacer(12)
                }
                Field(newPass, { newPass = it }, "الباسورد الجديد", password = true, eye = true,
                    eyeOpen = previewPasswordText.isNotEmpty(), autofill = "newpassword")
                RowSpacer(12)
                ErrorBanner(app.error) { app.clearError() }
                val needCurrent = methods?.contains("email") == true
                PrimaryButton(if (app.busy) "بنحفظ…" else "احفظ الباسورد",
                    enabled = !app.busy && newPass.length >= 6 && (!needCurrent || current.isNotBlank())) {
                    app.changePasswordNow(if (needCurrent) current else "", newPass) {
                        showPassword = false; newPass = ""
                        methods = methods?.let { if (it.contains("email")) it else it + "email" }
                    }
                }
                RowSpacer(8)
                GhostButton("إلغاء") { showPassword = false }
            }
        }
    }
}

/** One way into the account, with a tick when it is already set up. */
@Composable
private fun MethodRow(label: String, on: Boolean) {
    // A real icon, not a typed tick or dash: a character sits on the baseline, hugs the word and
    // in an RTL row it can even be mirrored. The circle says "linked" from across the screen.
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (on) Icons.Filled.CheckCircle
            else Icons.Filled.Close,
            contentDescription = if (on) "مربوط" else "مش مربوط",
            tint = if (on) Palette.Mint else Palette.TextDim,
            modifier = Modifier.size(if (on) 22.dp else 19.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge,
            color = if (on) Palette.Text else Palette.TextDim)
    }
}

/**
 * One of the two answers for "النوع". The chosen one is the app's own yellow, filled, with a tick
 * and dark text: at a glance there is exactly one selected, and it is the same yellow as the ring
 * around the avatar so it reads as "this is you".
 */
@Composable
private fun GenderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (selected) Palette.Gold else Palette.Surface)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Palette.BgDeep,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(7.dp))
        }
        Text(
            label,
            color = if (selected) Palette.BgDeep else Palette.TextDim,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Black else FontWeight.Medium
        )
    }
}

@Composable
private fun SoundsPage(app: AppState, scrollState: ScrollState, onBack: () -> Unit) {
    PageShell(scrollState, "الأصوات", onBack) {
        Text("أصوات الروم والأحداث. نفس الإعداد اللي جوه الروم، مفتوح هنا يفتح هناك.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(10)
        SwitchRow("الأصوات", app.soundsOn) { app.setSounds(it) }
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
        Text(Say.g("لما صاحبك يفتح اللعبة وإنت قافل، يوصلك إشعار بيه. الإعداد ده على حسابك، فبيشتغل على أي تليفون.",
                "لما صاحبك يفتح اللعبة وإنتي قافلة، يوصلكي إشعار بيه. الإعداد ده على حسابك، فبيشتغل على أي تليفون."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        SwitchRow("إشعارات لما صاحبك يفتح", friendOnlineNotif) { setFriendOnlineNotif(it) }
        RowSpacer(22)
        Text("إشعارات التليفون", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
        RowSpacer(4)
        Text(
            if (notifAllowed) "الإشعارات مفتوحة. الهدايا والدعوات بتوصلك حتى والتطبيق مقفول."
            else Say.g("الإشعارات مقفولة. افتحها عشان الهدايا والدعوات توصلك.",
                       "الإشعارات مقفولة. افتحيها عشان الهدايا والدعوات توصلكي."),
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
            GhostButton(Say.g("افتح إعدادات الإشعارات", "افتحي إعدادات الإشعارات")) { Notices.openSettings(ctx) }
        }
    }
}

@Composable
private fun PrivacyPage(app: AppState, preview: Boolean, scrollState: ScrollState,
                        previewDiscoverable: Boolean?, onBack: () -> Unit) {
    var invite by remember { mutableStateOf("all") }
    var discoverable by remember { mutableStateOf(previewDiscoverable ?: true) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        if (!preview) {
            val o = withContext(Dispatchers.IO) {
                runCatching { app.api.rpc("imp_privacy", JSONObject()) }.getOrNull()
            }
            if (o != null) {
                invite = o.optString("invite_policy", "all")
                discoverable = o.optBoolean("discoverable", true)
            }
        }
    }
    // Both choices live on the account, so they follow him to any phone, and the server is what
    // enforces them: the search and the invite call check them before they answer.
    val save: (String, Boolean) -> Unit = { policy, found ->
        invite = policy; discoverable = found
        if (!preview) scope.launch(Dispatchers.IO) {
            runCatching {
                app.api.rpc("imp_privacy_set",
                    JSONObject().put("p_invite_policy", policy).put("p_discoverable", found))
            }
        }
    }
    PageShell(scrollState, "الخصوصية", onBack) {
        Text("مين يقدر يبعتلك دعوة للروم", style = MaterialTheme.typography.titleMedium, color = Palette.Text)
        RowSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf("all" to "الكل", "friends" to "الأصدقاء بس", "none" to "محدش").forEach { (k, label) ->
                Box(modifier = Modifier.clickable { save(k, discoverable) }) {
                    Pill(label, if (invite == k) Palette.Gold else Palette.TextDim)
                }
            }
        }
        RowSpacer(22)
        // the switch says what it does: on = hidden. The server stores the positive form
        // (discoverable), so the two are flipped here and nowhere else.
        SwitchRow("إخفاء اسمك من البحث", !discoverable,
            subtitle = "لو شغّلتها، اسمك ورقمك مش هيظهروا في بحث حد.") { hidden -> save(invite, !hidden) }
    }
}

@Composable
private fun UpdatesPage(app: AppState, scrollState: ScrollState, onBack: () -> Unit) {
    PageShell(scrollState, "التحديثات", onBack) {
        Text("النسخة الحالية: ${appVersion(LocalContext.current)}",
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
                else -> Say.g("إنت على أحدث نسخة.", "إنتي على أحدث نسخة.")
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
private fun AboutPage(scrollState: ScrollState, open: (String) -> Unit, onBack: () -> Unit) {
    PageShell(scrollState, "عن اللعبة", onBack) {
        Text("Imposter", style = MaterialTheme.typography.headlineLarge, color = Palette.Gold)
        RowSpacer(6)
        Text("النسخة ${appVersion(LocalContext.current)}",
            style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
        RowSpacer(14)
        if (legalText(LocalContext.current).isNotEmpty()) {
            RowSpacer(22)
            SectionRow("الشروط وسياسة الخصوصية", "اقرأها في أي وقت") { open("terms") }
        }
    }
}

/**
 * The terms and the privacy policy, as the owner writes them: the text is one file in the app
 * (`res/raw/terms.txt`). While that file is empty the row does not appear at all, so there is
 * never a screen with nothing in it.
 */
fun legalText(ctx: android.content.Context): String =
    runCatching { ctx.resources.openRawResource(com.mozian.imposter.R.raw.terms)
        .bufferedReader().use { it.readText() }.trim() }.getOrDefault("")

@Composable
private fun TermsBody(text: String) {
    val lines = text.split("\n")
    lines.forEachIndexed { i, raw ->
        val line = raw.trimEnd()
        if (line.isBlank()) {
            RowSpacer(8)
        } else if (i == 0) {
            Text(line, style = MaterialTheme.typography.headlineMedium, color = Palette.Text)
            RowSpacer(6)
        } else {
            Text(line, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        }
    }
}

@Composable
private fun TermsPage(scrollState: ScrollState, onBack: () -> Unit) {
    val text = legalText(LocalContext.current)
    PageShell(scrollState, "الشروط وسياسة الخصوصية", onBack) {
        TermsBody(text)
    }
}

/**
 * The same text for someone who has not made an account yet: the sign-up screen opens it here,
 * so the terms can be read before playing anything.
 */
@Composable
fun TermsDialog(close: () -> Unit) {
    val text = legalText(LocalContext.current)
    androidx.compose.ui.window.Dialog(onDismissRequest = { close() },
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding()
                .navigationBarsPadding().padding(20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                        .background(Palette.Surface).clickable { close() },
                    contentAlignment = Alignment.Center
                ) { Text("→", color = Palette.Text, fontSize = 20.sp) }
                Text("الشروط وسياسة الخصوصية", style = MaterialTheme.typography.headlineMedium,
                    color = Palette.Text, modifier = Modifier.padding(start = 12.dp))
            }
            RowSpacer(14)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) { TermsBody(text) }
        }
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
        Text(Say.g("هتخرج من حسابك على الجهاز ده. حسابك وكوينزك وأصحابك هيفضلوا زي ما هم، وتقدر تدخل تاني بنفس الإيميل.",
                "هتخرجي من حسابك على الجهاز ده. حسابك وكوينزك وأصحابك هيفضلوا زي ما هم، وتقدري تدخلي تاني بنفس الإيميل."),
            style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
        RowSpacer(16)
        PrimaryButton(Say.g("نعم، اخرج", "نعم، اخرجي"), color = Palette.CrimsonDeep, contentColor = Palette.Text) { confirm() }
        RowSpacer(8)
        GhostButton("لا، رجّعني") { close() }
    }
}
