package com.mozian.imposter

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import app.cash.paparazzi.DeviceConfig
import com.android.resources.Density
import com.android.resources.NightMode
import app.cash.paparazzi.Paparazzi
import com.mozian.imposter.data.Answer
import com.mozian.imposter.data.Api
import com.mozian.imposter.data.ChatMessage
import com.mozian.imposter.data.Friend
import com.mozian.imposter.data.Invite
import com.mozian.imposter.data.Me
import com.mozian.imposter.data.MyRoom
import com.mozian.imposter.data.Phrase
import com.mozian.imposter.data.PlayerHit
import com.mozian.imposter.data.Player
import com.mozian.imposter.data.PublicRoom
import com.mozian.imposter.ui.Say
import com.mozian.imposter.ui.AuthScreen
import com.mozian.imposter.data.RoomInfo
import com.mozian.imposter.data.RoomState
import com.mozian.imposter.data.RoundState
import com.mozian.imposter.data.TurnEntry
import com.mozian.imposter.data.UpdateRun
import com.mozian.imposter.data.Updater
import com.mozian.imposter.ui.AppState
import com.mozian.imposter.ui.arabicNum
import com.mozian.imposter.ui.ProfileScreen
import com.mozian.imposter.ui.FriendsScreen
import com.mozian.imposter.ui.InviteNotice
import com.mozian.imposter.ui.InviteRoomPickerSheet
import com.mozian.imposter.ui.HomeScreen
import com.mozian.imposter.ui.ImposterTheme
import com.mozian.imposter.ui.ArabicApp
import com.mozian.imposter.ui.RoomsScreen
import com.mozian.imposter.ui.RoomScreen
import com.mozian.imposter.ui.DeleteAccountSheet
import com.mozian.imposter.ui.SettingsScreen
import com.mozian.imposter.ui.StatusDot
import com.mozian.imposter.ui.UpdateCard
import com.mozian.imposter.ui.WelcomeNotice
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.mozian.imposter.ui.Palette
import com.mozian.imposter.ui.RevealLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import com.mozian.imposter.ui.AdminPlayer
import com.mozian.imposter.ui.AdminLogRow
import com.mozian.imposter.ui.AdminScreen
import com.mozian.imposter.ui.AdminConfirmPreview
import com.mozian.imposter.ui.AdminLogPreview
import com.mozian.imposter.ui.AdminSearchPreview
import com.mozian.imposter.ui.AdminVerifyPreview
import com.mozian.imposter.ui.AdminAnnouncePreview
import com.mozian.imposter.ui.AdminCoinsPreview
import com.mozian.imposter.ui.AnnouncementGate
import com.mozian.imposter.ui.RevealChipPreview
import com.mozian.imposter.ui.VerifiedBadge
import com.mozian.imposter.ui.VerifiedStyle
import com.mozian.imposter.ui.Avatar
import com.mozian.imposter.ui.RowSpacer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import org.junit.Rule
import org.junit.Test

