package com.mozian.imposter

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.mozian.imposter.data.Api
import com.mozian.imposter.data.str
import com.mozian.imposter.ui.AnnouncementGate
import com.mozian.imposter.ui.AdminScreen
import com.mozian.imposter.ui.AppState
import com.mozian.imposter.ui.AuthScreen
import com.mozian.imposter.ui.FriendsScreen
import com.mozian.imposter.ui.RoomsScreen
import com.mozian.imposter.ui.HomeScreen
import com.mozian.imposter.ui.InviteNotice
import com.mozian.imposter.ui.ProfileScreen
import com.mozian.imposter.ui.ImposterTheme
import com.mozian.imposter.ui.Palette
import com.mozian.imposter.ui.RevealLayer
import com.mozian.imposter.ui.ResetScreen
import com.mozian.imposter.ui.RoomScreen
import com.mozian.imposter.ui.Screen
import com.mozian.imposter.ui.SettingsScreen
import com.mozian.imposter.ui.SplashPreview
import com.mozian.imposter.ui.UpdateGate
import com.mozian.imposter.ui.WelcomeNotice

class MainActivity : androidx.fragment.app.FragmentActivity() {
    companion object {
        /** Set when the player taps the update notification: he came here on purpose, show the card. */
        const val EXTRA_UPDATE = "show_update"

        /** Set when the player taps a gift notification: open on the gift itself, whatever screen was open. */
        const val EXTRA_GIFT = "show_gift"
    }

