package com.mozian.imposter.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A message to the developer: his name, his number, and whatever he wants to say. Where it is sent
 * is the server's business, so no address appears here or anywhere in the app.
 */
@Composable
fun ContactSheet(app: AppState, close: () -> Unit) {
    var name by remember { mutableStateOf(app.name) }
    var phone by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val ready = name.trim().length >= 2 && phone.trim().length >= 6 && text.trim().length >= 5

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)).clickable { close() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(26.dp))
                .background(Palette.Surface).clickable { }.verticalScroll(rememberScrollState()).padding(20.dp)
        ) {
            Text("اتصل بالمطور", style = MaterialTheme.typography.headlineMedium, color = Palette.Gold)
            RowSpacer(14)
            if (app.contactSent) {
                Text("وصلت رسالتك ✓", style = MaterialTheme.typography.titleLarge, color = Palette.Mint)
                RowSpacer(6)
                Text("هنقراها، ولو محتاجين نرد عليك هنكلمك على الرقم اللي كتبته.",
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                RowSpacer(16)
                PrimaryButton("تمام", color = Palette.Gold) { app.contactSent = false; close() }
            } else {
                Text(Say.g("اكتب اللي إنت عايزه، والرسالة توصل لصاحب اللعبة.", "اكتبي اللي إنتي عايزة، والرسالة توصل لصاحب اللعبة."),
                    style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
                RowSpacer(10)
                Field(name, { name = it }, "الاسم")
                RowSpacer(10)
                Field(phone, { v -> phone = v.filter { it.isDigit() || it == '+' || it == ' ' }.take(20) },
                    "رقم الموبايل", keyboard = 3)
                RowSpacer(10)
                Text("رسالتك", style = MaterialTheme.typography.labelMedium, color = Palette.TextDim,
                    modifier = Modifier.padding(start = 4.dp, bottom = 6.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { if (it.length <= 2000) text = it },
                    minLines = 5,
                    textStyle = MaterialTheme.typography.bodyLarge,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                RowSpacer(4)
                Text("${arabicNum(text.length)} / ٢٠٠٠", style = MaterialTheme.typography.labelSmall,
                    color = Palette.TextDim, modifier = Modifier.fillMaxWidth(),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
                app.contactError?.let {
                    RowSpacer(8)
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = Palette.Crimson)
                }
                RowSpacer(14)
                PrimaryButton(if (app.contactSending) "بنبعت…" else "ارسال",
                    enabled = ready && !app.contactSending, color = Palette.Gold) {
                    app.sendContact(name.trim(), phone.trim(), text.trim())
                }
                RowSpacer(8)
                GhostButton("إلغاء") { app.clearContact(); close() }
            }
        }
    }
}
