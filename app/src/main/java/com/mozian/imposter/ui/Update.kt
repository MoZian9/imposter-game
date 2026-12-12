package com.mozian.imposter.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.mozian.imposter.BuildConfig
import com.mozian.imposter.data.ApiException
import com.mozian.imposter.data.UpdateRun
import com.mozian.imposter.data.UpdateService
import com.mozian.imposter.data.Updater

/** How often the app looks for a newer build on its own, with nobody tapping anything. */
internal const val UPDATE_CHECK_INTERVAL_MS = 5 * 60 * 1000L

/**
 * The loop behind that promise: wait the interval, ask once, wait again. It is a plain function so
 * the interval can be tested on a fake clock instead of by waiting five real minutes.
 */
internal suspend fun updateCheckLoop(
    sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) },
    check: suspend () -> Unit
) {
    while (true) {
        sleep(UPDATE_CHECK_INTERVAL_MS)
        check()
    }
}

/**
 * The update card. It only exists when the server says there is a newer build than this one, and
 * the download runs in a foreground service so leaving the screen or the app does not stop it.
 * A download that was cut off keeps its bytes on disk and continues from there.
 */
@Composable
fun UpdateGate(app: AppState) {
    // The card must appear on its own: a quiet look every five minutes, no tap needed.
    LaunchedEffect(Unit) { updateCheckLoop { app.requestUpdateCheck() } }
    val api = app.api
    val ctx = LocalContext.current
    val updater = remember { Updater(ctx, api) }
    val prefs = remember { ctx.getSharedPreferences("imposter", Context.MODE_PRIVATE) }
    val state by UpdateRun.state.collectAsState()
    var release by remember { mutableStateOf<Updater.Release?>(null) }
    var justUpdated by remember { mutableStateOf(false) }
    var canInstall by remember { mutableStateOf(updater.canInstall()) }
    var partial by remember { mutableStateOf(0L) }
    // A player who leaves the app open still hears about a new build: on coming back to the
    // foreground, and every five minutes while it is open, never more often than that.
    var recheck by remember { mutableStateOf(0) }
    var lastCheckAt by remember { mutableStateOf(0L) }

    // Coming back from the "allow this app to install" screen has to be noticed.
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) {
                canInstall = updater.canInstall()
                if (System.currentTimeMillis() - lastCheckAt > UPDATE_CHECK_INTERVAL_MS) recheck++
            }
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(app.checkRequested, recheck) {
        lastCheckAt = System.currentTimeMillis()
        val asked = prefs.getInt("asked_version", 0)
        if (asked > 0 && BuildConfig.VERSION_CODE >= asked) {
            justUpdated = true
            prefs.edit().remove("asked_version").apply()
        }
        // A failed check must never read as "you are up to date": that is the one wrong answer
        // that leaves a player stuck on an old build without ever knowing.
        // Android refuses a network call on the main thread, and a Compose LaunchedEffect runs on
        // it: this check used to throw before a single byte left the phone, so the app never asked
        // the server at all. It runs on a background dispatcher now, like every other call.
        val result = runCatching {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { updater.check() }
        }
        val found = result.getOrNull()
        release = found
        // The shade gets the same news as the card, once per build.
        if (found != null) {
            runCatching { com.mozian.imposter.data.Notices.announceUpdate(ctx, found.versionCode, found.versionName) }
                .onFailure { android.util.Log.e("imposter", "update notice failed", it) }
        }
        app.updateCheckFailed = result.isFailure
        app.updateFailToken = if (result.isFailure) failureToken(result.exceptionOrNull()) else ""
        if (result.isFailure) {
            android.util.Log.e("imposter", "update check failed", result.exceptionOrNull())
        }
        app.latestVersion = if (result.isFailure) 0 else (found?.versionCode ?: BuildConfig.VERSION_CODE)
        app.latestName = found?.versionName ?: BuildConfig.VERSION_NAME
        app.updateChecked = true

        // Pick up where a previous run stopped: a finished package, or the bytes of a cut transfer.
        if (found != null && state.phase == UpdateRun.Phase.Idle) {
            partial = Updater.partialBytes(ctx, found.versionCode)
            val ready = updater.readyApk(found.versionCode, found.sha256)
            when {
                ready != null -> UpdateRun.publish(
                    UpdateRun.State(UpdateRun.Phase.Ready, found.versionCode, found.versionName,
                        ready.length(), ready.length(), file = ready)
                )
                partial > 0 -> UpdateRun.publish(
                    UpdateRun.State(UpdateRun.Phase.Failed, found.versionCode, found.versionName,
                        0, -1, message = "التنزيل وقف قبل ما يخلص")
                )
            }
        }
    }

    // The line says it once, then goes away on its own.
    LaunchedEffect(justUpdated) {
        if (justUpdated) {
            kotlinx.coroutines.delay(5000)
            justUpdated = false
        }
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

    // Coming from the notification means he already chose to download: the transfer starts on its
    // own, the same call the button inside the box makes.
    LaunchedEffect(release?.versionCode, app.autoStartUpdate) {
        val rel = release ?: return@LaunchedEffect
        if (!app.autoStartUpdate) return@LaunchedEffect
        app.autoStartUpdate = false
        if (state.phase == UpdateRun.Phase.Idle && updater.readyApk(rel.versionCode, rel.sha256) == null) {
            UpdateService.start(ctx, rel)
        }
    }

    // Two reminders, never zero: the card sits in the game as it always did, and the shade holds the
    // same news. Tapping the notification opens the card as a box straight away; dismissing the box
    // leaves the card in the game, so a player who swiped the notification still finds it.
    val r = release ?: return
    val onInstall = {
        val f = state.file ?: updater.readyApk(r.versionCode, r.sha256)
        if (f == null) {
            UpdateRun.reset()
        } else {
            prefs.edit().putInt("asked_version", r.versionCode).apply()
            if (!updater.canInstall()) {
                canInstall = false
                runCatching { ctx.startActivity(updater.openInstallPermission()) }
            } else {
                runCatching { ctx.startActivity(updater.installIntent(f)) }
            }
        }
        Unit
    }
    val onRestart = {
        Updater.forgetPartial(ctx, r.versionCode)
        UpdateRun.reset()
        UpdateService.start(ctx, r)
    }
    val bytes = { if (state.phase == UpdateRun.Phase.Idle) partial else Updater.partialBytes(ctx, r.versionCode) }

    if (app.showUpdateCard) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { app.showUpdateCard = false }) {
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Palette.Surface).padding(16.dp)) {
                UpdateCard(r, state, canInstall, bytes(), { UpdateService.start(ctx, r) }, onInstall,
                    { runCatching { ctx.startActivity(updater.openInstallPermission()) } }, onRestart)
            }
        }
    } else {
        UpdateCard(r, state, canInstall, bytes(), { UpdateService.start(ctx, r) }, onInstall,
            { runCatching { ctx.startActivity(updater.openInstallPermission()) } }, onRestart)
    }
}

