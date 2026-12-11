package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

/** Forgot the password: a six-digit code to the address the player types, then a new password. */
@Composable
fun ResetScreen(app: AppState, onBack: () -> Unit) {
    var step by remember { mutableStateOf(1) }
    var mail by remember { mutableStateOf(app.email) }
    var code by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }

    Column(
        modifier = Modifier.fillMaxSize().background(Palette.Bg).verticalScroll(rememberScrollState()).padding(24.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(Palette.Surface).clickable { onBack() },
                contentAlignment = Alignment.Center
            ) { Text("→", color = Palette.Text, style = MaterialTheme.typography.titleLarge) }
            Text("نسيت كلمة السر", style = MaterialTheme.typography.headlineLarge, color = Palette.Text,
                modifier = Modifier.padding(start = 12.dp))
        }
        RowSpacer(18)
        if (step == 1) {
            Text(Say.g("اكتب إيميلك، ولو الإيميل مسجل هيوصلك كود من ٦ أرقام.", "اكتبي إيميلك، ولو الإيميل مسجل هيوصلك كود من ٦ أرقام."),
                style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            RowSpacer(14)
            Field(mail, { mail = it }, "الإيميل")
            RowSpacer(16)
            PrimaryButton(if (app.busy) "بنبعت…" else Say.g("ابعت الكود", "ابعتي الكود"),
                enabled = validEmail(mail) && !app.busy) {
                app.clearError()
                app.requestReset(mail) { step = 2 }
            }
            RowSpacer(18)
            Text("لو حسابك برقم موبايل ومفيش عليه إيميل، مفيش طريقة نرجّع الباسورد دلوقتي. ضيف إيميل من الإعدادات وأبقى تقدر.",
                style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
        } else {
            Text("لو الإيميل مسجل، الكود وصلك. اكتبه مع الباسورد الجديد.",
                style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim)
            RowSpacer(14)
            Field(code, { code = it }, "الكود", paste = true)
            RowSpacer(12)
            Field(pass, { pass = it }, "الباسورد الجديد", password = true, eye = true, autofill = "newpassword")
            RowSpacer(16)
            PrimaryButton(if (app.busy) "بنحفظ…" else "غيّر الباسورد",
                enabled = code.trim().length >= 4 && pass.length >= 6 && !app.busy) {
                app.clearError()
                app.resetPassword(mail, code, pass) { }
            }
            RowSpacer(12)
            GhostButton(Say.g("ابعت الكود تاني", "ابعتي الكود تاني")) { app.clearError(); app.requestReset(mail) {} }
        }
        RowSpacer(16)
        ErrorBanner(app.error) { app.clearError() }
        RowSpacer(16)
        CreditLine()
    }
}
