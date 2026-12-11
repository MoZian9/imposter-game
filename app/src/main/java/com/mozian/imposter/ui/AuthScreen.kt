package com.mozian.imposter.ui

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mozian.imposter.R
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts

@Composable
fun AuthScreen(app: AppState) {
    var newAccount by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val canSubmit = password.length >= 6 && email.contains("@")

    Box(modifier = Modifier.fillMaxSize().background(Palette.Bg).statusBarsPadding().navigationBarsPadding()) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Wordmark(210) }
            RowSpacer(10)
            // His own line, character for character as he wrote it
            Text("Who Is The Imposter? \uD83D\uDD75\uD83C\uDFFB\u200D\u2642", style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (app.accountDeleted) {
                RowSpacer(14)
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                        .background(Palette.Mint.copy(alpha = 0.14f)).padding(12.dp)
                ) {
                    Text(
                        Say.g("اتمسح حسابك خلاص. لو سجلت تاني بنفس الإيميل، هتبقى حساب جديد من الأول.", "اتمسح حسابك خلاص. لو سجلتي تاني بنفس الإيميل، هتبقى حساب جديد من الأول."),
                        style = MaterialTheme.typography.bodyMedium, color = Palette.Mint
                    )
                }
            }
            RowSpacer(28)

            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .background(Palette.Surface).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TabButton("دخول", !newAccount, Modifier.weight(1f)) { newAccount = false; app.clearError() }
                TabButton("حساب جديد", newAccount, Modifier.weight(1f)) { newAccount = true; app.clearError() }
            }
            RowSpacer(18)

            Field(email, { email = it }, "الإيميل")
            RowSpacer(12)
            Field(password, { password = it }, "الباسورد")
            if (app.needsCode) {
                RowSpacer(12)
                Field(code, { code = it }, "الكود اللي وصلك على الإيميل", paste = true)
                RowSpacer(10)
                PrimaryButton(if (app.busy) "بنأكد…" else "أكّد الحساب", enabled = code.trim().length >= 4 && !app.busy, color = Palette.Gold) {
                    app.clearError()
                    app.confirmSignup(email, code) { code = "" }
                }
            }
            RowSpacer(18)
            ErrorBanner(app.error) { app.clearError() }
            RowSpacer(8)
            PrimaryButton(
                when {
                    app.busy -> "لحظة…"
                    newAccount -> Say.g("اعمل حساب", "اعملي حساب")
                    else -> "دخول"
                },
                enabled = canSubmit && !app.busy,
                color = Palette.Gold
            ) {
                app.clearError()
                if (newAccount) app.signUpEmail(email, password) else app.signInEmail(email, password)
            }
            RowSpacer(14)
            GoogleButton { app.clearError(); app.startGoogleAuth(ctx) }
            RowSpacer(6)
            Box(Modifier.fillMaxWidth().clickable { app.screen = Screen.Reset }.padding(10.dp),
                contentAlignment = Alignment.Center) {
                Text("نسيت كلمة السر؟", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
            }
            RowSpacer(18)
            CreditLine()
        }
    }
}

@Composable
fun TabButton(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier = modifier.height(48.dp).clip(RoundedCornerShape(11.dp))
            .background(if (selected) Palette.Gold else Palette.Surface)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Palette.BgDeep else Palette.TextDim,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false)
    }
}