/** The card itself, without any Android plumbing, so it can be rendered and inspected on its own. */
@Composable
fun UpdateCard(
    r: Updater.Release,
    state: UpdateRun.State,
    canInstall: Boolean,
    partialBytes: Long,
    onStart: () -> Unit,
    onInstall: () -> Unit,
    onOpenSettings: () -> Unit,
    onRestart: () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(18.dp))
            .background(Palette.Surface).padding(14.dp)
    ) {
        // Only that there is a newer build. What changed inside the game is nobody else's business:
        // every player with the app reads this card.
        Text("فيه نسخة جديدة (${r.versionName})", color = Palette.Gold, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))

        when (state.phase) {
            UpdateRun.Phase.Running -> {
                val pct = state.percent
                Text(
                    if (pct >= 0) "بننزّل… $pct% (${human(state.bytes)} من ${human(state.total)})"
                    else "بننزّل… ${human(state.bytes)}",
                    color = Palette.Text, style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(8.dp))
                if (pct >= 0) {
                    LinearProgressIndicator(
                        progress = { pct / 100f },
                        modifier = Modifier.fillMaxWidth(),
                        color = Palette.Gold
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = Palette.Gold)
                }
                Spacer(Modifier.height(6.dp))
                Text(Say.g("التنزيل بيكمّل لو خرجت من الشاشة أو قفلت التطبيق.", "التنزيل بيكمّل لو خرجتي من الشاشة أو قفلتي التطبيق."),
                    color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
            }

            UpdateRun.Phase.Verifying -> Text("بنتأكد من الملف…", color = Palette.Text,
                style = MaterialTheme.typography.bodyMedium)

            UpdateRun.Phase.Ready -> {
                Text("التنزيل خلص ✓", color = Palette.Mint, style = MaterialTheme.typography.bodyMedium)
                if (!canInstall) {
                    Text("لازم تسمح للتطبيق إنه يثبّت التحديث.", color = Palette.Text,
                        style = MaterialTheme.typography.bodyMedium)
                    GhostButton(Say.g("افتح الإعدادات", "افتحي الإعدادات")) { onOpenSettings() }
                }
                PrimaryButton("ثبّت التحديث", color = Palette.Gold) { onInstall() }
            }

            UpdateRun.Phase.Failed -> {
                Text(state.message ?: "التنزيل وقف", color = Palette.Crimson,
                    style = MaterialTheme.typography.bodyMedium)
                if (partialBytes > 0) {
                    Text(Say.g("نزّلنا ${human(partialBytes)} خلاص، وتقدر تكمّل من هناك.",
                             "نزّلنا ${human(partialBytes)} خلاص، وتقدري تكمّلي من هناك."),
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                }
                PrimaryButton(if (partialBytes > 0) Say.g("كمّل التنزيل", "كمّلي التنزيل") else Say.g("جرّب تاني", "جرّبي تاني"), color = Palette.Gold) {
                    onStart()
                }
                if (partialBytes > 0) {
                    GhostButton("ابدأ التنزيل من الأول") { onRestart() }
                }
            }

            UpdateRun.Phase.Idle -> {
                PrimaryButton(if (partialBytes > 0) Say.g("كمّل التنزيل", "كمّلي التنزيل") else "حدّث دلوقتي", color = Palette.Gold) {
                    onStart()
                }
                if (partialBytes > 0) {
                    Text(Say.g("نزّلنا ${human(partialBytes)} من التحديث خلاص.",
                             "نزّلنا ${human(partialBytes)} من التحديث خلاص."),
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/**
 * One short Latin token naming the real cause of a failed check, so a failure reports itself
 * instead of leaving us to guess between a 401 and a timeout.
 */
internal fun failureToken(e: Throwable?): String = when (e) {
    null -> ""
    is android.os.NetworkOnMainThreadException -> "main_thread"
    is ApiException -> if (e.key.isNotBlank()) e.key else "http_${e.code}"
    is java.net.SocketTimeoutException -> "timeout"
    is java.net.UnknownHostException -> "dns"
    is java.net.ConnectException -> "connect"
    is java.io.IOException -> "network"
    is org.json.JSONException -> "json"
    else -> e.javaClass.simpleName
}

internal fun human(bytes: Long): String {
    if (bytes <= 0) return "٠"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1) String.format("%.1f ميجا", mb) else "${bytes / 1024} كيلو"
}
