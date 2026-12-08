package com.mozian.imposter.ui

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
    var byPhone by remember { mutableStateOf(false) }
    var newAccount by remember { mutableStateOf(false) }
    var email by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val canSubmit = password.length >= 6 && (if (byPhone) phone.filter { it.isDigit() }.length >= 8 else email.contains("@"))

    Box(modifier = Modifier.fillMaxSize().background(Palette.Bg)) {
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Wordmark(210) }
            RowSpacer(10)
            Text("كل اللاعبين عارفين الكلمة… إلا واحد", style = MaterialTheme.typography.bodyLarge,
                color = Palette.TextDim, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            RowSpacer(28)

            Row(
                modifier = Modifier.fillMaxWidth().background(Palette.Surface).padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TabButton("دخول", !newAccount) { newAccount = false; app.clearError() }
                TabButton("حساب جديد", newAccount) { newAccount = true; app.clearError() }
            }
            RowSpacer(12)
            Row(
                modifier = Modifier.fillMaxWidth().background(Palette.Surface).padding(4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                TabButton("إيميل", !byPhone) { byPhone = false }
                TabButton("موبايل", byPhone) { byPhone = true }
            }
            RowSpacer(18)

            if (byPhone) {
                Field(phone, { phone = it }, "رقم الموبايل")
            } else {
                Field(email, { email = it }, "الإيميل")
            }
            RowSpacer(12)
            Field(password, { password = it }, "الباسورد")
            RowSpacer(18)
            ErrorBanner(app.error)
            RowSpacer(8)
            PrimaryButton(
                when {
                    app.busy -> "لحظة…"
                    newAccount -> "اعمل حساب"
                    else -> "دخول"
                },
                enabled = canSubmit && !app.busy
            ) {
                app.clearError()
                when {
                    newAccount && byPhone -> app.signUpPhone(phone, password)
                    newAccount -> app.signUpEmail(email, password)
                    byPhone -> app.signInPhone(phone, password)
                    else -> app.signInEmail(email, password)
                }
            }
            RowSpacer(14)
            GoogleButton { app.clearError(); app.startGoogleAuth(ctx) }
            RowSpacer(6)
            Box(Modifier.fillMaxWidth().clickable { app.screen = Screen.Reset }.padding(10.dp),
                contentAlignment = Alignment.Center) {
                Text("نسيت كلمة السر؟", style = MaterialTheme.typography.titleMedium, color = Palette.Gold)
            }
        }
    }
}

@Composable
fun TabButton(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth(0.47f).clip(RoundedCornerShape(12.dp))
            .background(if (selected) Palette.Gold else Palette.Surface)
            .clickable { onClick() }.padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = if (selected) Palette.BgDeep else Palette.TextDim,
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SettingsScreen(app: AppState, onDone: () -> Unit) {
    var name by remember { mutableStateOf(app.name) }
    var pass by remember { mutableStateOf("") }
    var gender by remember { mutableStateOf(app.gender) }
    var avatar by remember { mutableStateOf(app.avatar) }
    var saved by remember { mutableStateOf(false) }
    // every change saves itself; nothing here needs a second tap or a password
    LaunchedEffect(name, gender, avatar) {
        kotlinx.coroutines.delay(700)
        if (name.trim().length >= 2) app.saveProfile(name, gender, avatar) { saved = true }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) app.uploadAvatar(uri) { avatar = it }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface).clickable { onDone() },
                contentAlignment = Alignment.Center
            ) { Text("→", color = Palette.Text, fontSize = 20.sp) }
            Text(
                if (app.name.isBlank()) "اسمك في اللعب" else "الإعدادات",
                style = MaterialTheme.typography.headlineLarge, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        RowSpacer(18)
        Text("الاسم", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Field(name, { name = it }, "")
        RowSpacer(18)
        Text("الصورة", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(8)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(name.ifBlank { "؟" }, 0, size = 56, ring = Palette.Gold, url = avatar)
            RowSpacer(10)
            GhostButton(if (app.busy) "بنرفع…" else "اختار صورة من الموبايل") {
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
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
        Text("تغيير الباسورد", style = MaterialTheme.typography.titleMedium, color = Palette.TextDim)
        RowSpacer(6)
        Field(pass, { pass = it }, "")
        RowSpacer(8)
        GhostButton("غيّر الباسورد") {
            if (pass.length >= 6) app.changePassword(pass) { saved = true; pass = "" }
        }
        RowSpacer(24)
        ErrorBanner(app.error)
        Text(
            when {
                app.busy -> "بنحفظ…"
                saved -> "اتحفظ ✓"
                else -> "بيتحفظ لوحده"
            },
            color = if (saved) Palette.Mint else Palette.TextDim,
            style = MaterialTheme.typography.titleMedium
        )
        RowSpacer(10)
        GhostButton("رجوع") { onDone() }
        RowSpacer(10)
        GhostButton("خروج من الحساب") { app.signOut() }
    }
}
