package com.mozian.imposter.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mozian.imposter.BuildConfig
import com.mozian.imposter.data.Api
import com.mozian.imposter.data.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Checks for a newer build on launch, downloads it inside the app, verifies the digest and
 * hands it to the system installer. Nothing here opens a browser or a web page.
 */
@Composable
fun UpdateGate(app: AppState) {
    val api = app.api
    val ctx = LocalContext.current
    val updater = remember { Updater(ctx, api) }
    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var progress by remember { mutableStateOf(-1) }
    var denied by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var justUpdated by remember { mutableStateOf(false) }

    val prefs = remember { ctx.getSharedPreferences("imposter", Context.MODE_PRIVATE) }

    LaunchedEffect(app.checkRequested) {
        val asked = prefs.getInt("asked_version", 0)
        if (asked > 0 && BuildConfig.VERSION_CODE >= asked) {
            justUpdated = true
            prefs.edit().remove("asked_version").apply()
        }
        release = runCatching { updater.check() }.getOrNull()
        app.latestVersion = release?.versionCode ?: BuildConfig.VERSION_CODE
        app.latestName = release?.versionName ?: BuildConfig.VERSION_NAME
        app.updateChecked = true
    }

    if (justUpdated) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(14.dp))
                .background(Palette.Mint.copy(alpha = 0.25f)).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("اتحدّث التطبيق ✓ النسخة ${BuildConfig.VERSION_NAME}", color = Palette.Text,
                style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    val r = release ?: return
    Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).padding(14.dp)
    ) {
        Text("فيه نسخة جديدة (${r.versionName})", color = Palette.Gold, style = MaterialTheme.typography.titleMedium)
        if (r.notes.isNotBlank()) {
            Text(r.notes, color = Palette.TextDim, style = MaterialTheme.typography.bodyMedium)
        }
        when {
            error != null -> Text(error ?: "", color = Palette.Crimson, style = MaterialTheme.typography.bodyMedium)
            denied -> {
                Text("لازم تسمح للتطبيق إنه يثبّت التحديث", color = Palette.Text, style = MaterialTheme.typography.bodyMedium)
                GhostButton("افتح الإعدادات") {
                    runCatching { ctx.startActivity(updater.openInstallPermission()) }
                }
            }
            progress in 0..100 -> Text("بننزّل… $progress%", color = Palette.Text, style = MaterialTheme.typography.bodyMedium)
        }
        if (progress < 0 && !denied && error == null) {
            RowSpacer(6)
            PrimaryButton("حدّث دلوقتي", color = Palette.Gold) {
                progress = 0
                error = null
                kotlinx.coroutines.MainScope().launch {
                    val file = withContext(Dispatchers.IO) {
                        runCatching { updater.download(r) { pct -> progress = pct } }
                    }
                    file.onSuccess { f ->
                        prefs.edit().putInt("asked_version", r.versionCode).apply()
                        if (!updater.canInstall()) denied = true
                        else runCatching { ctx.startActivity(updater.installIntent(f)) }
                            .onFailure { denied = true }
                    }.onFailure {
                        error = "التنزيل فشل، جرّب تاني"
                        progress = -1
                    }
                }
            }
        }
    }
}