@Composable
fun SettingsScreen(app: AppState, preview: Boolean = false,
                   scrollState: androidx.compose.foundation.ScrollState = rememberScrollState(),
                   previewNotifAllowed: Boolean? = null,
                   onDone: () -> Unit) {
    var name by remember { mutableStateOf(app.name) }
    var pass by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf(app.gender) }
    var avatar by remember { mutableStateOf(app.avatar) }
    var saved by remember { mutableStateOf(false) }
    var showContact by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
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

    // Notifications: the switch lives in the phone's settings, so the screen reads it again every
    // time he comes back instead of remembering an old answer.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var notifAllowed by remember {
        mutableStateOf(previewNotifAllowed ?: com.mozian.imposter.data.Notices.allowed(ctx))
    }
    var notifAsked by remember { mutableStateOf(com.mozian.imposter.data.Notices.asked(ctx)) }
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(life) {
        life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            if (previewNotifAllowed == null) {
                notifAllowed = com.mozian.imposter.data.Notices.allowed(ctx)
                notifAsked = com.mozian.imposter.data.Notices.asked(ctx)
            }
        }
    }
    val askNotifications = if (preview) null else rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        com.mozian.imposter.data.Notices.markAsked(ctx)
        notifAsked = true
        notifAllowed = granted
    }

    // The switch for "a friend is on" lives on the account, not the phone, so it is read from the
    // server when this screen opens and written straight back when he flips it.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var friendOnlineNotif by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        if (!preview) {
            val on = withContext(Dispatchers.IO) {
                runCatching {
                    app.api.rpc("imp_push_prefs", org.json.JSONObject()).optBoolean("friend_online", true)
                }.getOrDefault(true)
            }
            friendOnlineNotif = on
        }
    }
    val setFriendOnlineNotif: (Boolean) -> Unit = { on ->
        friendOnlineNotif = on
        if (!preview) scope.launch(Dispatchers.IO) {
            runCatching {
                app.api.rpc("imp_push_prefs_set", org.json.JSONObject().put("p_friend_online", on))
            }
        }
    }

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
                if (app.name.isBlank()) "اسمك في اللعب" else "الإعدادات",
                style = MaterialTheme.typography.headlineLarge, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        RowSpacer(18)
        Text("الاسم", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Field(name, { v ->
            name = v
            // the notice goes the moment he types something else, not after another action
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
        RowSpacer(24)
        Text("التحديثات", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text("النسخة الحالية: ${com.mozian.imposter.BuildConfig.VERSION_NAME}",
            style = MaterialTheme.typography.bodyMedium, color = Palette.Text)
        RowSpacer(8)
        GhostButton(if (!app.updateChecked) Say.g("اتأكد من التحديثات", "اتأكدي من التحديثات") else Say.g("اتأكد تاني", "اتأكدي تاني")) {
            app.clearError(); app.showUpdateCard = true; app.requestUpdateCheck()
        }
        RowSpacer(6)
        Text(
            when {
                !app.updateChecked -> "بندور على أحدث نسخة…"
                app.updateCheckFailed ->
                    Say.g("معرفناش نتأكد من التحديث. اتأكد من النت ودوس اتأكد تاني.", "معرفناش نتأكد من التحديث. اتأكدي من النت ودوسي اتأكدي تاني.")
                app.latestVersion > com.mozian.imposter.BuildConfig.VERSION_CODE ->
                    "فيه نسخة أحدث (${app.latestName}). افتح الإعدادات ودوس اتأكد من التحديثات عشان تنزّلها."
                else -> "إنت على أحدث نسخة."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = when {
                app.updateCheckFailed -> Palette.Danger
                app.updateChecked && app.latestVersion <= com.mozian.imposter.BuildConfig.VERSION_CODE -> Palette.Mint
                else -> Palette.Gold
            }
        )
        RowSpacer(24)
        Text("الأصوات", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text("أصوات الروم والأحداث. نفس الإعداد اللي جوه الروم، مفتوح هنا يفتح هناك.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(true to "مفتوحة", false to "مقفولة").forEach { (on, label) ->
                Box(modifier = Modifier.clickable { app.setSounds(on) }) {
                    Pill(label, if (app.soundsOn == on) Palette.Gold else Palette.TextDim)
                }
            }
        }

        RowSpacer(24)
        Text("الإشعارات", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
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
            GhostButton("افتح إعدادات الإشعارات") {
                com.mozian.imposter.data.Notices.openSettings(ctx)
            }
        }
        RowSpacer(24)
        Text("إشعارات لما صاحبك يفتح", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text("لما صاحبك يفتح اللعبة وإنت قافل، يوصلك إشعار بيه.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(true to "مفتوح", false to "مقفول").forEach { (on, label) ->
                Box(modifier = Modifier.clickable { setFriendOnlineNotif(on) }) {
                    Pill(label, if (friendOnlineNotif == on) Palette.Gold else Palette.TextDim)
                }
            }
        }
        RowSpacer(24)
        Text("اتصل بالمطور", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Text(Say.g("لو عندك مشكلة أو اقتراح، ابعت رسالة لصاحب اللعبة.", "لو عندك مشكلة أو اقتراح، ابعتي رسالة لصاحب اللعبة."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        RowSpacer(8)
        GhostButton(Say.g("ابعت رسالة", "ابعتي رسالة")) { app.clearContact(); showContact = true }
        RowSpacer(24)
        Text("تغيير الباسورد", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        GhostButton("غيّر الباسورد بكود على الإيميل") { app.clearError(); app.screen = Screen.Reset }
        RowSpacer(24)
        ErrorBanner(app.error) { app.clearError() }
        val saveLabel = when {
            app.busy -> "بنحفظ…"
            saved -> "اتحفظ ✓"
            else -> ""
        }
        if (saveLabel.isNotEmpty()) {
            Text(
                saveLabel,
                color = if (saved) Palette.Mint else Palette.TextDim,
                style = MaterialTheme.typography.titleMedium
            )
        }
        RowSpacer(10)
        if (!app.nameBlocked) {
            GhostButton("رجوع") { onDone() }
            RowSpacer(10)
            GhostButton("خروج من الحساب") { app.signOut() }
            RowSpacer(24)
            Text("مسح الحساب", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
            RowSpacer(6)
            Text("مسح الحساب بيمسح كل حاجة فيه للأبد، ومفيش رجوع.", style = MaterialTheme.typography.bodyMedium,
                color = Palette.TextDim)
            RowSpacer(8)
            GhostButton("مسح الحساب") { app.clearError(); showDelete = true }
        }
        RowSpacer(18)
        CreditLine()
    }
    if (showDelete) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { if (!app.busy) showDelete = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            DeleteAccountSheet(app, close = { showDelete = false })
        }
    }
    if (showContact) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { showContact = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            ContactSheet(app, close = { showContact = false })
        }
    }
}

/**
 * The last thing between a tap and a deleted account: what goes, and that nothing brings it back.
 */
@Composable
fun DeleteAccountSheet(app: AppState, close: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Palette.Surface).padding(20.dp)
    ) {
        Text("مسح الحساب للأبد؟", style = MaterialTheme.typography.headlineMedium, color = Palette.Crimson)
        RowSpacer(12)
        Text(
            "كل حاجة في الحساب ده هتتمسح خلاص ومش هترجع تاني: اسمك، صورتك، الكوينز، الأصدقاء، وكل روم عملتها.",
            style = MaterialTheme.typography.bodyLarge, color = Palette.Text
        )
        RowSpacer(10)
        Text(
            Say.g("لو سجلت تاني بنفس الإيميل بعد كده، هتبقى حساب جديد من الأول، مش الحساب ده.", "لو سجلتي تاني بنفس الإيميل بعد كده، هتبقى حساب جديد من الأول، مش الحساب ده."),
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim
        )
        RowSpacer(16)
        ErrorBanner(app.error) { app.clearError() }
        PrimaryButton(
            if (app.busy) "بنمسح…" else Say.g("امسح الحساب للأبد", "امسحي الحساب للأبد"),
            enabled = !app.busy, color = Palette.Crimson
        ) { app.deleteAccount() }
        RowSpacer(8)
        GhostButton("إلغاء") { close() }
    }
}