    // The answer from Google arrives as a deep link, on a cold start or into the running app.
    private val authUri = mutableStateOf<android.net.Uri?>(null)
    private val wantsUpdate = mutableStateOf(false)
    private val wantsGift = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authUri.value = intent?.data
        wantsUpdate.value = intent?.getBooleanExtra(EXTRA_UPDATE, false) == true
        wantsGift.value = intent?.getBooleanExtra(EXTRA_GIFT, false) == true
        val api = Api(applicationContext)
        com.mozian.imposter.data.Sounds.init(applicationContext)
        // One background check every fifteen minutes, the fastest Android allows, so a player who
        // never opens the app still hears about a new build.
        com.mozian.imposter.data.scheduleBackgroundUpdateCheck(applicationContext)
        setContent {
            ImposterTheme {
                // The game is Arabic only: one direction for the whole app, whatever language the
                // phone is set to, so every screen looks the same on every device.
                com.mozian.imposter.ui.ArabicApp { Root(api, authUri, wantsUpdate, wantsGift) }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        authUri.value = intent.data
        if (intent.getBooleanExtra(EXTRA_UPDATE, false)) wantsUpdate.value = true
        if (intent.getBooleanExtra(EXTRA_GIFT, false)) wantsGift.value = true
    }
}

@Composable
private fun Root(
    api: Api,
    authUri: androidx.compose.runtime.MutableState<android.net.Uri?>,
    wantsUpdate: androidx.compose.runtime.MutableState<Boolean>,
    wantsGift: androidx.compose.runtime.MutableState<Boolean>
) {
    val app = remember { AppState(api) }

    // A quarter of an hour away and the session is gone: the game asks for the password again, while the
    // fingerprint copy of the token stays where it is so one tap brings him back. The time is
    // recorded when the app leaves the screen, never by a timer running in the background.
    val appLife = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(appLife) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> api.markBackground()
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    if (api.signedIn && com.mozian.imposter.data.Session.expired(
                            api.backgroundStopAt(), System.currentTimeMillis())) {
                        api.clearBackground()
                        app.clearError()      // the login page is the whole message
                        app.signOut()
                        app.screen = Screen.Auth
                    } else if (api.signedIn) {
                        api.clearBackground()
                    }
                }
                else -> {}
            }
        }
        appLife.lifecycle.addObserver(observer)
        onDispose { appLife.lifecycle.removeObserver(observer) }
    }

    // The Google round trip comes back on imposter://auth/callback and the tab that opened it
    // is launched with NO_HISTORY, so it is not kept behind the app.
    var booting by remember { mutableStateOf(true) }

    // The notification permission is asked once, after he is signed in and the app has a reason to
    // speak. Never on a cold first launch, and never again once he has answered.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val askNotifications = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        com.mozian.imposter.data.Notices.markAsked(ctx)
        // He said yes: ask the server again now, so the notice can post this second instead of
        // waiting for the ten-minute check that already ran without permission.
        if (granted) app.requestUpdateCheck()
    }
    // First the game says why, in its own words, and only then does the system window appear.
    var explainNotifications by remember { mutableStateOf(false) }
    LaunchedEffect(booting, app.signedIn) {
        // Asked the moment the game opens, before anything else: a notice he never allowed is a
        // notice he never sees, and the settings screen is the only other way back to it.
        if (!booting && android.os.Build.VERSION.SDK_INT >= 33 &&
            !com.mozian.imposter.data.Notices.allowed(ctx) && !com.mozian.imposter.data.Notices.explained(ctx)
        ) {
            explainNotifications = true
        }
    }
    if (explainNotifications) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = {
                com.mozian.imposter.data.Notices.markExplained(ctx)
                explainNotifications = false
            },
            title = {
                androidx.compose.material3.Text(
                    "نفتحلك الإشعارات؟",
                    style = androidx.compose.material3.MaterialTheme.typography.titleLarge
                )
            },
            text = {
                androidx.compose.material3.Text(
                    com.mozian.imposter.ui.Say.g(
                        "عشان تعرف إن صاحبك فتح اللعبة، ولو حد بعتلك دعوة أو هدية، ولما ينزل تحديث جديد. " +
                            "من غير الإذن ده مفيش حاجة من دي هتوصلك.",
                        "عشان تعرفي إن صاحبك فتح اللعبة، ولو حد بعتلك دعوة أو هدية، ولما ينزل تحديث جديد. " +
                            "من غير الإذن ده مفيش حاجة من دي هتوصلكي."
                    ),
                    style = androidx.compose.material3.MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    com.mozian.imposter.data.Notices.markExplained(ctx)
                    explainNotifications = false
                    askNotifications.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                }) { androidx.compose.material3.Text("اسمح") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    com.mozian.imposter.data.Notices.markExplained(ctx)
                    explainNotifications = false
                }) { androidx.compose.material3.Text("مش دلوقتي") }
            }
        )
    }
    // Tapping the shade notification opens the app on the update card, and only then.
    LaunchedEffect(wantsUpdate.value) {
        if (wantsUpdate.value) { app.showUpdateCard = true; app.autoStartUpdate = true; app.requestUpdateCheck() }
    }
    // Tapping a gift notification claims the gift right away, on whatever screen he was on.
    LaunchedEffect(wantsGift.value) {
        if (wantsGift.value) { wantsGift.value = false; app.claimGift() }
    }
    LaunchedEffect(authUri.value) {
        val u = authUri.value ?: return@LaunchedEffect
        authUri.value = null
        if (u.scheme == "imposter") app.handleAuthUri(u)
    }
    LaunchedEffect(Unit) {
        if (api.signedIn && api.configured) {
            // One read fills the whole session, panel and badge included, and retries if the
            // network is slow at the moment the app opens.
            app.restoreProfile()
        }
        // The update reward is claimed inside the state, after the server has confirmed who he is:
        // one credit per version, tried twice, and never swallowed in silence.
        // Tell the server where to reach this phone, so a gift sent while the app is closed arrives.
        if (api.signedIn && api.configured) com.mozian.imposter.data.Push.syncToken(ctx)
        // A real sign-in leaves a fingerprint-locked copy of the session behind, so the next visit
        // can be opened without typing anything.
        if (api.signedIn && api.configured) {
            com.mozian.imposter.data.Biometric.remember(ctx, api.savedRefreshToken)
        }
        if (api.sessionLost) { app.signedIn = false; app.screen = Screen.Auth }
        booting = false
    }
    // An invite has to land within a second or two, on whatever screen he is on, and cost nothing
    // while the app is in the background: the loop only runs while the screen is resumed.
    val life = androidx.compose.ui.platform.LocalLifecycleOwner.current
    LaunchedEffect(app.signedIn) {
        if (!app.signedIn) return@LaunchedEffect
        // A fresh install is signed out at first composition, so registration has to happen when
        // the sign-in actually lands, not only when the screen opened already signed in. The token
        // Firebase handed us while signed out is drained here too, so it is not lost.
        com.mozian.imposter.data.Push.syncToken(ctx)
        com.mozian.imposter.data.Push.pending(ctx)?.let { com.mozian.imposter.data.Push.register(ctx, it) }
        life.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            var tick = 0
            while (true) {
                app.loadInvites()
                app.loadInviteOutcomes()
                if (tick % 20 == 0) app.loadAnnouncement()
                // the two marks are re-read now and then: a first read that failed heals on its own
                if (tick % 40 == 0) app.refreshMarks()
                // the server needs to know the game is open right now, so it can stay quiet and
                // tell his friends he is here: one ping a minute is enough for both
                if (tick++ % 40 == 0) runCatching { api.rpc("imp_ping", org.json.JSONObject()) }
                kotlinx.coroutines.delay(1500)
            }
        }
    }
    // System back always walks the same path the on-screen arrow does; no screen traps the player.
    BackHandler(enabled = app.screen is Screen.Room ||
        (app.screen is Screen.Settings && !app.nameBlocked) || app.screen is Screen.Reset ||
        app.screen is Screen.Friends || app.screen is Screen.Profile ||
        app.screen is Screen.Rooms) {
        when (app.screen) {
            is Screen.Reset -> app.screen = Screen.Auth
            // Leaving the room screen is not leaving the room: the phone's back button does what
            // the arrow does. Otherwise the room loses its last player and drops out of search.
            is Screen.Room -> app.backToHome()
            is Screen.Settings -> app.screen = if (app.signedIn) Screen.Home else Screen.Auth
            is Screen.Friends -> app.backToHome()
            is Screen.Profile -> app.backToHome()
            is Screen.Rooms -> app.backToHome()
            else -> Unit
        }
    }
    Box(modifier = Modifier.fillMaxSize().background(Palette.Bg)) {
        Column(Modifier.fillMaxSize()) {
            if (!booting) UpdateGate(app)
        when {
            booting -> SplashPreview()
            // a session already on the phone is being read: the logo, not a name that has not
            // arrived yet and not a panel the server has not confirmed
            app.signedIn && app.identityLoading -> SplashPreview()
            // the read failed for good: say so instead of opening on a blank name
            // the room door refused this build's version: the real screen, with the updater behind it
            app.roomVersionBlocked -> com.mozian.imposter.ui.RoomVersionBlocked(
                latest = app.roomBlockedLatest,
                minimum = app.roomBlockedMinimum,
                onUpdate = {
                    app.closeRoomBlocked()
                    app.showUpdateCard = true
                    app.requestUpdateCheck()
                },
                onClose = { app.closeRoomBlocked() }
            )
            app.signedIn && app.identityFailure == com.mozian.imposter.ui.ProfileFailure.Network ->
                com.mozian.imposter.ui.IdentityRetryScreen(
                onRetry = { app.retryIdentity() },
                onSignOut = { app.signOut(); app.screen = Screen.Auth }
            )
            !api.configured -> SplashPreview()
            else -> when (val s = app.screen) {
                is Screen.Auth -> AuthScreen(app)
                is Screen.Home -> HomeScreen(app)
                is Screen.Settings -> {
                    if (app.adminOpen) {
                        // the panel is its own surface: the settings row opens it and its back arrow closes it
                        androidx.activity.compose.BackHandler { app.adminOpen = false }
                        AdminScreen(app) { app.adminOpen = false }
                    } else {
                        SettingsScreen(app) { app.screen = if (app.signedIn) Screen.Home else Screen.Auth }
                    }
                }
                is Screen.Reset -> ResetScreen(app) {
                    app.screen = if (app.signedIn) Screen.Settings else Screen.Auth
                }
                is Screen.Room -> RoomScreen(app, s.id)
                is Screen.Friends -> FriendsScreen(app)
                is Screen.Profile -> ProfileScreen(app)
                is Screen.Rooms -> RoomsScreen(app)
            }
            }
        }
        // an invite sits over whatever screen he is on until he answers it
        NoticeLayer(app)
        // the status word and the full friend name live here, above every screen, never clipped
        RevealLayer()
        // the owner's broadcast: above everything, once per message, and never during a round
        AnnouncementGate(app)
    }
}

/**
 * Everything that has to reach him wherever he is: an invite he has to answer, and the welcome or
 * gift notice with its coins. Drawn at the root, above the screens, so a gift that arrives while he
 * is in a room is still seen. This is the exact layer the app draws, so the snapshot of it over a
 * room screen is what he gets.
 */
@Composable
internal fun NoticeLayer(app: AppState) {
    app.invites.firstOrNull()?.let { InviteNotice(app, it) }
    LaunchedEffect(app.screen) { app.flushDailyNotice() }
    app.welcome?.let { text -> WelcomeNotice(text, app.welcomeLeft, app.welcomeTotal) { app.dismissWelcome() } }
}