/** Real renders of the three screens at phone width, no device involved. */
class SnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false))

    private fun app(ctx: android.content.Context): AppState = AppState(Api(ctx)).apply {
        signedIn = true
        name = "محمد"
        myPlayerId = "Z290993"
        balance = 120
        rooms = listOf(
            PublicRoom("r1", "CTNB", "روم التجربة", "remote", "lobby", 600, false, 3, "محمد"),
            PublicRoom("r2", "KLMN", "أصحاب الشغل", "together", "lobby", 900, true, 6, "سارة")
        )
    }

    private val players = listOf(
        Player("u1", "محمد", null, 100, true, true, true, true),
        Player("u2", "سارة", null, 80, true, false, false, true),
        Player("u3", "أحمد", null, 60, true, false, false, true)
    )

    private fun roomState(round: RoundState?, roundSeconds: Int = 600, seated: List<Player> = players) = RoomState(
        serverNow = 0L,
        room = RoomInfo("r1", "CTNB", "روم التجربة", "remote", roundSeconds, "playing", "u1", false, false, false, null),
        players = seated, me = Me("u1", true, 100), round = round,
        phrases = listOf(Phrase(1, "استنوا هجيب صاحبي"), Phrase(2, "يلا ابدأ")),
        messages = listOf(ChatMessage("u2", "سارة", "مستنيين مين؟", 0L))
    )

    private fun round(phase: String, next: String?) = RoundState(
        id = "rd1", number = 2, phase = phase, phaseEndsAt = System.currentTimeMillis() + 4000,
        turnIndex = 1, turnEndsAt = System.currentTimeMillis() + 18000, myRole = "player",
        currentTurnUserId = "u2", nextTurnUserId = next, turnOrder = players.map { TurnEntry(it.userId, it.name, null) },
        answers = listOf(Answer("u1", "حاجة بنشوفها كل يوم")), myVote = null, votedCount = 0,
        earlyCount = 0, earlyNeeded = 2, iRequestedEarly = false, word = "سلك كهربا",
        category = "حاجات البيت", result = null
    )

    @Test
    fun auth() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.signedIn = false
        Shot { com.mozian.imposter.ui.AuthScreen(a) }
    }

    @Test
    fun authReady() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { AuthScreen(a, previewEmail = "mozian29@gmail.com", previewBiometric = true) }
    }

    @Test
    fun authFilled() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            AuthScreen(a, previewEmail = "mozian29@gmail.com", previewPassword = "secret123")
        }
    }

    @Test
    fun authNewAccount() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { AuthScreen(a, previewNewAccount = true) }
    }

    @Test
    fun settingsChangePassword() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "account",
                previewMethods = listOf("email", "google"), previewPassword = true,
                previewPasswordText = "Zian2026!")
        }
    }

    @Test
    fun settingsAccountLinked() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "account",
                previewMethods = listOf("email", "google"))
        }
    }

    @Test
    fun settingsNewPassword() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "account",
                previewMethods = listOf("google"), previewPassword = true,
                previewPasswordText = "Zian2026!")
        }
    }

    @Test
    fun home() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { HomeScreen(a) }
    }

    /** The same home screen for a girl: the copy is the feminine form of every line. */
    @Test
    fun homeFemaleCopy() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.applyGender("female")
        a.rooms = emptyList()
        Shot { HomeScreen(a) }
    }

    /** His own hidden room sits in the list with the marker; the public one has none. */
    @Test
    fun homeHiddenRoom() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = listOf(
            com.mozian.imposter.data.PublicRoom("r1", "YSSP", "لمة الجمعة", "together", "lobby", 300, false, 1, "Zian", hidden = true),
            com.mozian.imposter.data.PublicRoom("r2", "RUSF", "أصحاب الشغل", "together", "lobby", 300, false, 3, "سارة", hidden = false)
        )
        Shot { HomeScreen(a) }
    }

    /** The home screen as it is today, at two screen heights, so the change can be judged. */
    @Test
    fun homeBeforeTall() = paparazzi.snapshot {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false, screenHeight = 1000))
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = emptyList()
        Shot { HomeScreen(a) }
    }

    @Test
    fun homeBeforeShort() = paparazzi.snapshot {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false, screenHeight = 720))
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = emptyList()
        Shot { HomeScreen(a) }
    }

    /** The rooms screen with a long list: it scrolls over the whole screen. */
    @Test
    fun roomsMany() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = (1..9).map {
            PublicRoom("r$it", "R00$it", "روم رقم $it", if (it % 2 == 0) "remote" else "together",
                "lobby", 600, it % 3 == 0, it + 2, "لاعب $it")
        }
        Shot { RoomsScreen(a) }
    }

    /** The rooms screen with two of his own rooms above the rest of the list. */
    @Test
    fun roomsWithMyRooms() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myRooms = listOf(
            MyRoom("m1", "ZIAN1", "روم محمد", 3, 8),
            MyRoom("m2", "ZIAN2", "روم الأصحاب", 5, 8)
        )
        a.rooms = listOf(
            PublicRoom("r1", "CTNB", "روم التجربة", "remote", "lobby", 600, false, 3, "محمد"),
            PublicRoom("r2", "KLMN", "أصحاب الشغل", "together", "lobby", 900, true, 6, "سارة"),
            PublicRoom("r3", "WXYZ", "روم الجامعة", "remote", "lobby", 600, false, 4, "أحمد"),
            PublicRoom("r4", "PQRS", "روم الكورة", "together", "playing", 900, false, 7, "كريم")
        )
        Shot { RoomsScreen(a) }
    }

    /** The rooms screen with nothing in it: the sentence sits in the middle. */
    @Test
    fun roomsEmpty() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = emptyList()
        Shot { RoomsScreen(a) }
    }

    /** A long friends list, scrolled to its end: the last row must be fully visible. */
    @Test
    fun friendsManyScrolledToEnd() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.myPlayerId = "Z292929"
        a.friends = (1..14).map {
            Friend("f$it", "صاحب رقم $it", null, it % 2 == 0, null, "PL-$it", state = listOf("on", "room", "off")[it % 3])
        }
        val state = rememberLazyListState(initialFirstVisibleItemIndex = 100) // clamps to the very end of the list
        Shot { FriendsScreen(a, state) }
    }

    /** The balanced home screen, same two heights as the "before" pair. */
    @Test
    fun homeAfterTall() = paparazzi.snapshot {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false, screenHeight = 1000))
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = emptyList()
        Shot { HomeScreen(a) }
    }

    @Test
    fun homeAfterShort() = paparazzi.snapshot {
        paparazzi.unsafeUpdateConfig(deviceConfig = DeviceConfig.PIXEL_5.copy(softButtons = false, screenHeight = 720))
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.rooms = emptyList()
        Shot { HomeScreen(a) }
    }

    /** The friends list with the two actions as real pills, on a list that is actually loaded. */
    @Test
    fun friendsPills() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z292929"
        a.friends = listOf(
            Friend("u2", "سارة عبد الرحمن", null, false, "2026-12-08T20:00:00Z", "Zian29-8F3K2", state = "on"),
            Friend("u3", "أحمد", null, true, null, "AH-7734", state = "room"),
            Friend("u4", "كريم", null, true, null, "KR-9012", state = "off")
        )
        Shot { FriendsScreen(a) }
    }

    /** The update reward, said out loud over the home screen: 40 coins, and the amount in the text. */
    @Test
    fun updateRewardNotice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.BgDeep)) {
                HomeScreen(a)
                WelcomeNotice("خدت ٤٠ كوين عشان حدّثت اللعبة 🎉", 30, 30) {}
            }
        }
    }

    /** The daily gift: the same notice, five seconds instead of a minute. */
    @Test
    fun dailyGiftNotice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.BgDeep)) {
                HomeScreen(a)
                WelcomeNotice("خدت هدية النهاردة: ٦٠ كوين 🎁", 5, 5) {}
            }
        }
    }

    /** The one switch, on (gold) in the sounds page. */
    @Test
    fun switchOnSounds() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewPage = "sounds") }
    }

    /** The same switch, off (grey), in the privacy page. */
    @Test
    fun switchOffPrivacy() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "privacy",
                previewDiscoverable = true)
        }
    }

    /** And on (gold) in the same privacy page, so the two states sit side by side. */
    @Test
    fun switchOnPrivacy() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "privacy",
                previewDiscoverable = false)
        }
    }

    /** The profile screen, with the bigger picture. */
    @Test
    fun profileScreen() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z290993"
        Shot { ArabicApp { com.mozian.imposter.ui.ProfileScreen(a) } }
    }

    /** The header in a real RTL layout: the arrow must still sit on the physical left. */
    @Test
    fun settingsHeaderRtl() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            ArabicApp { SettingsScreen(a, onDone = {}, preview = true) }
        }
    }

    /**
     * While a saved session is being read: the launch screen, no name and no panel. A fresh state
     * must not claim to be an admin, and must not show «لاعب» in the place of his name.
     */
    @Test
    fun identityLoadingSplash() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx).apply { name = "" } }
        org.junit.Assert.assertFalse(a.isAdmin)
        org.junit.Assert.assertFalse(a.verified)
        org.junit.Assert.assertFalse(a.identityLoading)
        Shot { com.mozian.imposter.ui.SplashPreview() }
    }

    /** A player two published releases behind, at the door of a room. */
    @Test
    fun roomVersionBlocked() = paparazzi.snapshot {
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                HomeScreen(app(LocalContext.current), preview = true)
                com.mozian.imposter.ui.RoomVersionBlocked("0.1.85", "0.1.84", onUpdate = {}, onClose = {})
            }
        }
    }

    /** The read failed for good: the app says so instead of opening on a blank name. */
    @Test
    fun identityRetry() = paparazzi.snapshot {
        Shot { com.mozian.imposter.ui.IdentityRetryScreen(onRetry = {}, onSignOut = {}) }
    }

    /** A session that was already on the phone: the panel row and the badge, with no sign-in again. */
    @Test
    fun restoredAdminSettings() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx).apply { isAdmin = true; verified = true; name = "Zian"; myPlayerId = "Z290993" } }
        Shot { ArabicApp { SettingsScreen(a, onDone = {}, preview = true) } }
    }

    @Test
    fun restoredAdminHome() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx).apply { isAdmin = true; verified = true; name = "Zian"; myPlayerId = "Z290993" } }
        Shot { HomeScreen(a, preview = true) }
    }

    /** The same two screens for an ordinary account: no row, no badge, nothing greyed out. */
    @Test
    fun ordinaryAccountSettings() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx).apply { isAdmin = false; verified = false; name = "Zian29"; myPlayerId = "Z523274" } }
        Shot { ArabicApp { SettingsScreen(a, onDone = {}, preview = true) } }
    }

    @Test
    fun ordinaryAccountHome() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx).apply { isAdmin = false; verified = false; name = "Zian29"; myPlayerId = "Z523274" } }
        Shot { HomeScreen(a, preview = true) }
    }

    @Test
    fun settingsSubPageRtl() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            ArabicApp { SettingsScreen(a, onDone = {}, preview = true, previewPage = "sounds") }
        }
    }

    @Test
    fun roomsHeaderRtl() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            ArabicApp { RoomsScreen(a) }
        }
    }

    @Test
    fun settings() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true) }
    }

    @Test
    fun settingsNotificationsOff() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewNotifAllowed = false,
                previewPage = "notifications")
        }
    }

    @Test
    fun settingsAccount() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewPage = "account",
                previewMethods = listOf("email"))
        }
    }

    @Test
    fun settingsFromProfileShortcut() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        // what the profile's "edit name and photo" button does: settings opens on the account page
        a.settingsStartPage = "account"
        Shot {
            SettingsScreen(a, onDone = {}, preview = true, previewMethods = listOf("email"))
        }
    }

    @Test
    fun authBiometricEnabled() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { AuthScreen(a, previewEmail = "mozian29@gmail.com", previewBiometric = true) }
    }

    @Test
    fun authBiometricDisabled() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        // no preview flag: this is the real condition, and on a phone with no stored session the
        // fingerprint button is simply not on the screen
        Shot { AuthScreen(a, previewEmail = "mozian29@gmail.com") }
    }

    @Test
    fun settingsAccountMale() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        a.applyGender("male")
        a.settingsStartPage = "account"
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewMethods = listOf("email")) }
    }

    @Test
    fun settingsAccountFemale() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z292929"
        a.applyGender("female")
        a.settingsStartPage = "account"
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewMethods = listOf("email")) }
    }

    @Test
    fun settingsTerms() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewPage = "terms") }
    }

    @Test
    fun settingsAbout() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewPage = "about") }
    }

    @Test
    fun settingsPrivacy() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewPage = "privacy") }
    }

    @Test
    fun settingsDeleteConfirm() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewDialog = "delete") }
    }

    @Test
    fun settingsLogoutConfirm() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewDialog = "logout") }
    }

    @Test
    fun roomLobby() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(null)
        Shot { RoomScreen(a, "r1") }
    }

    /** The room header at its shortest: one minute and two players, said the way Arabic says it. */
    @Test
    fun roomHeaderOneMinuteTwoPlayers() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(null, roundSeconds = 60, seated = players.take(2))
        Shot { RoomScreen(a, "r1") }
    }

    /** The friend row in the state that used to overlap: a long status beside شيل and بلوك. */
    @Test
    fun friendsRow() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z292929"
        a.friends = listOf(
            Friend("u2", "سارة عبد الرحمن", null, false, "2026-12-08T20:00:00Z", "Zian29-8F3K2", state = "on"),
            Friend("u3", "أحمد", null, true, null, "AH-7734", state = "room"),
            Friend("u4", "كريم", null, true, null, "KR-9012", state = "off")
        )
        Shot { FriendsScreen(a) }
    }

    @Test
    fun friendsAllPlayers() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z290484"
        a.searchQuery = "zian-all-players"
        a.searched = true
        a.searchResults = listOf(
            PlayerHit("u1", "TGFRDZ", null, false, false, "Z299232", admin = true),
            PlayerHit("u2", "TGLJBZ", null, false, false, "Z298200", admin = true),
            PlayerHit("u3", "زياد", null, false, false, "Z292671", admin = true),
            PlayerHit("u4", "نور", null, true, false, "Z298977", admin = true),
            PlayerHit("u5", "كريم", null, false, false, "Z290788", admin = true),
            PlayerHit("u6", "هالة", null, false, false, "Z295639", admin = true),
            PlayerHit("u7", "رحال", null, false, false, "Z297555", admin = true)
        )
        Shot { FriendsScreen(a) }
    }

    /** The page has to reach its last row: rendered with the list already scrolled down. */
    @Test
    fun friendsScrolledToBottom() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z290484"
        a.friends = (1..14).map { i ->
            Friend("f$i", "صاحب رقم ${arabicNum(i)}", null, i % 2 == 0, null, "Z29000$i")
        }
        a.blockedFriends = listOf(Friend("b1", "واحد محجوب", null, false, null, "Z299999"))
        Shot { FriendsScreen(a, rememberLazyListState(initialFirstVisibleItemIndex = 11)) }
    }

    /** The owner register, scrolled to its last row, past the first screenful. */
    @Test
    fun registerScrolledToBottom() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z290484"
        a.searchQuery = "zian-all-players"
        a.searched = true
        a.searchResults = (1..20).map { i ->
            PlayerHit("p$i", "لاعب ${arabicNum(i)}", null, false, false, "Z29${1000 + i}", admin = true)
        }
        Shot { FriendsScreen(a, rememberLazyListState(initialFirstVisibleItemIndex = 13)) }
    }

    private fun cardApp(ctx: android.content.Context, imposter: Boolean) = app(ctx).apply {
        val base = round("card", null)
        state = roomState(
            if (imposter) base.copy(myRole = "imposter", word = null, category = null)
            else base
        )
    }

    @Test
    fun cardWordHidden() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { cardApp(ctx, false) }
        Shot { com.mozian.imposter.ui.CardPhase(a, a.state!!, 12000, startRevealed = false) }
    }

    @Test
    fun cardWordShown() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { cardApp(ctx, false) }
        Shot { com.mozian.imposter.ui.CardPhase(a, a.state!!, 12000, startRevealed = true) }
    }

    @Test
    fun cardImposterHidden() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { cardApp(ctx, true) }
        Shot { com.mozian.imposter.ui.CardPhase(a, a.state!!, 12000, startRevealed = false) }
    }

    @Test
    fun cardImposterShown() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { cardApp(ctx, true) }
        Shot { com.mozian.imposter.ui.CardPhase(a, a.state!!, 12000, startRevealed = true) }
    }

    @Test
    fun roomVoting() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val r = round("voting", null).copy(phaseEndsAt = System.currentTimeMillis() + 21000, votedCount = 1)
        a.state = roomState(r)
        Shot { RoomScreen(a, "r1") }
    }

    /** The together room on my turn: the pass button and the written chat surface. */
    @Test
    fun roomTogetherTurn() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null).copy(currentTurnUserId = "u2"))
        a.state = st.copy(room = st.room.copy(mode = "together"), me = Me("u2", false, 80))
        Shot { RoomScreen(a, "r1") }
    }

    /** Together room, someone else's turn: the chat bar is closed, no field and no ready-made lines. */
    @Test
    fun roomChatClosedNotMyTurn() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null).copy(currentTurnUserId = "u2"))
        a.state = st.copy(room = st.room.copy(mode = "together"), me = Me("u1", false, 80))
        Shot { RoomScreen(a, "r1") }
    }

    /** Together room, my turn, already sent once: closed again until my next turn. */
    @Test
    fun roomChatClosedAfterSending() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null).copy(currentTurnUserId = "u2", mySentThisTurn = true))
        a.state = st.copy(room = st.room.copy(mode = "together"), me = Me("u2", false, 80))
        Shot { RoomScreen(a, "r1") }
    }

    /** The in-room settings: the sound switch and the price of leaving before he confirms it. */
    @Test
    fun roomSettings() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null))
        a.state = st
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.RoomSettingsSheet(a, st, close = {})
            }
        }
    }

    /** The same sheet after he taps leave: the price is on screen before anything is deducted. */
    @Test
    fun roomSettingsLeave() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null))
        a.state = st
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.RoomSettingsSheet(a, st, close = {}, startConfirm = true)
            }
        }
    }

    @Test
    fun roomGap() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(round("gap", "u3"))
        Shot { RoomScreen(a, "r1") }
    }

    private fun friendsApp(ctx: android.content.Context) = app(ctx).apply {
        friendsLoaded = true
        myPlayerId = "Z292929"
        friends = listOf(
            Friend("u1", "محمد", null, true, null, "MZ-4821"),
            Friend("u2", "سارة", null, true, null, "SR-1190"),
            Friend("u3", "أحمد", null, false, "2026-12-08T20:00:00Z", "AH-7734")
        )
        friendDailyAmount = 100
        dailyAvailable = true
    }

    /**
     * One picture for the owner to choose from: each of the three verification shapes as it would
     * sit beside a friend's name, with a magnified copy under it, and its number underneath.
     */
    @Test
    fun verifiedBadgesComparison() = paparazzi.snapshot {
        Shot {
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxSize().background(Palette.Bg).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                com.mozian.imposter.ui.Say.sync("male")
                androidx.compose.material3.Text("علامة التوثيق — التلات أشكال",
                    color = Palette.Text, style = MaterialTheme.typography.headlineSmall)
                listOf(
                    Triple(VerifiedStyle.CircleCheck, "الشكل ١", "دايرة دهبية وعلامة صح"),
                    Triple(VerifiedStyle.MaskCheck, "الشكل ٢", "قناع اللعبة الدهبي وجواه صح"),
                    Triple(VerifiedStyle.Seal, "الشكل ٣", "ختم دهبي")
                ).forEach { (style, label, note) ->
                    androidx.compose.foundation.layout.Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(Palette.Surface).padding(12.dp)
                    ) {
                        // as it really sits in the friends list: 14dp beside the name
                        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                            Avatar("محمد", 2, size = 34, ring = Palette.Gold, url = null)
                            Spacer(Modifier.width(10.dp))
                            androidx.compose.material3.Text("محمد",
                                color = Palette.Text, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.width(5.dp))
                            VerifiedBadge(style, size = 14.dp)
                            Spacer(Modifier.width(8.dp))
                            androidx.compose.material3.Text("MZ-4821",
                                color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                        }
                        RowSpacer(10)
                        androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                            VerifiedBadge(style, size = 56.dp)
                            Spacer(Modifier.width(14.dp))
                            androidx.compose.foundation.layout.Column {
                                androidx.compose.material3.Text(label, color = Palette.Gold,
                                    style = MaterialTheme.typography.titleMedium)
                                androidx.compose.material3.Text(note + " · ٥٦dp مكبّرة",
                                    color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }

    /** The mark in its real places, beside his own name, not in a test row. */
    @Test
    fun verifiedOnHome() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.verified = true
        Shot { HomeScreen(a) }
    }

    @Test
    fun verifiedOnProfile() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z290993"
        a.verified = true
        Shot { ProfileScreen(a) }
    }

    @Test
    fun verifiedInFriendsRow() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.friends = listOf(
            Friend("u1", "محمد", null, true, null, "MZ-4821", state = "on", verified = true),
            Friend("u2", "سارة عبد الرحمن", null, true, null, "SR-1190", state = "room")
        )
        Shot { FriendsScreen(a) }
    }

    @Test
    fun verifiedInRoom() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(null)
        a.verified = true
        a.state = roomState(null).let { st -> st.copy(players = st.players.mapIndexed { i, pl -> if (i == 0) pl.copy(verified = true) else pl }) }
        Shot { RoomScreen(a, "r1") }
    }

    private fun adminApp(ctx: android.content.Context) = app(ctx).apply {
        isAdmin = true
        adminResults = listOf(
            AdminPlayer("u1", "8imbo", "100809", 1360, true),
            AdminPlayer("u2", "Zian29", "523274", 320, false)
        )
        adminLog = listOf(
            AdminLogRow(3, "coins", "Zian", "8imbo", 50, "مكافأة أسبوع", "2026-12-12 05:09"),
            AdminLogRow(2, "verify", "Zian", "8imbo", null, "أخو صاحب اللعبة", "2026-12-12 04:58"),
            AdminLogRow(1, "coins", "Zian", "Zian29", -20, "تصحيح", "2026-12-11 21:30")
        )
        adminLogMore = true
        announcementsHistory = listOf(
            com.mozian.imposter.data.Announcement(2, null, "Bimbo My Bro❤", "", "Zian", 2),
            com.mozian.imposter.data.Announcement(1, "تحديث", "النسخة الجديدة نزلت", "", "Zian", 2)
        )
    }

    @Test
    fun adminHome() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot { AdminScreen(a, preview = true, onBack = {}) }
    }

    @Test
    fun adminCoinsSearch() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot {
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxSize().background(Palette.Bg).padding(24.dp)
            ) {
                androidx.compose.material3.Text("الكوينز — اختيار اللاعب",
                    color = Palette.Text, style = MaterialTheme.typography.headlineSmall)
                RowSpacer(14)
                AdminSearchPreview(a)
            }
        }
    }

    @Test
    fun adminCoinsConfirm() = paparazzi.snapshot {
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                AdminConfirmPreview(
                    title = "تزويد ٥٠",
                    lines = listOf("اللاعب: \u20688imbo\u2069", "الرصيد قبل: ١٣٦٠", "الرصيد بعد: ١٤١٠"),
                    enabled = true, warning = null
                )
            }
        }
    }

    @Test
    fun adminCoinsConfirmDeduct() = paparazzi.snapshot {
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                AdminConfirmPreview(
                    title = "خصم ٢٠",
                    lines = listOf("اللاعب: \u2068Zian29\u2069", "الرصيد قبل: ٣٢٠", "الرصيد بعد: ٣٠٠"),
                    enabled = true, warning = null, danger = true
                )
            }
        }
    }

    @Test
    fun adminVerifyPage() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot { AdminVerifyPreview(a, AdminPlayer("u2", "Zian29", "523274", 320, false), "") }
    }

    @Test
    fun adminAnnouncePage() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot { AdminAnnouncePreview(a) }
    }

    @Test
    fun adminCoinsPage() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot { AdminCoinsPreview(a, AdminPlayer("u1", "8imbo", "100809", 1360, true)) }
    }

    @Test
    fun adminLogPage() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { adminApp(ctx) }
        Shot { AdminLogPreview(a) }
    }

    @Test
    fun announcementPopup() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                HomeScreen(a)
                AnnouncementGate(a, static = com.mozian.imposter.data.Announcement(2, null, "Bimbo My Bro\u2764"))
            }
        }
    }

    /** The owner's pick (the Instagram-style rosette) at the sizes it will really be used at. */
    @Test
    fun verifiedInstaSealSizes() = paparazzi.snapshot {
        Shot {
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxSize().background(Palette.Bg).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                androidx.compose.material3.Text("علامة التوثيق — الشكل الجديد",
                    color = Palette.Text, style = MaterialTheme.typography.headlineSmall)
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(12.dp)
                ) {
                    androidx.compose.material3.Text("في صف الأصدقاء — 14dp",
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    RowSpacer(8)
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar("محمد", 2, size = 34, ring = Palette.Gold, url = null)
                        Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.Text("محمد",
                            color = Palette.Text, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(5.dp))
                        VerifiedBadge(VerifiedStyle.InstaSeal, size = 14.dp)
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.Text("MZ-4821",
                            color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                    RowSpacer(12)
                    androidx.compose.material3.Text("في البروفايل — 20dp",
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    RowSpacer(8)
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Text("محمد", color = Palette.Text,
                            style = MaterialTheme.typography.headlineSmall)
                        Spacer(Modifier.width(6.dp))
                        VerifiedBadge(VerifiedStyle.InstaSeal, size = 20.dp)
                        Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.Text("Z290993",
                            color = Palette.Gold, style = MaterialTheme.typography.titleMedium)
                    }
                }
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(12.dp)
                ) {
                    androidx.compose.material3.Text("مكبّرة — 56dp",
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    RowSpacer(8)
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        VerifiedBadge(VerifiedStyle.InstaSeal, size = 56.dp)
                        Spacer(Modifier.width(18.dp))
                        androidx.compose.foundation.layout.Column {
                            androidx.compose.material3.Text("الشكل الجديد", color = Palette.Gold,
                                style = MaterialTheme.typography.titleMedium)
                            androidx.compose.material3.Text("١٢ سنة مدوّرة، دهبي سادة، صح أبيض",
                                color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(12.dp)
                ) {
                    androidx.compose.material3.Text("للمقارنة — الشكل ١ القديم على 14dp",
                        color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    RowSpacer(8)
                    androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar("سارة", 3, size = 34, ring = Palette.Gold, url = null)
                        Spacer(Modifier.width(10.dp))
                        androidx.compose.material3.Text("سارة",
                            color = Palette.Text, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.width(5.dp))
                        VerifiedBadge(VerifiedStyle.CircleCheck, size = 14.dp)
                        Spacer(Modifier.width(8.dp))
                        androidx.compose.material3.Text("SR-1190",
                            color = Palette.TextDim, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }

    /** The three status words in the colour of their own dot, side by side in one picture. */
    @Test
    fun statusWordsColours() = paparazzi.snapshot {
        Shot {
            androidx.compose.foundation.layout.Column(
                Modifier.fillMaxSize().background(Palette.Bg).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                androidx.compose.material3.Text("كلمة الحالة بلون دايرتها",
                    color = Palette.Text, style = MaterialTheme.typography.headlineSmall)
                listOf(
                    Triple("on", "فاتح اللعبة", Palette.Online),
                    Triple("room", "في روم", Palette.InRoom),
                    Triple("off", "قافل", Palette.Offline)
                ).forEach { (state, word, tint) ->
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
                            .background(Palette.Surface).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(state, busy = false)
                        Spacer(Modifier.width(10.dp))
                        RevealChipPreview(word, tint)
                        Spacer(Modifier.weight(1f))
                        androidx.compose.material3.Text(word, color = tint,
                            style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }

    /** The screens a player sees most, in the feminine voice, so the copy can be read in place. */
    @Test
    fun homeFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("female")
        Shot { HomeScreen(a) }
    }

    @Test
    fun roomFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(round("turns", null))
        com.mozian.imposter.ui.Say.sync("female")
        Shot { RoomScreen(a, "r1") }
    }

    @Test
    fun chatFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val st = roomState(round("turns", null).copy(currentTurnUserId = "u2"))
        a.state = st.copy(room = st.room.copy(mode = "together"), me = Me("u2", false, 80))
        com.mozian.imposter.ui.Say.sync("female")
        Shot { RoomScreen(a, "r1") }
    }

    @Test
    fun settingsFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("female")
        Shot { SettingsScreen(a, onDone = {}, preview = true, previewPage = "notifications") }
    }

    /** The sign-in screen in both voices: the whole screen, not just the button. */
    @Test
    fun authMaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("male")
        Shot { AuthScreen(a, previewEmail = "mozian29@gmail.com") }
    }

    @Test
    fun authFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("female")
        Shot { AuthScreen(a, previewEmail = "mozian29@gmail.com") }
    }

    /** Sign-up mode is where the sign-in screen actually speaks a verb, so it is where it differs. */
    @Test
    fun authSignupMaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("male")
        Shot { AuthScreen(a, previewNewAccount = true) }
    }

    @Test
    fun authSignupFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        com.mozian.imposter.ui.Say.sync("female")
        Shot { AuthScreen(a, previewNewAccount = true) }
    }

    /** The friends page in the feminine voice: every verb that speaks to him now speaks to her. */
    @Test
    fun friendsFemaleVoice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.friends = listOf(
            Friend("u1", "محمد", null, true, null, "MZ-4821", state = "on"),
            Friend("u2", "سارة عبد الرحمن", null, true, null, "SR-1190", state = "room")
        )
        a.selectedFriends = setOf("u1")
        com.mozian.imposter.ui.Say.sync("female")
        Shot { FriendsScreen(a) }
    }

    /** The friends page as it reads now: face, name and id, the status dot beside them, then the actions. */
    @Test
    fun friendsFull() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.friends = listOf(
            Friend("u1", "محمد", null, true, null, "MZ-4821", state = "on"),
            Friend("u2", "سارة عبد الرحمن", null, true, null, "SR-1190", state = "room"),
            Friend("u3", "أحمد", null, false, "2026-12-08T20:00:00Z", "AH-7734", state = "off")
        )
        Shot { FriendsScreen(a) }
    }

    /** Nothing yet: the page still reads top to bottom, and says what to do next. */
    @Test
    fun friendsEmpty() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.friends = emptyList()
        Shot { FriendsScreen(a) }
    }

    /** A tapped status dot: the word sits beside the dot, level with it, not at the top of the page. */
    @Test
    fun friendsStatusWordBesideDot() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.friends = listOf(
            Friend("u1", "محمد", null, true, null, "MZ-4821", state = "on"),
            Friend("u2", "سارة عبد الرحمن", null, true, null, "SR-1190", state = "room"),
            Friend("u3", "أحمد", null, false, "2026-12-08T20:00:00Z", "AH-7734", state = "off")
        )
        Shot {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                FriendsScreen(a, previewStatusOpen = true)
                RevealLayer(static = true)
            }
        }
    }

    @Test
    fun friendsOnePicked() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.selectedFriends = setOf("u2")
        Shot { FriendsScreen(a) }
    }

    @Test
    fun friendsAllPicked() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { friendsApp(ctx) }
        a.selectedFriends = setOf("u1", "u2", "u3")
        Shot { FriendsScreen(a) }
    }

    @Test
    fun createRoomServerCats() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        // exactly what imp_categories() answers once the owner's six categories are in place
        a.wordCategories = listOf("حاجات في المطبخ", "حاجات في البيت", "أجهزة كهربائية",
            "ملابس وحاجات بنلبسها", "مواصلات وعربيات", "أدوات مدرسية ومكتبية")
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(16.dp), contentAlignment = Alignment.Center) {
                com.mozian.imposter.ui.CreateRoomSheet(a, close = {})
            }
        }
    }

    @Test
    fun createRoomFirst() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(16.dp), contentAlignment = Alignment.Center) {
                com.mozian.imposter.ui.CreateRoomSheet(a, close = {})
            }
        }
    }

    @Test
    fun createRoomTwoPlayers() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(16.dp), contentAlignment = Alignment.Center) {
                com.mozian.imposter.ui.CreateRoomSheet(a, close = {}, initialMaxPlayers = 2, initialCustomTime = "7")
            }
        }
    }

    /** The sheet inside the space a phone leaves above the keyboard, at 2, 3 and 20 typed players:
     *  the pinned button must land in the same place in all three, with the hint slot reserved. */
    private fun createSheetInKeyboardSpace(players: Int) = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                Box(Modifier.fillMaxWidth().height(560.dp).padding(14.dp), contentAlignment = Alignment.TopCenter) {
                    com.mozian.imposter.ui.CreateRoomSheet(a, close = {}, initialMaxPlayers = players)
                }
            }
        }
    }

    @Test
    fun createRoomTyped2() = createSheetInKeyboardSpace(2)

    @Test
    fun createRoomTyped3() = createSheetInKeyboardSpace(3)

    @Test
    fun createRoomTyped20() = createSheetInKeyboardSpace(20)

    @Test
    fun createRoomChoices() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(16.dp), contentAlignment = Alignment.Center) {
                com.mozian.imposter.ui.CreateRoomSheet(
                    a, close = {},
                    initialMode = "remote", initialMaxPlayers = 12, initialImposters = 3,
                    initialCustomTime = "45"
                )
            }
        }
    }

    @Test
    fun roomResultOwner() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val rd = RoundState(
            id = "rd1", number = 3, phase = "result", phaseEndsAt = System.currentTimeMillis(),
            turnIndex = 2, turnEndsAt = 0L, myRole = "player", currentTurnUserId = null, nextTurnUserId = null,
            turnOrder = players.map { TurnEntry(it.userId, it.name, null) },
            answers = emptyList(), myVote = "u3", votedCount = 3, earlyCount = 0, earlyNeeded = 2,
            iRequestedEarly = false, word = "غسالة", category = "حاجات البيت",
            result = com.mozian.imposter.data.RoundResult(
                imposterId = "u3", word = "غسالة", category = "حاجات البيت", caught = true,
                guess = "تلاجة", guessCorrect = false,
                votes = listOf(com.mozian.imposter.data.Vote("u1", "u3"), com.mozian.imposter.data.Vote("u2", "u3")),
                deltas = mapOf("u1" to 20, "u2" to 20, "u3" to -20), cancelled = false, reason = "votes"
            )
        )
        a.state = RoomState(
            serverNow = 0L,
            room = RoomInfo("r1", "MEWQ", "روم التجربة", "together", 600, "ended", "u1", false, false, false, null),
            players = players, me = Me("u1", true, 100), round = rd,
            phrases = listOf(Phrase(1, "يلا ابدأ")), messages = emptyList()
        )
        Shot { RoomScreen(a, "r1") }
    }

    @Test
    fun updateCard() = paparazzi.snapshot {
        val r = Updater.Release(17, "0.1.17", "https://example.invalid/a.apk", "", "إصلاح التحديث واسم اللعبة")
        Shot {
            Column(Modifier.fillMaxSize().background(Palette.Bg).padding(6.dp)) {
                UpdateCard(r, UpdateRun.State(UpdateRun.Phase.Running, 17, "0.1.17", 8_400_000, 20_184_317),
                    canInstall = true, partialBytes = 0, onStart = {}, onInstall = {}, onOpenSettings = {}, onRestart = {})
                UpdateCard(r, UpdateRun.State(UpdateRun.Phase.Ready, 17, "0.1.17", 20_184_317, 20_184_317),
                    canInstall = false, partialBytes = 0, onStart = {}, onInstall = {}, onOpenSettings = {}, onRestart = {})
                UpdateCard(r, UpdateRun.State(UpdateRun.Phase.Failed, 17, "0.1.17", 0, -1, message = "التنزيل وقف"),
                    canInstall = true, partialBytes = 8_400_000, onStart = {}, onInstall = {}, onOpenSettings = {}, onRestart = {})
                UpdateCard(r, UpdateRun.State(UpdateRun.Phase.Idle, 17, "0.1.17", 0, -1),
                    canInstall = true, partialBytes = 0, onStart = {}, onInstall = {}, onOpenSettings = {}, onRestart = {})
            }
        }
    }

    /**
     * The final result screen with a mix in it: one voter who was right, one who was wrong,
     * an imposter who guessed the word, and one player who never voted.
     */
    @Test
    fun resultBreakdown() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val four = listOf(
            Player("u1", "محمد", null, 120, true, true, true, true),
            Player("u2", "سارة", null, 60, true, false, false, true),
            Player("u3", "أحمد", null, 140, true, false, false, true),
            Player("u4", "هالة", null, 80, true, false, false, true)
        )
        val rd = round("result", null).copy(
            result = com.mozian.imposter.data.RoundResult(
                imposterId = "u3", word = "سلك كهربا", category = "حاجات كهربائية",
                caught = true, guess = "سلك كهرباء", guessCorrect = true,
                votes = listOf(com.mozian.imposter.data.Vote("u1", "u3"), com.mozian.imposter.data.Vote("u2", "u1")),
                deltas = mapOf("u1" to 20, "u2" to -20, "u3" to 20, "u4" to -20),
                cancelled = false, reason = "guess",
                imposterIds = listOf("u3"),
                guesses = listOf(com.mozian.imposter.data.Guess("u3", "سلك كهرباء", true))
            )
        )
        a.state = RoomState(
            serverNow = 0L,
            room = RoomInfo("r1", "MEWQ", "روم التجربة", "together", 600, "ended", "u1", false, false, false, null),
            players = four, me = Me("u1", true, 120), round = rd,
            phrases = listOf(Phrase(1, "يلا ابدأ")), messages = emptyList()
        )
        Shot { RoomScreen(a, "r1") }
    }

    /** The create sheet with the category picker he asked for. */
    @Test
    fun createRoomCategories() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(10.dp)) {
                com.mozian.imposter.ui.CreateRoomSheet(a, close = {})
            }
        }
    }

    /** A player who is not the owner asking for the early vote, and the answers he can see. */
    @Test
    fun earlyVoteFromPlayer() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val req = com.mozian.imposter.data.VoteRequest(
            by = "u2", needed = 2, yes = 1, no = 1, myConsent = null,
            consents = listOf(com.mozian.imposter.data.Consent("u2", true),
                com.mozian.imposter.data.Consent("u3", false))
        )
        val st = roomState(round("turns", null).copy(voteRequest = req))
        a.state = st.copy(me = Me("u2", false, 80))
        Shot { RoomScreen(a, "r1") }
    }

    /** The room's answer to an early vote. Everyone sees it, and it clears itself after five seconds. */
    @Test
    fun earlyVoteApproved() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val er = com.mozian.imposter.data.EarlyResult(
            by = "u2", opened = true, yes = 2, no = 1, needed = 2, atMs = System.currentTimeMillis(),
            consents = listOf(com.mozian.imposter.data.Consent("u1", true),
                com.mozian.imposter.data.Consent("u2", true),
                com.mozian.imposter.data.Consent("u3", false)))
        val st = roomState(round("voting", null).copy(earlyResult = er, votedCount = 1))
        a.state = st.copy(me = Me("u1", true, 100))
        Shot { RoomScreen(a, "r1") }
    }

    @Test
    fun earlyVoteRefused() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val er = com.mozian.imposter.data.EarlyResult(
            by = "u2", opened = false, yes = 1, no = 2, needed = 2, atMs = System.currentTimeMillis(),
            consents = listOf(com.mozian.imposter.data.Consent("u1", false),
                com.mozian.imposter.data.Consent("u2", true),
                com.mozian.imposter.data.Consent("u3", false)))
        val st = roomState(round("turns", null).copy(earlyResult = er))
        a.state = st.copy(me = Me("u2", false, 80))
        Shot { RoomScreen(a, "r1") }
    }

    /** The whole chat from the start of the room, scrollable, with what each player wrote on his turn. */
    @Test
    fun chatHistory() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val msgs = listOf(
            com.mozian.imposter.data.ChatMessage("u1", "محمد", "نبدأ؟", 0L),
            com.mozian.imposter.data.ChatMessage("u2", "سارة", "استنوا هجيب صاحبي", 0L),
            com.mozian.imposter.data.ChatMessage("u3", "أحمد", "حاجة بنشوفها كل يوم", 0L),
            com.mozian.imposter.data.ChatMessage("u2", "سارة", "كوباية", 0L),
            com.mozian.imposter.data.ChatMessage("u1", "محمد", "الكلام ده في الشات فضل", 0L),
            com.mozian.imposter.data.ChatMessage("u3", "أحمد", "أحمد خرج من الروم. تقدر تقفل الروم من الإعدادات.", 0L, system = true)
        )
        val st = roomState(round("turns", null)).copy(messages = msgs)
        a.state = st
        Shot { com.mozian.imposter.ui.ChatHistorySheet(st, close = {}) }
    }

    /** The message form: name, mobile, and the big box he writes in. */
    @Test
    fun contactForm() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.contactSent = false
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.ContactSheet(a, close = {})
            }
        }
    }

    /** What the sender sees once the server says it went. */
    @Test
    fun contactSent() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.contactSent = true
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.ContactSheet(a, close = {})
            }
        }
    }

    /** A locked room tapped in the rooms list: the password is asked for before anything else. */
    @Test
    fun roomPasswordAsk() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.error = null
        val room = com.mozian.imposter.data.PublicRoom("r1", "4821", "روم الشباب", "together", "lobby", 600, true, 4, "محمد")
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.RoomPasswordDialog(a, room, close = {})
            }
        }
    }

    /** A wrong password: the dialog stays, with the server's answer under the field. */
    @Test
    fun roomPasswordWrong() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.error = "الباسورد غلط"
        val room = com.mozian.imposter.data.PublicRoom("r1", "4821", "روم الشباب", "together", "lobby", 600, true, 4, "محمد")
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.RoomPasswordDialog(a, room, close = {})
            }
        }
    }

    /** Making a room: the lock is a switch, and the password field appears only when it is on. */
    @Test
    fun createRoomLocked() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg).padding(12.dp)) {
                com.mozian.imposter.ui.CreateRoomSheet(a, close = {}, initialLocked = true)
            }
        }
    }

    /** The one-time welcome as it lands on the phone: over the home screen, with its own countdown. */
    @Test
    fun welcomeBimbo() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.balance = 1120
        a.welcome = "أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤"
        a.welcomeLeft = 47
        Shot { HomeScreen(a) }
    }

    /** Five wrong tries in five minutes: the dialog says to wait, in his words. */
    @Test
    fun roomPasswordWait() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.error = "استنى ٥ دقايق وجرب تاني"
        val room = com.mozian.imposter.data.PublicRoom("r1", "4821", "روم الشباب", "together", "lobby", 600, true, 4, "محمد")
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                com.mozian.imposter.ui.RoomPasswordDialog(a, room, close = {})
            }
        }
    }

    /** The settings page bottom: where the delete-account item lives. */
    @Test
    fun settingsDeleteItem() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z290484"
        Shot { SettingsScreen(a, preview = true, scrollState = androidx.compose.foundation.rememberScrollState(1400), onDone = {}) }
    }

    /** The confirmation he reads before his account goes. */
    @Test
    fun deleteAccountSheet() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.myPlayerId = "Z290484"
        Shot { DeleteAccountSheet(a) {} }
    }

    /** The welcome gift over the home screen, with the exact line the server sends for Bimbo. */
    @Test
    fun welcomeGiftBimbo() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.balance = 1200
        Shot {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                HomeScreen(a)
                WelcomeNotice("أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤", 58, 60) {}
            }
        }
    }

    /**
     * A gift pushed from outside, seen while he is in a room: the real NoticeLayer the app draws at
     * the root, over a room screen, not over home. This is what a tap on the gift notification lands
     * on when he was already inside the game.
     */
    @Test
    fun giftOverRoom() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.state = roomState(null)
        a.balance = 1200
        a.welcome = "أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤"
        a.welcomeLeft = 58
        Shot {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
                RoomScreen(a, "r1")
                NoticeLayer(a)
            }
        }
    }

    /** Friends page with a room of his own: every friend shows فاضي/في روم and an invite chip. */
    @Test
    fun friendsInviteStatus() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z292929"
        a.myRooms = listOf(MyRoom("r1", "CTNB", "روم التجربة", 3, 8))
        a.friends = listOf(
            Friend("u2", "سارة عبد الرحمن", null, false, "2026-12-08T20:00:00Z", "Zian29-8F3K2"),
            Friend("u3", "أحمد", null, false, null, "AH-7734", inRoom = true),
            Friend("u4", "كريم", null, true, null, "KR-9012")
        )
        Shot { FriendsScreen(a) }
    }

    /** No room of his own: the status shows, the invite button is not there at all. */
    @Test
    fun friendsNoRoomNoInvite() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        a.friendsLoaded = true
        a.friendDailyAmount = 100
        a.dailyAvailable = true
        a.myPlayerId = "Z292929"
        a.myRooms = emptyList()
        a.friends = listOf(
            Friend("u2", "سارة عبد الرحمن", null, false, "2026-12-08T20:00:00Z", "Zian29-8F3K2"),
            Friend("u3", "أحمد", null, false, null, "AH-7734", inRoom = true),
            Friend("u4", "كريم", null, true, null, "KR-9012")
        )
        Shot { FriendsScreen(a) }
    }

    /** More than one room: the picker lists them. */
    @Test
    fun inviteRoomPicker() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val f = Friend("u2", "سارة عبد الرحمن", null, false, null, "Zian29-8F3K2")
        val rooms = listOf(
            MyRoom("r1", "CTNB", "روم التجربة", 3, 8),
            MyRoom("r2", "KLMN", "أصحاب الشغل", 6, 8)
        )
        Shot {
            Box(Modifier.fillMaxSize().background(Palette.Bg), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(18.dp)) { InviteRoomPickerSheet(a, f, rooms) {} }
            }
        }
    }

    /** The invite notice he gets: who, which room, and the two buttons. */
    @Test
    fun inviteNotice() = paparazzi.snapshot {
        val ctx = LocalContext.current
        val a = remember { app(ctx) }
        val inv = Invite(7L, "سارة عبد الرحمن", "Zian29-8F3K2", "روم التجربة", "CTNB", 3, 8)
        Shot {
            Box(Modifier.fillMaxSize()) {
                HomeScreen(a)
                InviteNotice(a, inv)
            }
        }
    }

    private fun friendRowApp(ctx: android.content.Context) = app(ctx).apply {
        friendsLoaded = true
        friendDailyAmount = 100
        dailyAvailable = true
        myPlayerId = "Z292929"
        myRooms = listOf(MyRoom("r1", "CTNB", "روم التجربة", 3, 8))
        friends = listOf(
            // the longest name a friend can have, a long id, and both statuses
            Friend("u2", "عبد الرحمن محمد عبد الرحمن", null, false, "2026-12-08T20:00:00Z", "Zian29-8F3K2-LONG"),
            Friend("u3", "أحمد", null, false, null, "AH-7734", inRoom = true),
            Friend("u4", "كريم", null, true, null, "KR-9012")
        )
    }

    private fun renderFriendsAt(widthDp: Int, heightDp: Int, night: Boolean) {
        paparazzi.unsafeUpdateConfig(
            deviceConfig = DeviceConfig.PIXEL_5.copy(
                screenWidth = widthDp * 2, screenHeight = heightDp * 2, density = Density.XHIGH,
                softButtons = false, nightMode = if (night) NightMode.NIGHT else NightMode.NOTNIGHT
            )
        )
        paparazzi.snapshot {
            val ctx = LocalContext.current
            val a = remember { friendRowApp(ctx) }
            Shot { FriendsScreen(a) }
        }
    }

    /** 320dp wide, the narrowest phone still in use: status and invite stack, nothing touches. */
    @Test
    fun friendsNarrowDark() = renderFriendsAt(320, 640, true)

    @Test
    fun friendsNarrowLight() = renderFriendsAt(320, 640, false)

    /** 480dp wide: the status and the invite chip sit side by side with a gap. */
    @Test
    fun friendsWideDark() = renderFriendsAt(480, 900, true)

    @Test
    fun friendsWideLight() = renderFriendsAt(480, 900, false)

    private fun renderDotsAt(widthDp: Int, heightDp: Int, night: Boolean) {
        paparazzi.unsafeUpdateConfig(
            deviceConfig = DeviceConfig.PIXEL_5.copy(
                screenWidth = widthDp * 2, screenHeight = heightDp * 2, density = Density.XHIGH,
                softButtons = false, nightMode = if (night) NightMode.NIGHT else NightMode.NOTNIGHT
            )
        )
        paparazzi.snapshot {
            val ctx = LocalContext.current
            val a = remember { app(ctx) }
            com.mozian.imposter.ui.RevealState.show(
                "فاتح اللعبة", Palette.Online,
                androidx.compose.ui.geometry.Rect(300f, 150f, 400f, 200f)
            )
            Shot {
              Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                Column(
                    Modifier.fillMaxSize().background(Palette.Bg).padding(16.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(14.dp)
                ) {
                    // فاتح اللعبة: green, label open
                    Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(12.dp)) {
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Text("فاتح اللعبة", color = Palette.Text)
                            StatusDot(state = "on", busy = false, openOnStart = true)
                        }
                    }
                    // في روم: orange, pulsing, label open
                    Box(Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
                        .background(Palette.Surface).padding(12.dp)) {
                        androidx.compose.foundation.layout.Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Text("في روم", color = Palette.Text)
                            StatusDot(state = "room", busy = false)
                        }
                    }
                    // the two dots alone, no label
                    androidx.compose.foundation.layout.Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(20.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDot(state = "off", busy = false)
                        StatusDot(state = "room", busy = false)
                    }
                }
                RevealLayer(static = true)
              }
            }
        }
    }

    @Test
    fun statusDotNarrowDark() = renderDotsAt(320, 480, true)

    @Test
    fun statusDotNarrowLight() = renderDotsAt(320, 480, false)

    @Test
    fun statusDotWideDark() = renderDotsAt(480, 480, true)

    @Test
    fun statusDotWideLight() = renderDotsAt(480, 480, false)

    /** The notification as it will look, beside the app icon and the home-screen logo, so the match shows. */
    @Test
    fun noticeIcons() = paparazzi.snapshot {
        Shot {
            Column(
                Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF17171B)).padding(14.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(16.dp)
            ) {
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // what he sees on his phone
                    Image(painterResource(R.drawable.ic_launcher_large), null, Modifier.size(64.dp))
                    // what sits at the top of the home screen
                    Image(painterResource(R.drawable.wordmark), null, Modifier.height(48.dp))
                    // the 24dp status-bar mark, on the violet ground and blown up eight times
                    Box(Modifier.size(48.dp).background(Palette.Bg), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_notice_small), null, Modifier.size(24.dp),
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                androidx.compose.ui.graphics.Color.White))
                    }
                    Box(Modifier.size(192.dp).background(Palette.Bg), contentAlignment = Alignment.Center) {
                        Image(painterResource(R.drawable.ic_notice_small), null, Modifier.size(192.dp),
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                androidx.compose.ui.graphics.Color.White))
                    }
                }
                // a status bar at true device scale: the small icon at 24dp, nothing blown up
                androidx.compose.foundation.layout.Box(
                    Modifier.fillMaxWidth().height(24.dp)
                        .background(androidx.compose.ui.graphics.Color(0xFF0E0E12))
                ) {
                    androidx.compose.material3.Text("٩:٤١", color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterStart).padding(start = 10.dp))
                    androidx.compose.foundation.layout.Row(
                        Modifier.align(Alignment.CenterEnd).padding(end = 10.dp),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(painterResource(R.drawable.ic_notice_small), null, Modifier.size(18.dp),
                            colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                                androidx.compose.ui.graphics.Color.White))
                        androidx.compose.material3.Text("▮▮", color = androidx.compose.ui.graphics.Color.White,
                            fontSize = 9.sp)
                    }
                }
                // the shade card, with the app icon as the large icon
                androidx.compose.foundation.layout.Row(
                    Modifier.fillMaxWidth().clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                        .background(androidx.compose.ui.graphics.Color(0xFF2A2A30)).padding(14.dp)
                ) {
                    Image(
                        painterResource(R.drawable.ic_notice_small), contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(
                            androidx.compose.ui.graphics.Color(0xFF9B4DFF))
                    )
                    androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        androidx.compose.material3.Text("Imposter",
                            color = androidx.compose.ui.graphics.Color(0xFF9B4DFF), fontSize = 12.sp)
                        androidx.compose.material3.Text("فيه تحديث جديد",
                            color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        androidx.compose.material3.Text("ادخل جرّبه وخد كوينز مكافأة",
                            color = androidx.compose.ui.graphics.Color(0xFFD6C4F0), fontSize = 13.sp)
                    }
                    Image(painterResource(R.drawable.ic_launcher_large), null, Modifier.size(44.dp))
                }
            }
        }
    }

    /** A long friend name: first word plus dots, and only the name itself is tappable. */
    @Test
    fun friendsNarrowTruncation() {
        paparazzi.unsafeUpdateConfig(
            deviceConfig = DeviceConfig.PIXEL_5.copy(
                screenWidth = 640, screenHeight = 1280, density = Density.XHIGH,
                softButtons = false, nightMode = NightMode.NIGHT
            )
        )
        paparazzi.snapshot {
            val ctx = LocalContext.current
            val a = remember { app(ctx) }
            a.friendsLoaded = true
            a.friendDailyAmount = 100
            a.dailyAvailable = true
            a.myPlayerId = "Z292929"
            a.myRooms = listOf(MyRoom("r1", "CTNB", "روم التجربة", 3, 8))
            a.friends = listOf(
                Friend("u2", "أحمد سامي محمود عبد الله", null, false, null, "Zian29-8F3K2-LONG"),
                Friend("u3", "أحمد", null, false, null, "AH-7734", inRoom = true)
            )
            Shot { FriendsScreen(a) }
        }
    }

    /** The same row mid-reveal: the whole name sits above it, then goes on its own. */
    @Test
    fun friendsNarrowNameOpen() {
        paparazzi.unsafeUpdateConfig(
            deviceConfig = DeviceConfig.PIXEL_5.copy(
                screenWidth = 640, screenHeight = 1280, density = Density.XHIGH,
                softButtons = false, nightMode = NightMode.NIGHT
            )
        )
        paparazzi.snapshot {
            val ctx = LocalContext.current
            val a = remember { app(ctx) }
            a.friendsLoaded = true
            a.friendDailyAmount = 100
            a.dailyAvailable = true
            a.myPlayerId = "Z292929"
            a.myRooms = listOf(MyRoom("r1", "CTNB", "روم التجربة", 3, 8))
            a.friends = listOf(
                Friend("u2", "أحمد سامي محمود عبد الله", null, false, null, "Zian29-8F3K2-LONG"),
                Friend("u3", "أحمد", null, false, null, "AH-7734", inRoom = true)
            )
            Shot {
                Box(Modifier.fillMaxSize().background(Palette.Bg)) {
                    FriendsScreen(a, previewNameOpen = true)
                    RevealLayer(static = true)
                }
            }
        }
    }
}
